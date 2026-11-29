/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.Apk
import io.ltirom.tooling.operations.Archive
import io.ltirom.tooling.operations.ArchiveStreamTool
import io.ltirom.tooling.operations.Avb
import io.ltirom.tooling.operations.Ext4
import io.ltirom.tooling.operations.F2fs
import io.ltirom.tooling.operations.Firmware
import io.ltirom.tooling.operations.Fstab
import io.ltirom.tooling.operations.Image
import io.ltirom.tooling.operations.Kernel
import io.ltirom.tooling.operations.Links
import io.ltirom.tooling.operations.Mounts
import io.ltirom.tooling.operations.Odin
import io.ltirom.tooling.operations.Package
import io.ltirom.tooling.operations.Partition
import io.ltirom.tooling.operations.Selinux
import io.ltirom.tooling.operations.Vintf
import io.ltirom.tooling.operations.Zip
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.ide.lti.core.domain.pipeline.stages.BuildChecks
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage
import org.ide.lti.core.domain.pipeline.stages.DebloatStage
import org.ide.lti.core.domain.pipeline.stages.FilesystemImageSteps
import org.ide.lti.core.domain.pipeline.stages.FirmwareAcquisitionStage
import org.ide.lti.core.domain.pipeline.stages.FirmwareExtractionStage
import org.ide.lti.core.domain.pipeline.stages.FirmwareIngestion
import org.ide.lti.core.domain.pipeline.stages.KeptPartition
import org.ide.lti.core.domain.pipeline.stages.Partitions
import org.ide.lti.core.domain.pipeline.stages.ReusedImage
import org.ide.lti.core.domain.pipeline.stages.TreeEdits
import org.ide.lti.core.domain.pipeline.stages.WorkTreeAssemblyStage
import org.ide.lti.core.domain.pipeline.toolkit.ArchiveExtractor
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.OdinExtractor
import org.ide.lti.core.domain.pipeline.toolkit.PackageFormat
import org.ide.lti.core.domain.pipeline.toolkit.PackageKind
import org.ide.lti.core.domain.pipeline.toolkit.PackageManifest
import org.ide.lti.core.domain.workspace.RunRecord
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.RunState
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.TreeEdit
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Verifies every P3 operation in `:tool:command` emits the exact `StepCommand` (and verbatim script bytes)
 * produced by today's pipeline code before P4 migrates the callers.
 */
class OperationScriptParityTest {
    private val fixture = PipelineFixture()
    private val ws = fixture.workspace.linuxPath!!

    @Test
    fun `measuring and reading operations match today pipeline steps byte for byte`() = runTest {
        val ctx = fixture.globalOtaContext()
        val collectorPort = SimulatedExecutionPort(ws)
        val collector = PipelineArtifactCollector(collectorPort)
        val run = BuildRun(
            id = "run-01",
            workspaceId = fixture.workspace.id,
            snapshotId = fixture.snapshotGlobalOta.id,
            state = RunState.RUNNING,
            startedAt = Instant.fromEpochSeconds(1_726_056_000L),
        )
        collector.writeRecord(
            ctx,
            run.id,
            setOf(StageId.MODULE_APPLICATION, StageId.DEBLOAT, StageId.BUILD_FLASHABLE_ZIP),
        )
        collector.writeProvenance(ctx, run, listOf(StageId.BUILD_FLASHABLE_ZIP), emptyList())

        val writeCmd = collectorPort.syncCalls[0]
        assertEquals(
            io.ltirom.tooling.operations.RunRecord.write(
                workspaceRoot = ToolPath("$ws/."),
                recordDir = RunRecord.dir(run.id),
                includeModulesPlan = true,
                includeDebloatResult = true,
                platformCertPath = ToolPath("$ws/${ctx.snapshot.build.signing.platformKeyRef}.x509.pem"),
                avbKeyPath = ToolPath("$ws/${ctx.snapshot.build.signing.avbKeyRef}"),
            ).toStep(workingDir = ws),
            writeCmd,
        )

        val readCmd = collectorPort.syncCalls[1]
        assertEquals(
            io.ltirom.tooling.operations.RunRecord.read(ToolPath("$ws/."), RunRecord.dir(run.id)).toStep(),
            readCmd,
        )

        val measureCmd = collectorPort.syncCalls[2]
        assertEquals(
            Image.measure(ctx.target.dynamicPartitions.map { ToolPath("$ws/out/images/$it.img") }).toStep(),
            measureCmd,
        )

        val fstabCtx = ctx.copy(
            snapshot = ctx.snapshot.copy(
                assembly = ctx.snapshot.assembly.copy(
                    disableDataEncryption = true,
                    removeIntegrityFlags = true,
                    fstabFlagRemovals = listOf(org.ide.lti.core.model.workspace.FstabFlagRemoval("/vendor", "ro")),
                ),
            ),
        )
        val assemblySh = WorkTreeAssemblyStage().plan(fstabCtx)
            .filterIsInstance<PipelineStep.Tool>()
            .map { it.command }
            .filter { it.toolId == "sh" }
        assertEquals(Fstab.findData(ToolPath("$ws/work")).toStep(ws), assemblySh[0])
        assertEquals(Fstab.findVerified(ToolPath("$ws/work")).toStep(ws), assemblySh[1])
        assertEquals(Fstab.find(ToolPath("$ws/work")).toStep(ws), assemblySh[2])

        val mountsStep = BuildChecks.mountTableSteps(ctx).filterIsInstance<PipelineStep.Tool>().single().command
        assertEquals(Mounts.table(ToolPath(ws)).toStep(ws), mountsStep)

        val kernelStep = BuildChecks.kernelFilesystemSteps(ctx).filterIsInstance<PipelineStep.Tool>().single().command
        assertEquals(Kernel.facts(ToolPath("$ws/work/kernel/boot.img")).toStep(ws), kernelStep)

        val apkSigStep = BuildChecks.apkSignatureSteps(ctx).filterIsInstance<PipelineStep.Tool>().single().command
        assertEquals(Apk.signatures(ToolPath("$ws/work")).toStep(ws), apkSigStep)

        val linkCtx = ctx.copy(runtimeValues = mapOf("build.links.work" to "P\tsystem\nL\tsystem\ta\t/vendor/b\n"))
        val linkTools = BuildChecks.linkSteps(linkCtx).filterIsInstance<PipelineStep.Tool>().map { it.command }
        assertEquals(Links.list(ToolPath("$ws/work"), ctx.target.dynamicPartitions).toStep(ws), linkTools[0])
        assertEquals(Links.exists(ToolPath("$ws/work"), listOf("system/vendor/b")).toStep(ws), linkTools[1])

        val vintfStep = BuildChecks.vintfSteps(ctx).filterIsInstance<PipelineStep.Tool>().single().command
        val archiveRelPath = FirmwareAcquisitionStage.archiveRelPath(ctx.snapshot)
        assertEquals(
            Vintf.check(
                workDir = ToolPath("$ws/work"),
                dynamicPartitions = WorkTreeAssemblyStage.assembledPartitions(ctx),
                firmwareArchive = ToolPath("$ws/$archiveRelPath"),
            ).toStep(ws),
            vintfStep,
        )

        val debloatCtx = ctx.copy(
            snapshot = ctx.snapshot.copy(debloat = ctx.snapshot.debloat.copy(enabled = true)),
            runtimeValues = ctx.runtimeValues + (DebloatStage.INVENTORY_KEY to ""),
        )
        val debloatSh = DebloatStage().plan(debloatCtx).filterIsInstance<PipelineStep.Tool>().map { it.command }
            .filter { it.toolId == "sh" }
        assertEquals(Apk.manifests(ToolPath("$ws/work")).toStep(ws), debloatSh[0])
        assertEquals(Package.mentions(ToolPath("$ws/work")).toStep(ws), debloatSh[1])

        val extCtx = ctx.copy(
            runtimeValues = ctx.runtimeValues + (RuntimeKeys.BUILD_PROP to "") +
                ctx.target.dynamicPartitions.associate { "firmware.$it.fstype" to "e2e1f5e0" } +
                mapOf("firmware.odm.fstype" to "deadbeef"),
        )
        val extTools = FirmwareExtractionStage().plan(extCtx).filterIsInstance<PipelineStep.Tool>().map { it.command }
        val selinuxCmd = extTools.first {
            it.toolId == "sh" && it.args.getOrNull(3) == "$ws/firmware/extracted/system_mnt"
        }
        assertEquals(Selinux.labelDump(ToolPath("$ws/firmware/extracted/system_mnt")).toStep(ws), selinuxCmd)
        val zerosCmd = extTools.first { it.toolId == "sh" && it.args.getOrNull(3) == "$ws/firmware/extracted/odm.img" }
        assertEquals(Firmware.checkZeros(ToolPath("$ws/firmware/extracted/odm.img")).toStep(ws), zerosCmd)

        assertEquals(
            Odin.md5(ToolPath("$ws/firmware/raw/AP.tar.md5")).toStep(ws),
            OdinExtractor.verifyMd5Command("$ws/firmware/raw/AP.tar.md5", ws),
        )
    }

    @Test
    fun `writing and image reuse operations match today steps byte for byte`() {
        val base = fixture.globalOtaContext()

        val gzCtx = base.copy(
            runtimeValues = mapOf(
                RuntimeKeys.PACKAGE_MANIFEST to PackageManifest.encode(PackageManifest(format = PackageFormat.Gz)),
            ),
        )
        val unpackCmd = FirmwareIngestion.ingestSteps(
            gzCtx,
            "$ws/firmware/downloaded/rom.tar.gz",
            PackageFormat.Gz,
            Partitions(listOf("system"), listOf("boot"), "_a"),
        ).filterIsInstance<PipelineStep.Tool>().map { it.command }.first { it.toolId == "sh" && it.args.size == 4 }
        assertEquals(Firmware.unpackTars(ToolPath("$ws/firmware/raw")).toStep(ws), unpackCmd)
        assertEquals(
            Archive.decompress(
                ArchiveStreamTool.GZIP,
                ToolPath("$ws/firmware/downloaded/rom.tar.gz"),
                ToolPath("$ws/firmware/raw/rom.tar"),
            ).toStep(ws),
            ArchiveExtractor.extractionCommand(
                PackageFormat.Gz,
                "$ws/firmware/downloaded/rom.tar.gz",
                "$ws/firmware/raw",
                ws,
            ),
        )

        val ext4Ctx = base.copy(
            snapshot = base.snapshot.copy(
                build = base.snapshot.build.copy(partitionFilesystem = mapOf("odm" to BuildFilesystems.EXT4)),
            ),
        )
        val ext4Steps = mutableListOf<PipelineStep>()
        FilesystemImageSteps.ext4(ext4Ctx, "odm", ext4Steps)
        val ext4Cmds = ext4Steps.filterIsInstance<PipelineStep.Tool>().map { it.command }
        assertEquals(
            Ext4.writeSidecars(
                fsConfig = ToolPath("$ws/work/configs/fs_config-odm"),
                fileContexts = ToolPath("$ws/work/configs/file_context-odm"),
                outDir = ToolPath("$ws/out/ext4/odm"),
                partition = "odm",
            ).toStep(ws),
            ext4Cmds[1],
        )
        assertEquals(Ext4.measureTree(ToolPath("$ws/work/odm")).toStep(ws), ext4Cmds[2])

        val f2fsCtx = base.copy(
            snapshot = base.snapshot.copy(
                build = base.snapshot.build.copy(partitionFilesystem = mapOf("odm" to BuildFilesystems.F2FS)),
            ),
        )
        val f2fsSteps = mutableListOf<PipelineStep>()
        FilesystemImageSteps.f2fs(f2fsCtx, "odm", f2fsSteps)
        assertEquals(
            F2fs.writeSidecars(
                fsConfig = ToolPath("$ws/work/configs/fs_config-odm"),
                fileContexts = ToolPath("$ws/work/configs/file_context-odm"),
                outDir = ToolPath("$ws/out/f2fs/odm"),
                partition = "odm",
                treeDir = ToolPath("$ws/work/odm"),
            ).toStep(ws),
            f2fsSteps.filterIsInstance<PipelineStep.Tool>()[1].command,
        )
        val verifyF2fs = BuildChecks.verifySteps(f2fsCtx, "odm").filterIsInstance<PipelineStep.Tool>().first().command
        assertEquals(
            F2fs.readback(
                ToolPath("$ws/out/images/odm.img"),
                ToolPath("$ws/out/verify/odm"),
                keepTree = false,
            ).toStep(ws),
            verifyF2fs,
        )

        val keptSteps = mutableListOf<PipelineStep>()
        KeptPartition.steps(base, "odm", keptSteps)
        val keptTools = keptSteps.filterIsInstance<PipelineStep.Tool>().map { it.command }
        assertEquals(
            Partition.unchanged(
                workTree = ToolPath("$ws/work/odm"),
                stockTree = ToolPath("$ws/firmware/extracted/odm"),
                workFsConfig = ToolPath("$ws/work/configs/fs_config-odm"),
                stockFsConfig = ToolPath("$ws/firmware/extracted/fs_config-odm"),
                workFileContext = ToolPath("$ws/work/configs/file_context-odm"),
                stockFileContext = ToolPath("$ws/firmware/extracted/file_context-odm"),
            ).toStep(ws),
            keptTools[0],
        )
        assertEquals(
            Partition.copyStock(
                ToolPath("$ws/firmware/extracted/odm.img"),
                ToolPath("$ws/out/images/odm.img"),
            ).toStep(ws),
            keptTools[2],
        )
        assertEquals(
            Avb.eraseFooterIfPresent(ToolPath("$ws/out/images/odm.img")).toStep(ws),
            keptTools[3],
        )

        val reuseCtx = base.copy(
            runtimeValues = base.runtimeValues + mapOf(
                BuildChecks.KERNEL_KEY to "version 5.15.0\nnoconfig",
                ReusedImage.key("odm") to "same fp123",
            ),
        )
        val reuseSteps = mutableListOf<PipelineStep>()
        ReusedImage.steps(reuseCtx, "odm", reuseSteps)
        val reuseCmds = reuseSteps.filterIsInstance<PipelineStep.Tool>().map { it.command }
        assertEquals(
            Image.fingerprint(
                treeDir = ToolPath("$ws/work/odm"),
                fsConfig = ToolPath("$ws/work/configs/fs_config-odm"),
                fileContexts = ToolPath("$ws/work/configs/file_context-odm"),
                image = ToolPath("$ws/out/images/odm.img"),
                recipeFile = ToolPath("$ws/out/images/odm.recipe"),
                recipe = "2026-11-28.1|erofs|lz4hc,9|false||4096|",
            ).toStep(ws),
            reuseCmds[0],
        )
        assertEquals(Avb.eraseFooterIfPresent(ToolPath("$ws/out/images/odm.img")).toStep(ws), reuseCmds[1])
        val recCmd = (ReusedImage.record(reuseCtx, "odm") as PipelineStep.Tool).command
        assertEquals(
            Image.recordRecipe(
                ToolPath("$ws/out/images/odm.recipe"),
                "fp123",
                ToolPath("$ws/out/images/odm.img"),
            ).toStep(ws),
            recCmd,
        )
    }

    @Test
    fun `packaging and tree edit operations match today steps byte for byte`() {
        val base = fixture.globalOtaContext()

        assertEquals(
            Zip.normalizeTimestamps(
                ToolPath("$ws/${BuildFlashableZipStage.STAGE_DIR}"),
                BuildFlashableZipStage.REPRODUCIBLE_EPOCH,
            ).toStep(ws).args[1],
            BuildFlashableZipStage.NORMALIZE_TIMESTAMPS_SCRIPT,
        )

        val odinCtx = base.copy(
            snapshot = base.snapshot.copy(
                build = base.snapshot.build.copy(extraPackages = setOf(PackageKind.Odin.name)),
            ),
        )
        val extraCmds = BuildChecks.extraPackageSteps(odinCtx).filterIsInstance<PipelineStep.Tool>().map { it.command }
        val tar = "AP_${BuildFlashableZipStage.zipName(odinCtx).removeSuffix(".zip")}.tar"
        val odinMd5Cmd = extraCmds.first { it.toolId == "sh" && it.args.getOrNull(4) == tar }
        assertEquals(Odin.writeMd5(ToolPath("$ws/out/package"), tar).toStep(ws), odinMd5Cmd)
        val checksumCmd = extraCmds.first { it.toolId == "sh" && it.args.getOrNull(4) == "$tar.md5" }
        assertEquals(Package.checksum(ToolPath("$ws/out/package"), "$tar.md5").toStep(ws), checksumCmd)

        val editCtx = base.copy(
            snapshot = base.snapshot.copy(
                assembly = base.snapshot.assembly.copy(
                    treeEdits = listOf(TreeEdit("system", "app/Foo.apk", "Bar.apk")),
                ),
            ),
        )
        val editCmd = TreeEdits.steps(editCtx).filterIsInstance<PipelineStep.Tool>().single().command
        assertEquals(
            Partition.editTree(ToolPath("$ws/work/system"), "app/Foo.apk", "Bar.apk").toStep(ws),
            editCmd,
        )
    }
}
