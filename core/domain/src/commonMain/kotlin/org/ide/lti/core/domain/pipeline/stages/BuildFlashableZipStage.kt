/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline.stages

import io.ltirom.tooling.adapters.avbtool.AddHashFooterCommand
import io.ltirom.tooling.adapters.avbtool.AddHashtreeFooterCommand
import io.ltirom.tooling.adapters.avbtool.EraseFooterCommand
import io.ltirom.tooling.adapters.avbtool.ExtractPublicKeyCommand
import io.ltirom.tooling.adapters.avbtool.InfoImageCommand
import io.ltirom.tooling.adapters.avbtool.VerifyImageCommand
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.Zip
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.RuntimeKeys
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.StageDefinition
import org.ide.lti.core.domain.pipeline.digestToken
import org.ide.lti.core.domain.pipeline.text.BuildPropStamper
import org.ide.lti.core.domain.pipeline.text.DynamicPartitionsOpListWriter
import org.ide.lti.core.domain.pipeline.text.OtaMetadataWriter
import org.ide.lti.core.domain.pipeline.text.UpdaterScriptWriter
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.CoverageCheckRequest
import org.ide.lti.core.domain.pipeline.toolkit.KernelFacts
import org.ide.lti.core.domain.pipeline.toolkit.SuperBudget
import org.ide.lti.core.domain.target.computeTargetDigest
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.target.MetadataPolicy
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.PackageType
import io.ltirom.tooling.adapters.brotli.ExecuteCommand as BrotliCommand
import io.ltirom.tooling.adapters.cat.ExecuteCommand as CatCommand
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.du.ExecuteCommand as DuCommand
import io.ltirom.tooling.adapters.fsckerofs.ExecuteCommand as FsckErofsCommand
import io.ltirom.tooling.adapters.img2sdat.ExecuteCommand as Img2sdatCommand
import io.ltirom.tooling.adapters.lpmake.ExecuteCommand as LpmakeCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.mkfserofs.ExecuteCommand as MkfsErofsCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sha1sum.ExecuteCommand as Sha1SumCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256SumCommand
import io.ltirom.tooling.adapters.signapk.ExecuteCommand as SignapkCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.unzip.ExecuteCommand as UnzipCommand
import io.ltirom.tooling.adapters.zip.ExecuteCommand as ZipCommand

@Serializable
private data class PackagingPolicy(
    val excludeVbmeta: Boolean,
    val recoverySystemMountPoint: String,
    val metadataPolicy: MetadataPolicy,
    val bootSlots: List<String>,
)

/**
 * Stage 5 — EROFS images with AVB footers, stock boot chain, super metadata, block-dat members,
 * generated META-INF, zip + sign, policy assertions (contract Stage 5).
 *
 * Every size, digest and salt comes from a captured step result; nothing is defaulted.
 */
class BuildFlashableZipStage : StageDefinition {
    override val id: StageId = StageId.BUILD_FLASHABLE_ZIP

    override val requiredToolIds: Set<String> = setOf(
        "mkfs.erofs", "fsck.erofs", "avbtool", "lpmake", "img2sdat", "brotli", "zip", "unzip", "signapk", "erofsfuse",
        "fusermount3",
        "find", "getfattr",
        "sha256sum", "sha1sum", "stat", "cp", "rm", "mkdir", "cat",
        // The A/B OTA's payload writer and its signatures (AbOtaPackage.SCRIPT).
        "python3", "openssl",
    )

    override val optionalToolIds: Set<String> = setOf(
        "mke2fs", "e2fsdroid", "dumpe2fs", "e2fsck", "fuse2fs", "make_f2fs", "sload_f2fs", "fsck.f2fs", "dump.f2fs",
    )

    // Key digests are captured inside the stage, so the input key uses the key *references*;
    // the output digest (which covers the footered images) catches a key swap.
    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String =
        CacheKeys.stage5BuildZipKey(
            previousStageCacheKey,
            ctx.snapshot,
            ctx.snapshot.build.signing.avbKeyRef,
            ctx.snapshot.build.signing.platformKeyRef,
            computeTargetDigest(ctx.target),
        )

    override fun cacheInputFiles(ctx: StageContext): List<String> {
        val platform = ctx.snapshot.build.signing.platformKeyRef
        return listOf(ctx.snapshot.build.signing.avbKeyRef) + PLATFORM_KEY_FILES.map { "$platform.$it" }
    }

    override fun outputs(ctx: StageContext): List<String> = WorkTreeAssemblyStage.afterFolding(ctx).target
        .dynamicPartitions.map { "out/images/$it.img" } +
        listOfNotNull(flashableRelPath(ctx).takeIf { ctx.snapshot.build.packageType.flashable })
            .plus(listOfNotNull(otaRelPath(ctx).takeIf { ctx.snapshot.build.packageType.abOta }))
            .flatMap { listOf(it, "$it.sha256") } +
        (if (!ctx.snapshot.build.signing.signPackage) listOf(UNSIGNED_MARKER) else emptyList()) +
        BuildChecks.extraPackageFiles(ctx)

    override fun plan(ctx: StageContext): List<PipelineStep> = WorkTreeAssemblyStage.afterFolding(ctx).let { built ->
        leftOutPartitions(built)?.let(::listOf) ?: planBuild(built)
    }

    private fun planBuild(ctx: StageContext): List<PipelineStep> {
        val coverage = PipelineStep.Host(
            label = "check coverage",
            resultKey = COVERAGE_RESULT_KEY,
            request = CoverageCheckRequest(ctx.target.dynamicPartitions),
        )
        val refusal = BuildChecks.coverageRefusal(ctx)
        val unsupported = filesystemCheck(ctx)
        return when {
            unsupported != null -> listOf(unsupported)
            refusal != null -> listOf(coverage, refusal)
            else -> buildSteps(ctx, coverage)
        }
    }

    private fun buildSteps(ctx: StageContext, coverage: PipelineStep): List<PipelineStep> {
        val steps = mutableListOf(coverage)
        steps += BuildChecks.linkSteps(ctx)
        steps += BuildChecks.mountTableSteps(ctx)
        steps += BuildChecks.kernelFilesystemSteps(ctx)
        steps += BuildChecks.apkSignatureSteps(ctx)
        steps += BuildChecks.vintfSteps(ctx)
        val ws = ctx.wsPath
        val stage = ctx.abs(STAGE_DIR)
        // Staging starts empty: a member an earlier build left there must not reach this package.
        steps += PipelineStep.Tool(RmCommand(recursiveForce = true, paths = listOf(stage)).toStep(ws), "clean staging")
        steps += PipelineStep.Tool(
            MkdirCommand(
                parents = true,
                directories = listOf(
                    ctx.abs(AVB_PUBKEY).substringBeforeLast('/'),
                    ctx.abs("out/images"),
                    "$stage/META-INF/com/google/android",
                    "$stage/META-INF/com/android",
                ),
            ).toStep(ws),
            "mkdir staging",
        )
        // The public half of the key the images are signed with, not a fixed file that may belong to another key.
        steps += PipelineStep.Tool(
            ExtractPublicKeyCommand(
                key = ctx.abs(ctx.snapshot.build.signing.avbKeyRef),
                output = ctx.abs(AVB_PUBKEY),
            ).toStep(ws),
            "extract avb public key",
        )
        steps += PipelineStep.Tool(
            command = Sha1SumCommand(files = listOf(ctx.abs(AVB_PUBKEY))).toStep(ws),
            label = "sha1 avb pubkey",
            resultKey = RuntimeKeys.AVB_PUBKEY_SHA1,
        )
        if (ctx.snapshot.build.signing.signPackage) {
            steps += PipelineStep.Tool(
                command = Sha1SumCommand(files = listOf(platformKey(ctx, "x509.pem"))).toStep(ws),
                label = "sha1 platform cert",
                resultKey = PLATFORM_CERT_SHA1,
            )
        }
        // The device reports this build as build_info.txt names it (the updater compares ro.lti.timestamp).
        ctx.longValue(RuntimeKeys.RUN_TIMESTAMP)?.let { timestamp ->
            steps += PipelineStep.EditFile(
                WorkTreeAssemblyStage.BUILD_PROP,
                { BuildPropStamper.stampRelease(it, ctx.target.id, ctx.snapshot.assembly.romVersion, timestamp) },
                "stamp ro.lti.*",
            )
        }
        // The package metadata comes from the built tree's build.prop (stamped by Assemble). It is read here, in
        // this stage: a value this long is not kept across runs, so Extract's copy is gone when Extract is cached.
        steps += PipelineStep.Tool(
            command = CatCommand(files = listOf(ctx.abs(WorkTreeAssemblyStage.BUILD_PROP))).toStep(ws),
            label = "read build.prop",
            resultKey = PACKAGE_BUILD_PROP,
        )
        // The A/B payload's Virtual A/B settings follow the ROM's ro.virtual_ab.* properties (vendor's build.prop).
        if (ctx.snapshot.build.packageType.abOta && "vendor" in ctx.target.dynamicPartitions) {
            steps += PipelineStep.Tool(
                command = CatCommand(files = listOf(ctx.abs("work/vendor/build.prop"))).toStep(ws),
                label = "read vendor build.prop",
                resultKey = VENDOR_BUILD_PROP,
            )
        }
        ctx.target.dynamicPartitions.forEach { p -> steps += imageSteps(ctx, p) }
        if (ctx.target.dynamicPartitions.all { ctx.has(footeredSize(it)) }) {
            ctx.target.packagePolicy.flashableBootPartitions.forEach { b -> steps += bootSteps(ctx, b) }
            steps += superSteps(ctx)
            val type = ctx.snapshot.build.packageType
            if (type.flashable) ctx.target.dynamicPartitions.forEach { p -> steps += blockDatSteps(ctx, p) }
            // build_info.txt and the changelog are for Release metadata whichever package is built.
            steps += generatedMembers(ctx)
            if (type.flashable) steps += packageSteps(ctx)
            if (type.abOta) metadataParams(ctx)?.let { steps += AbOtaSteps.steps(ctx, STAGE_DIR, it) }
            steps += BuildChecks.extraPackageSteps(ctx)
            // The marker says whether this build's packages are signed, whichever package types were built.
            steps += if (ctx.snapshot.build.signing.signPackage) {
                PipelineStep.Tool(
                    RmCommand(force = true, paths = listOf(ctx.abs(UNSIGNED_MARKER))).toStep(ws),
                    "clear UNSIGNED",
                )
            } else {
                PipelineStep.WriteFile(UNSIGNED_MARKER, "UNSIGNED\n".encodeToByteArray(), "write $UNSIGNED_MARKER")
            }
        }
        return steps
    }

    private fun imageSteps(ctx: StageContext, p: String): List<PipelineStep> {
        val steps = mutableListOf<PipelineStep>()
        val built = FilesystemImageSteps.image(ctx, p, steps) { erofsSteps(ctx, p) }
        if (!built) return steps
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        steps += BuildChecks.verifySteps(ctx, p)
        steps += PipelineStep.Tool(
            Sha256SumCommand(files = listOf(img)).toStep(ws),
            "sha256 $p",
            resultKey = RuntimeKeys.imageSha256(p),
        )
        steps += PipelineStep.Tool(
            StatCommand(format = "%s", files = listOf(img)).toStep(ws),
            "stat $p",
            resultKey = RuntimeKeys.imageSize(p),
        )
        // What the image holds, so Build & Sign can say how much the filesystem saved over the files themselves.
        steps += PipelineStep.Tool(
            DuCommand(sizeBytes = true, apparentSize = true, paths = listOf(ctx.abs("work/$p"))).toStep(ws),
            "content size $p",
            resultKey = contentSize(p),
        )
        val imageSize = ctx.longValue(RuntimeKeys.imageSize(p))
        val salt = ctx.value(RuntimeKeys.imageSha256(p))?.digestToken()
        if (imageSize != null && salt != null) {
            steps += PipelineStep.AvbSizeSearch(imageSize, RuntimeKeys.partitionSize(p), "avb size search $p")
            ctx.longValue(RuntimeKeys.partitionSize(p))?.let {
                steps += footerSteps(ctx, p, salt, it)
                ReusedImage.record(ctx, p)?.let(steps::add)
            }
        }
        return steps
    }

    /** [p] as EROFS; null until the boot kernel is read (it decides whether the image is deduplicated). */
    private fun erofsSteps(ctx: StageContext, p: String): List<PipelineStep>? {
        val kernel = ctx.value(BuildChecks.KERNEL_KEY) ?: return null
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        val steps = mutableListOf<PipelineStep>()
        val compression = BuildFilesystems.erofsCompression(ctx.snapshot.build, p)
            .takeUnless { it == BuildFilesystems.NO_COMPRESSION }
        val dedupe = BuildFilesystems.erofsDedupe(ctx.snapshot.build, p, KernelFacts.parse(kernel)?.version)
        steps += PipelineStep.Tool(
            MkfsErofsCommand(
                quiet = true,
                Z = compression,
                C = BuildFilesystems.erofsCluster(ctx.snapshot.build, p)?.toString(),
                B = ctx.snapshot.build.blockSize.toString(),
                mountPoint = if (p == "system") "/" else p,
                fsConfigFile = ctx.abs("work/configs/fs_config-$p"),
                fileContexts = ctx.abs("work/configs/file_context-$p"),
                E = DEDUPE.takeIf { dedupe },
                T = EROFS_TIMESTAMP,
                positionalArgs = listOf(img, ctx.abs("work/$p")),
            ).toStep(ws),
            "mkfs.erofs $p",
        )
        // The filesystem's own consistency check: a corrupt image is caught here, not at the next boot.
        steps += PipelineStep.Tool(FsckErofsCommand(positionalArgs = listOf(img)).toStep(ws), "fsck.erofs $p")
        return steps
    }

    private fun footerSteps(ctx: StageContext, p: String, salt: String, partitionSize: Long): List<PipelineStep> {
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        val steps = mutableListOf<PipelineStep>()
        val key = ctx.abs(ctx.snapshot.build.signing.avbKeyRef)
        steps += PipelineStep.Tool(
            AddHashtreeFooterCommand(
                image = img,
                partitionSize = partitionSize.toString(),
                partitionName = p,
                hashAlgorithm = "sha256",
                algorithm = "SHA256_RSA4096",
                key = key,
                salt = salt,
                // No FEC: avbtool would need the `fec` helper on PATH, and with stock vbmeta flashed with
                // verification off the hashtree is not checked anyway (LtiRom's bash build adds none).
                doNotGenerateFec = true,
            ).toStep(ws),
            "add_hashtree_footer $p",
        )
        steps += PipelineStep.Tool(
            VerifyImageCommand(image = img, key = key).toStep(ws),
            "verify_image $p",
        )
        steps += PipelineStep.Tool(
            command = InfoImageCommand(image = img).toStep(ws),
            label = "info_image $p",
            resultKey = RuntimeKeys.footerInfo(p),
            expectStdoutContains = listOf(
                "Partition Name:",
                p,
                "Hash Algorithm:",
                "sha256",
                "Algorithm:",
                "SHA256_RSA4096",
            ),
        )
        steps += PipelineStep.Tool(
            StatCommand(format = "%s", files = listOf(img)).toStep(ws),
            "stat footered $p",
            resultKey = footeredSize(p),
        )
        steps += PipelineStep.Check("image aligned $p") { values ->
            val size = values[footeredSize(p)]?.trim()?.toLongOrNull()
            when {
                size == null -> "No size captured for out/images/$p.img"
                size % BLOCK != 0L -> "out/images/$p.img size $size is not a multiple of $BLOCK"
                else -> null
            }
        }
        return steps
    }

    /**
     * The boot-chain image Assemble prepared (`work/kernel/`, vendor footer erased or kept). With signing on it
     * is re-signed with the workspace AVB key at the device's partition size, as LtiRom's resign_boot_chain.sh
     * does; vbmeta is never packaged, so the device must run with stock vbmeta flashed with verification off.
     */
    private fun bootSteps(ctx: StageContext, b: String): List<PipelineStep> {
        val ws = ctx.wsPath
        val staged = ctx.abs("$STAGE_DIR/$b.img")
        val expected = bootPartitionBytes(ctx.target, b)
        val steps = mutableListOf<PipelineStep>(
            PipelineStep.Tool(
                CpCommand(paths = listOf(ctx.abs("work/kernel/$b.img"), staged)).toStep(ws),
                "stage $b",
            ),
        )
        if (ctx.snapshot.build.signing.signImages) {
            steps += PipelineStep.Tool(
                EraseFooterCommand(image = staged).toStep(ws),
                label = "erase footer $b",
                resultKey = "boot.$b.erase",
                allowFailure = true,
            )
            steps += PipelineStep.Tool(
                AddHashFooterCommand(
                    image = staged,
                    partitionSize = expected.toString(),
                    partitionName = b,
                    hashAlgorithm = "sha256",
                    algorithm = "SHA256_RSA4096",
                    key = ctx.abs(ctx.snapshot.build.signing.avbKeyRef),
                ).toStep(ws),
                "sign $b",
            )
        }
        steps += PipelineStep.Tool(
            StatCommand(format = "%s", files = listOf(staged)).toStep(ws),
            "stat $b",
            resultKey = stagedBootSize(b),
        )
        steps += PipelineStep.Check("$b size") { values ->
            val size = values[stagedBootSize(b)]?.trim()?.toLongOrNull()
            if (size == expected) null else "$b.img is $size bytes; the device declares $expected"
        }
        steps += PipelineStep.Tool(
            InfoImageCommand(image = staged).toStep(ws),
            "avbtool info $b",
        )
        return steps
    }

    private fun superSteps(ctx: StageContext): List<PipelineStep> {
        val ws = ctx.wsPath
        val target = ctx.target
        val group = target.superGroupName
        val infos = partitionInfos(ctx)
        val partitions = target.dynamicPartitions.map { "$it:readonly:0:$group" }
        return listOf(
            PipelineStep.Check("images fit super group") {
                SuperBudget.overflow(
                    infos.associate { it.partitionName to it.sizeBytes },
                    group,
                    target.superGroupBytes,
                )
            },
            PipelineStep.Tool(
                LpmakeCommand(
                    metadataSize = "65536",
                    superName = "super",
                    metadataSlots = target.superMetadataSlots.toString(),
                    device = "super:${target.superPartitionBytes}",
                    group = "$group:${target.superGroupBytes}",
                    virtualAb = target.virtualAb,
                    alignment = ctx.snapshot.build.alignment?.toString(),
                    partition = partitions,
                    output = ToolPath(ctx.abs("$STAGE_DIR/unsparse_super_empty.img")),
                ).toStep(ws),
                "lpmake",
            ),
            PipelineStep.WriteFile(
                "$STAGE_DIR/dynamic_partitions_op_list",
                DynamicPartitionsOpListWriter.generateOpList(group, target.superGroupBytes, infos).encodeToByteArray(),
            ),
            PipelineStep.WriteFile(
                "$STAGE_DIR/avb-images.txt",
                DynamicPartitionsOpListWriter.generateAvbImages(infos).encodeToByteArray(),
            ),
        )
    }

    private fun blockDatSteps(ctx: StageContext, p: String): List<PipelineStep> {
        val ws = ctx.wsPath
        val stage = ctx.abs(STAGE_DIR)
        return listOf(
            PipelineStep.Tool(
                Img2sdatCommand(outDir = ToolPath(stage), positionalArgs = listOf(ctx.abs("out/images/$p.img")))
                    .toStep(ws),
                "img2sdat $p",
            ),
            PipelineStep.Tool(
                BrotliCommand(
                    force = true,
                    quality = ctx.snapshot.build.brotliLevel.toString(),
                    output = "$stage/$p.new.dat.br",
                    inputFile = "$stage/$p.new.dat",
                ).toStep(ws),
                "brotli $p",
            ),
            PipelineStep.Tool(RmCommand(force = true, paths = listOf("$stage/$p.new.dat")).toStep(ws), "rm dat $p"),
        )
    }

    private fun generatedMembers(ctx: StageContext): List<PipelineStep> {
        val buildProp = ctx.value(PACKAGE_BUILD_PROP)
        val incremental = BuildPropStamper.prop(buildProp, "ro.build.version.incremental")
        // Since Android 15 ro.build.fingerprint is derived at boot; build.prop carries the system one (as
        // LtiRom's build_flashable_zip.sh uses for post-build).
        val fingerprint = BuildPropStamper.prop(buildProp, "ro.build.fingerprint")
            ?: BuildPropStamper.prop(buildProp, "ro.system.build.fingerprint")
        val sdk = BuildPropStamper.prop(buildProp, "ro.build.version.sdk")
        val patch = BuildPropStamper.prop(buildProp, "ro.build.version.security_patch")
            ?: ctx.snapshot.acquisition.firmware.securityPatch
        val timestamp = ctx.longValue(RuntimeKeys.RUN_TIMESTAMP)
        val date = ctx.value(RuntimeKeys.RUN_DATE)
        val missing = listOfNotNull(
            "ro.build.version.incremental".takeIf { incremental == null },
            "ro.build.fingerprint".takeIf { fingerprint == null },
            "ro.build.version.sdk".takeIf { sdk == null },
            "run timestamp".takeIf { timestamp == null || date == null },
        )
        if (missing.isNotEmpty()) {
            return listOf(
                PipelineStep.Check("stock build.prop fields") {
                    "Cannot generate package metadata; missing ${missing.joinToString()}"
                },
            )
        }
        val rawScript = UpdaterScriptWriter.generate(
            ctx.target,
            ctx.target.packagePolicy,
            ctx.snapshot.assembly.romVersion,
        )
        val script = buildString {
            append(
                "# package_policy: metadataPolicy=${ctx.target.packagePolicy.metadataPolicy}, " +
                    "excludeVbmeta=${ctx.target.packagePolicy.excludeVbmeta}\n",
            )
            append(rawScript)
        }
        val buildInfo = org.ide.lti.core.domain.pipeline.text.BuildInfoWriter.generate(
            org.ide.lti.core.domain.pipeline.text.BuildInfoWriter.BuildInfoParams(
                device = ctx.target.id,
                version = ctx.snapshot.assembly.romVersion,
                timestamp = requireNotNull(timestamp),
                incremental = requireNotNull(incremental),
                securityPatch = patch,
            ),
        )
        val metadata = OtaMetadataWriter.generate(requireNotNull(metadataParams(ctx)))
        val changelog = "# LtiRom ${ctx.snapshot.assembly.romVersion} for ${ctx.target.name}\n\n" +
            "Built $date from ${ctx.snapshot.acquisition.firmware.version} (${ctx.snapshot.acquisition.region.name}).\n"

        val policy = PackagingPolicy(
            excludeVbmeta = ctx.target.packagePolicy.excludeVbmeta,
            recoverySystemMountPoint = ctx.target.packagePolicy.recoverySystemMountPoint,
            metadataPolicy = ctx.target.packagePolicy.metadataPolicy,
            bootSlots = ctx.target.packagePolicy.bootSlots,
        )
        val policyJson = ConfigurationSnapshot.canonicalJson.encodeToString(policy)

        return listOf(
            PipelineStep.Check("updater-script policy") {
                val updates = rawScript.lineSequence().count { it.contains("block_image_update(") }
                when {
                    updates != ctx.target.dynamicPartitions.size ->
                        "updater-script has $updates block_image_update calls, " +
                            "expected ${ctx.target.dynamicPartitions.size}"

                    ctx.target.packagePolicy.excludeVbmeta && rawScript.contains("vbmeta") ->
                        "updater-script must not reference vbmeta"

                    else -> null
                }
            },
            PipelineStep.WriteFile(
                relPath = "work/package/policy.json",
                content = policyJson.encodeToByteArray(),
                label = "write work/package/policy.json",
            ),
            PipelineStep.WriteFile("$STAGE_DIR/META-INF/com/google/android/updater-script", script.encodeToByteArray()),
            PipelineStep.WriteVendoredFile(
                "$STAGE_DIR/META-INF/com/google/android/update-binary",
                UPDATE_BINARY_RESOURCE,
            ),
            PipelineStep.WriteFile("$STAGE_DIR/META-INF/com/android/metadata", metadata.encodeToByteArray()),
            PipelineStep.WriteFile("$STAGE_DIR/build_info.txt", buildInfo.encodeToByteArray()),
            PipelineStep.WriteFile("$STAGE_DIR/changelog.md", changelog.encodeToByteArray()),
        )
    }

    /**
     * What both packages' metadata says about the build (from the built tree's build.prop and the run's time);
     * null until those are read, or when build.prop lacks one ([generatedMembers] says which).
     */
    private fun metadataParams(ctx: StageContext): OtaMetadataWriter.OtaMetadataParams? {
        val buildProp = ctx.value(PACKAGE_BUILD_PROP)
        fun prop(key: String) = BuildPropStamper.prop(buildProp, key)
        // Since Android 15 ro.build.fingerprint is derived at boot; build.prop carries the system one.
        val fingerprint = prop("ro.build.fingerprint") ?: prop("ro.system.build.fingerprint")
        val incremental = prop("ro.build.version.incremental")
        val sdk = prop("ro.build.version.sdk")
        val timestamp = ctx.longValue(RuntimeKeys.RUN_TIMESTAMP)
        return if (fingerprint == null || incremental == null || sdk == null || timestamp == null) {
            null
        } else {
            OtaMetadataWriter.OtaMetadataParams(
                postBuild = fingerprint,
                postBuildIncremental = incremental,
                postSdkLevel = sdk,
                postSecurityPatchLevel = prop("ro.build.version.security_patch")
                    ?: ctx.snapshot.acquisition.firmware.securityPatch,
                postTimestamp = timestamp,
                preDevice = ctx.target.id,
            )
        }
    }

    private fun packageSteps(ctx: StageContext): List<PipelineStep> {
        val ws = ctx.wsPath
        val stage = ctx.abs(STAGE_DIR)
        val signed = ctx.abs(flashableRelPath(ctx))
        val steps = mutableListOf<PipelineStep>()
        steps += PipelineStep.Tool(
            Zip.normalizeTimestamps(stageDir = ToolPath(stage), epochSeconds = REPRODUCIBLE_EPOCH).toStep(ws),
            "normalize staging timestamps",
        )
        // zip adds to an existing archive: start from none, or a failed run's members would stay in it.
        steps += PipelineStep.Tool(
            RmCommand(force = true, paths = listOf("$stage/rom.zip")).toStep(ws),
            "remove old rom.zip",
        )
        steps += PipelineStep.Tool(
            ZipCommand(
                store = true,
                noExtra = true,
                recursePaths = true,
                zipfile = "rom.zip",
                // Named one by one: the service runs commands without a shell, so a glob would reach zip
                // unexpanded and the block-dat members would be left out.
                files = listOf("META-INF/com/android") +
                    ctx.target.dynamicPartitions.flatMap { listOf("$it.new.dat.br", "$it.patch.dat") },
            ).toStep(stage),
            "zip stored members",
        )
        val level = ctx.snapshot.build.level ?: DEFAULT_ZIP_LEVEL
        steps += PipelineStep.Tool(
            ZipCommand(
                store = level == 0,
                level1 = level == 1,
                level2 = level == 2,
                level3 = level == 3,
                level4 = level == 4,
                level5 = level == 5,
                level6 = level == 6,
                level7 = level == 7,
                level8 = level == 8,
                level9 = level == 9,
                noExtra = true,
                recursePaths = true,
                zipfile = "rom.zip",
                files = listOf("."),
                exclude = listOf("META-INF/com/android/*", "*.new.dat.br", "*.patch.dat", "rom.zip"),
            ).toStep(stage),
            "zip deflated members",
        )

        if (ctx.snapshot.build.signing.signPackage) {
            val signapkArgs = mutableListOf("-w")
            if (ctx.snapshot.build.alignment != null) {
                signapkArgs += listOf("-a", ctx.snapshot.build.alignment.toString())
            }
            signapkArgs += listOf(
                platformKey(ctx, "x509.pem"),
                platformKey(ctx, "pk8"),
                "$stage/rom.zip",
                signed,
            )
            steps += PipelineStep.Tool(
                SignapkCommand(positionalArgs = signapkArgs).toStep(ws),
                "signapk",
            )
        } else {
            steps += PipelineStep.Tool(
                CpCommand(paths = listOf("$stage/rom.zip", signed)).toStep(ws),
                "copy unsigned zip",
            )
        }

        steps += PipelineStep.Tool(
            Sha256SumCommand(files = listOf(signed)).toStep(ws),
            "sha256 zip",
            resultKey = RuntimeKeys.ZIP_SHA256,
        )
        steps += PipelineStep.Tool(
            StatCommand(format = "%s", files = listOf(signed)).toStep(ws),
            "stat zip",
            resultKey = RuntimeKeys.ZIP_SIZE,
        )
        val zipSha = ctx.value(RuntimeKeys.ZIP_SHA256)?.digestToken() ?: return steps
        steps += PipelineStep.WriteFile(
            "${flashableRelPath(ctx)}.sha256",
            "$zipSha  ${zipName(ctx)}\n".encodeToByteArray(),
        )
        steps += PipelineStep.Tool(
            UnzipCommand(list = true, archive = signed).toStep(ws),
            "list zip",
            resultKey = RuntimeKeys.ZIP_LISTING,
        )
        steps += PipelineStep.Check("flashable zip policy") { values ->
            zipPolicyVerdict(ctx, values[RuntimeKeys.ZIP_LISTING].orEmpty())
        }
        return steps
    }

    private fun zipPolicyVerdict(ctx: StageContext, listing: String): String? {
        val members = listing.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .mapNotNull { line -> line.split(Regex("\\s+"), limit = 4).getOrNull(3) }.toSet()
        val problems = mutableListOf<String>()
        ctx.target.dynamicPartitions.forEach { p ->
            if ("$p.new.dat.br" !in members || "$p.transfer.list" !in members) {
                problems += "missing block-dat members for $p"
            }
        }
        ctx.target.packagePolicy.flashableBootPartitions.forEach { b ->
            if ("$b.img" !in members) problems += "missing stock $b.img"
        }
        REQUIRED_MEMBERS.forEach { m -> if (m !in members) problems += "missing $m" }
        if (ctx.target.packagePolicy.excludeVbmeta) {
            members.filter { it.substringAfterLast('/').startsWith("vbmeta") }
                .forEach { problems += "forbidden member $it" }
        }
        return problems.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    private fun partitionInfos(ctx: StageContext): List<DynamicPartitionsOpListWriter.PartitionImageInfo> =
        ctx.target.dynamicPartitions.map { p ->
            DynamicPartitionsOpListWriter.PartitionImageInfo(
                partitionName = p,
                sizeBytes = requireNotNull(ctx.longValue(footeredSize(p))) { "No footered size for $p" },
                sha256 = requireNotNull(ctx.value(RuntimeKeys.imageSha256(p))?.digestToken()) { "No sha256 for $p" },
                pubkeySha1 = requireNotNull(ctx.value(RuntimeKeys.AVB_PUBKEY_SHA1)?.digestToken()) {
                    "No AVB pubkey sha1"
                },
            )
        }

    companion object {
        /**
         * Build writes every partition of the device, so one Extract or Assemble left out would be missing from super,
         * or come from an older tree. Such a selection stays usable for a run that stops before Build.
         */
        internal fun leftOutPartitions(ctx: StageContext): PipelineStep.Check? {
            val assembled = WorkTreeAssemblyStage.assembledPartitions(ctx)
            val extracted = ctx.snapshot.extraction.dynamicPartitions.ifEmpty { ctx.target.dynamicPartitions }
            val leftOut = ctx.target.dynamicPartitions.filter { it !in assembled || it !in extracted }
            if (leftOut.isEmpty()) return null
            return PipelineStep.Check("every partition is assembled") {
                "PARTITIONS_LEFT_OUT: ${leftOut.joinToString()} left out of Extract or Assemble: the phone needs " +
                    "every partition. Select them again, or stop the run before Build & Sign."
            }
        }

        /** Refuses a partition set to a filesystem the build cannot write (`UNSUPPORTED_FILESYSTEM`). */
        internal fun filesystemCheck(ctx: StageContext): PipelineStep.Check? {
            val unsupported = ctx.target.dynamicPartitions
                .associateWith { BuildFilesystems.of(ctx.snapshot.build, it) }
                .filterValues { it !in BuildFilesystems.SUPPORTED }
            if (unsupported.isEmpty()) return null
            return PipelineStep.Check("verify filesystem") {
                "UNSUPPORTED_FILESYSTEM: ${unsupported.entries.joinToString { "${it.key} as ${it.value}" }} cannot " +
                    "be built; choose ${BuildFilesystems.SUPPORTED.joinToString(" or ")}"
            }
        }

        const val STAGE_DIR: String = "out/package/.stage"
        const val UNSIGNED_MARKER: String = "out/package/UNSIGNED"
        private const val AVB_PUBKEY = "work/package/avb.avbpubkey"
        internal val PLATFORM_KEY_FILES: List<String> = listOf("x509.pem", "pk8", "key.pem")

        /** A file of the configured platform key pair (`keys/platform` -> `keys/platform.pk8`). */
        fun platformKey(ctx: StageContext, ext: String): String =
            ctx.abs("${ctx.snapshot.build.signing.platformKeyRef}.$ext")
        const val COVERAGE_RESULT_KEY: String = RuntimeKeys.BUILD_COVERAGE
        const val UPDATE_BINARY_RESOURCE: String = "updater/update-binary"
        const val PACKAGE_BUILD_PROP: String = "package.build.prop"
        const val VENDOR_BUILD_PROP: String = "package.vendor.build.prop"
        const val PLATFORM_CERT_SHA1: String = "keys.platform.cert.sha1"
        const val REPRODUCIBLE_EPOCH: String = "1640995200"
        const val REPRODUCIBLE_EPOCH_SECONDS: Long = 1_640_995_200L
        private const val EROFS_TIMESTAMP = REPRODUCIBLE_EPOCH
        internal const val NORMALIZE_TIMESTAMPS_SCRIPT: String =
            "find \"\$1\" -exec touch -h -d \"@\$2\" {} +"
        const val EXTRA_DIR: String = "out/extra"

        /** mkfs.erofs's data deduplication and tail fragments (`BuildFilesystems.erofsDedupe`). */
        private const val DEDUPE = "dedupe,fragments"
        private const val DEFAULT_ZIP_LEVEL = 3
        private const val BLOCK = 4096L
        private val REQUIRED_MEMBERS = listOf(
            "META-INF/com/android/otacert",
            "META-INF/com/android/metadata",
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "dynamic_partitions_op_list",
            "unsparse_super_empty.img",
            "build_info.txt",
            "changelog.md",
        )

        fun footeredSize(p: String): String = "image.$p.footeredSize"

        /** `du -sb` of `work/<p>`: the bytes of the files [p]'s image was built from. */
        fun contentSize(p: String): String = "image.$p.contentSize"

        fun ext4MeasureKey(p: String): String = "image.$p.ext4.measure"

        fun ext4TrialKey(p: String): String = "image.$p.ext4.trial"

        fun f2fsPrepareKey(p: String): String = "image.$p.f2fs.prepare"

        fun f2fsTrialKey(p: String): String = "image.$p.f2fs.trial"
        fun stagedBootSize(b: String): String = "package.boot.$b.size"

        fun zipName(ctx: StageContext): String {
            val date = requireNotNull(ctx.value(RuntimeKeys.RUN_DATE)) { "run date missing from runtime values" }
            return renderName(
                template = ctx.snapshot.build.filenameTemplate,
                version = ctx.snapshot.assembly.romVersion,
                date = date,
                device = ctx.target.id,
            )
        }

        /** The package name for [template]; the build and the Output naming preview both use this. */
        fun renderName(template: String, version: String, date: String, device: String): String = template
            .replace("{version}", version)
            .replace("{date}", date)
            .replace("{device}", device)

        /** The build's main package, which Release metadata and Publish use: the A/B OTA when it is the only one. */
        fun zipRelPath(ctx: StageContext): String = "out/package/${packageName(ctx)}"

        fun packageName(ctx: StageContext): String =
            if (ctx.snapshot.build.packageType == PackageType.AB_OTA) otaName(ctx) else zipName(ctx)

        /** The recovery flashable zip. */
        fun flashableRelPath(ctx: StageContext): String = "out/package/${zipName(ctx)}"

        /** The A/B OTA zip: the flashable zip's name with `-ota`. */
        fun otaName(ctx: StageContext): String = zipName(ctx).removeSuffix(".zip") + "-ota.zip"

        fun otaRelPath(ctx: StageContext): String = "out/package/${otaName(ctx)}"

        fun bootPartitionBytes(target: TargetDevice, image: String): Long = when (image) {
            "boot" -> target.bootPartitionBytes
            "vendor_boot" -> target.vendorBootPartitionBytes
            "init_boot" -> target.initBootPartitionBytes
            "dtbo" -> target.dtboPartitionBytes
            else -> error("No partition size declared for boot image '$image'")
        }
    }
}
