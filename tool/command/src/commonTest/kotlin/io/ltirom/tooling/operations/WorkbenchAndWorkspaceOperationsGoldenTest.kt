/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.core.toStep
import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkbenchAndWorkspaceOperationsGoldenTest {
    private val ws = "/home/u/ws"

    @Test
    fun `WorkspaceOperations scripts match byte for byte`() {
        val concatOp = ReleaseOps.concatSha256(listOf(ToolPath("$ws/p.00"), ToolPath("$ws/p.01")))
        assertEquals(
            listOf("-c", "cat -- \"\$@\" | sha256sum", "sh", "$ws/p.00", "$ws/p.01"),
            concatOp.toStep().args,
        )
        assertEquals("deadbeef", concatOp.parseResult(CommandExecutionResult(0, "deadbeef  -\n", "", 1L)))

        val readManifestOp = ProvenanceOps.readManifest(ToolPath(ws), "build-provenance.json")
        assertEquals(
            listOf("-c", ProvenanceOps.READ_MANIFEST_SCRIPT, "sh", ws, "build-provenance.json"),
            readManifestOp.toStep().args,
        )

        val verifyOp = ProvenanceOps.verifyFiles(
            ToolPath(ws),
            "platform.x509.pem",
            "avb.pem",
            "firmware/rom.zip",
            listOf("out/package/rom.zip"),
        )
        assertEquals(
            listOf(
                "-c",
                ProvenanceOps.VERIFY_FILES_SCRIPT,
                "sh",
                ws,
                "platform.x509.pem",
                "avb.pem",
                "firmware/rom.zip",
                "out/package/rom.zip",
            ),
            verifyOp.toStep().args,
        )

        val reportOp = BuildReportOps.readFacts(
            ToolPath(ws),
            "$ws/cert.pem",
            "$ws/avb.pem",
            listOf("out/package/rom.zip"),
        )
        assertEquals(
            listOf("-c", BuildReportOps.SCRIPT, "sh", ws, "$ws/cert.pem", "$ws/avb.pem", "out/package/rom.zip"),
            reportOp.toStep().args,
        )

        val upgradeOp = UpgradeFactsOps.readFacts(ToolPath(ws), listOf("system:app/Bloat"))
        assertEquals(
            listOf("-c", UpgradeFactsOps.FACTS_SCRIPT, "sh", ws, "system:app/Bloat"),
            upgradeOp.toStep().args,
        )
    }

    @Test
    fun `BootOps scripts and pinned tools match byte for byte`() {
        assertEquals(
            listOf("-c", "cd \"$1\" && find . -path './*/etc/fstab*' -type f | sort", "sh", "$ws/work"),
            BootOps.listWorkFstabs(ToolPath("$ws/work")).toStep().args,
        )
        assertEquals(
            listOf("-c", "lz4 -l -12 --favor-decSpeed -c \"$1\" > \"$2\"", "sh", "$ws/ramdisk.cpio", "$ws/ramdisk.lz4"),
            BootOps.compressRamdisk(
                RamdiskCompressionKind.LZ4_LEGACY,
                ToolPath("$ws/ramdisk.cpio"),
                ToolPath("$ws/ramdisk.lz4"),
            ).toStep().args,
        )

        val repackCpioOp = BootOps.repackRamdiskCpio(
            ToolPath("$ws/workbench/boot/boot/ramdisk"),
            ToolPath("$ws/workbench/boot/boot/ramdisk.new.cpio"),
            ToolPath("$ws/workbench/boot/boot/fakeroot.state"),
        )
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    BootOps.REPACK_RAMDISK_CPIO_SCRIPT,
                    "sh",
                    "$ws/workbench/boot/boot/ramdisk",
                    "$ws/workbench/boot/boot/ramdisk.new.cpio",
                    "/opt/tools/mkbootfs",
                    "$ws/workbench/boot/boot/fakeroot.state",
                ),
            ),
            repackCpioOp.toStep(pinnedTools = mapOf("mkbootfs" to "/opt/tools/mkbootfs")),
        )

        assertEquals(
            StepCommand(
                "sh",
                listOf("-c", BootOps.DTB_UNPACK_SCRIPT, "sh", "$ws/workbench/boot/boot", "dtc"),
            ),
            BootOps.unpackDtb(ToolPath("$ws/workbench/boot/boot")).toStep(),
        )

        val patchKernelOp = BootOps.patchKernelWithKptools(
            ToolPath("$ws/workbench/boot/boot/unpacked/kernel"),
            ToolPath("$ws/workbench/boot/boot/.skey"),
            ToolPath("$ws/workbench/boot/kpimg"),
        )
        assertEquals(
            "/opt/tools/kptools",
            patchKernelOp.toStep(pinnedTools = mapOf("kptools" to "/opt/tools/kptools")).args[5],
        )

        val vbmetaOp =
            BootOps.patchVbmetaFlagsBytes(ToolPath("$ws/out/vbmeta.img.partial"), "\\000\\000\\000\\003", 120)
        assertEquals(
            listOf(
                "-c",
                "printf '\\000\\000\\000\\003' | dd of=\"$1\" bs=1 seek=120 conv=notrunc status=none",
                "sh",
                "$ws/out/vbmeta.img.partial",
            ),
            vbmetaOp.toStep().args,
        )
    }

    @Test
    fun `WorkbenchOps ContentOps CompareOps ApkInspectorOps StorageOps and DeviceFirmwareOps match byte for byte`() {
        val toolPathOp = WorkbenchOps.toolPath("adb")
        assertEquals(listOf("-c", WorkbenchOps.TOOL_PATH_SCRIPT, "sh", "adb"), toolPathOp.toStep().args)
        assertEquals("/opt/tools/adb", toolPathOp.parseResult(CommandExecutionResult(0, "/opt/tools/adb\n", "", 1L)))

        val resolvesInsideOp = WorkbenchOps.folderResolvesInside(
            ToolPath("$ws/work/a"),
            ToolPath("$ws/work"),
            ToolPath(ws),
        )
        assertEquals(
            listOf("-c", WorkbenchOps.FOLDER_RESOLVES_INSIDE_SCRIPT, "sh", "$ws/work/a", "$ws/work", ws),
            resolvesInsideOp.toCheckStep().command.args,
        )

        val syntaxOp = ContentOps.checkShellSyntax("echo hi")
        assertEquals(ToolRisk.READ_ONLY, syntaxOp.risk)
        assertNull(syntaxOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertEquals("syntax error", syntaxOp.parseResult(CommandExecutionResult(2, "", "syntax error\n", 1L)))

        val dexOp = ApkInspectorOps.hasClassesDex(ToolPath("$ws/app.apk"))
        assertTrue(dexOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertFalse(dexOp.parseResult(CommandExecutionResult(1, "", "", 1L)))

        assertEquals(
            listOf("-c", StorageOps.USAGE_SCRIPT, "sh", ws, "work", "out"),
            StorageOps.usage(ToolPath(ws), listOf("work", "out")).toStep().args,
        )

        val logicalOp = DeviceFirmwareOps.logicalPartitions(ToolPath("$ws/firmware/extracted"))
        assertEquals(
            listOf("-c", DeviceFirmwareOps.LOGICAL_SCRIPT, "sh", "$ws/firmware/extracted"),
            logicalOp.toStep().args,
        )
        assertEquals(
            listOf("system", "vendor"),
            logicalOp.parseResult(CommandExecutionResult(0, "system\nvendor\n", "", 1L)),
        )
    }

    @Test
    fun `ArchiveBrowseOps ImageBrowserOps DeviceOps PhoneOps and ErofsTrialOps match scripts and pin tools`() {
        val browseOp = ArchiveBrowseOps.extract(
            ToolPath("$ws/cache"),
            ToolPath("$ws/dest"),
            ToolPath("$ws/fw.zip"),
            listOf("nested.tar"),
            listOf("system.img"),
        )
        val browseStep = browseOp.toStep(pinnedTools = mapOf("7zz" to "/opt/tools/7zz"))
        assertEquals("/opt/tools/7zz", browseStep.args[4])
        assertEquals(
            listOf(
                "-c",
                ArchiveBrowseOps.SCRIPT,
                "sh",
                "extract",
                "/opt/tools/7zz",
                "$ws/cache",
                "$ws/dest",
                "$ws/fw.zip",
                "nested.tar",
                "--",
                "system.img",
            ),
            browseStep.args,
        )

        val readMounted = ImageBrowserOps.readMountedImage(
            useFuse2fs = true,
            image = ToolPath("$ws/raw/system.img"),
            mountPoint = ToolPath("$ws/mnt"),
            fsName = "ext4",
            findPrintfFormat = "%y\\t%s\\n",
        )
        assertEquals(
            "/opt/tools/fuse2fs",
            readMounted.toStep(pinnedTools = mapOf("fuse2fs" to "/opt/tools/fuse2fs")).args[3],
        )

        val lpdumpSparse = ImageBrowserOps.lpdumpSparse(ToolPath("$ws/super.img"))
        val lpdumpStep = lpdumpSparse.toStep(
            pinnedTools = mapOf(
                "simg2img" to "/opt/simg2img",
                "lpdump" to "/opt/lpdump",
            ),
        )
        assertEquals(
            listOf(
                "-c",
                ImageBrowserOps.LPDUMP_SPARSE_SCRIPT,
                "sh",
                "/opt/simg2img",
                "/opt/lpdump",
                "$ws/super.img",
            ),
            lpdumpStep.args,
        )

        val checkDevice = DeviceOps.runPhoneCheck("SER123", 50)
        assertEquals("/opt/adb", checkDevice.toStep(pinnedTools = mapOf("adb" to "/opt/adb")).args[3])

        val phoneList = PhoneOps.listDevices(fastboot = false)
        assertEquals("/opt/adb", phoneList.toStep(pinnedTools = mapOf("adb" to "/opt/adb")).args[3])

        val trialOp = ErofsTrialOps.timedMkfs(
            ErofsTrialRequest(
                outImage = ToolPath("$ws/workbench/trial/vendor.img"),
                sourceTree = ToolPath("$ws/work/vendor"),
                mountPoint = "vendor",
                blockSize = 4096,
                compression = "lz4hc,9",
                dedupe = true,
                clusterKib = 64,
                fsConfig = ToolPath("$ws/work/configs/fs_config-vendor"),
                fileContexts = ToolPath("$ws/work/configs/file_context-vendor"),
            ),
        )
        assertEquals(
            listOf(
                "-c",
                ErofsTrialOps.TIMED_SCRIPT,
                "sh",
                "/opt/mkfs.erofs",
                "$ws/workbench/trial/vendor.img",
                "-b",
                "4096",
                "-C",
                "65536",
                "-E",
                "dedupe,fragments",
                "-z",
                "lz4hc,9",
                "--file-contexts",
                "$ws/work/configs/file_context-vendor",
                "--fs-config-file",
                "$ws/work/configs/fs_config-vendor",
                "--mount-point",
                "vendor",
                "--quiet",
                "$ws/workbench/trial/vendor.img",
                "$ws/work/vendor",
            ),
            trialOp.toStep(pinnedTools = mapOf("mkfs.erofs" to "/opt/mkfs.erofs")).args,
        )
    }
}
