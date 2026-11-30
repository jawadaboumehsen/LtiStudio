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

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.Apk
import io.ltirom.tooling.operations.F2fs
import io.ltirom.tooling.operations.Image
import io.ltirom.tooling.operations.Kernel
import io.ltirom.tooling.operations.Links
import io.ltirom.tooling.operations.Mounts
import io.ltirom.tooling.operations.Odin
import io.ltirom.tooling.operations.Package
import io.ltirom.tooling.operations.Selinux
import io.ltirom.tooling.operations.Vintf
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.COVERAGE_RESULT_KEY
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.EXTRA_DIR
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.STAGE_DIR
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.footeredSize
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.zipName
import org.ide.lti.core.domain.pipeline.text.FstabEditor
import org.ide.lti.core.domain.pipeline.text.SidecarNormalizer
import org.ide.lti.core.domain.pipeline.toolkit.AbOtaPackage
import org.ide.lti.core.domain.pipeline.toolkit.ApkSignatures
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.BuildWarningKind
import org.ide.lti.core.domain.pipeline.toolkit.CoverageResult
import org.ide.lti.core.domain.pipeline.toolkit.DeviceLink
import org.ide.lti.core.domain.pipeline.toolkit.F2fsImage
import org.ide.lti.core.domain.pipeline.toolkit.ImageVerify
import org.ide.lti.core.domain.pipeline.toolkit.KernelFacts
import org.ide.lti.core.domain.pipeline.toolkit.LinkCheck
import org.ide.lti.core.domain.pipeline.toolkit.MountTable
import org.ide.lti.core.domain.pipeline.toolkit.PackageKind
import io.ltirom.tooling.adapters.cat.ExecuteCommand as CatCommand
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.erofsfuse.ExecuteCommand as ErofsfuseCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.fuse2fs.ExecuteCommand as Fuse2fsCommand
import io.ltirom.tooling.adapters.fusermount3.ExecuteCommand as Fusermount3Command
import io.ltirom.tooling.adapters.img2simg.ExecuteCommand as Img2simgCommand
import io.ltirom.tooling.adapters.lpmake.ExecuteCommand as LpmakeCommand
import io.ltirom.tooling.adapters.lz4.ExecuteCommand as Lz4Command
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.tar.ExecuteCommand as TarCommand
import io.ltirom.tooling.adapters.zip.ExecuteCommand as ZipCommand

/** The Build stage's toolkit checks and extra packages (spec 010): coverage gate, image verify, fastboot/Odin. */
internal object BuildChecks {
    /** In a coverage refusal: the check ran but its result could not be read (no fill repairs that). */
    const val UNREADABLE_COVERAGE: String = "unreadable coverage result"

    private const val COVERAGE_SHOWN = 20
    private const val LINKS_SHOWN = 20
    private const val MOUNT_TABLES_KEY = "build.mount.tables"

    /** The boot kernel's version and config lines (`KernelFacts.SCRIPT`), read before any image is built. */
    const val KERNEL_KEY = "build.kernel.config"
    private const val UNSIGNED_KEY = "build.apks.unsigned"

    /** What [VintfCheck.SCRIPT] printed for work/ (the Preflight reads its notes from it too). */
    const val VINTF_KEY = "build.vintf"

    /** The build tree first, then the stock one it is compared with. */
    private val LINK_TREES = listOf("work", FirmwareExtractionStage.EXTRACTED)

    /**
     * Links the build broke: every symbolic link of `work/` resolved as the phone would, and the
     * ones that end on nothing although they work in the stock trees (a debloated app's library, a moved file).
     * Refused until accepted in Build & Sign ([BuildWarningKind.BrokenLinks]).
     */
    fun linkSteps(ctx: StageContext): List<PipelineStep> {
        val steps = mutableListOf<PipelineStep>()
        val (buildTree, stockTree) = LINK_TREES
        // The stock tree is listed once the build's links are known, so the steps keep their order across re-plans.
        val build = brokenLinks(ctx, buildTree, steps)
        val stock = build?.let { brokenLinks(ctx, stockTree, steps) }
        if (build == null || stock == null) return steps
        val accepted = BuildWarningKind.BrokenLinks.name in ctx.snapshot.build.acknowledgedWarnings
        val newly = LinkCheck.newlyBroken(stock = stock, build = build)
        if (newly.isNotEmpty() && !accepted) {
            steps += PipelineStep.Check("link check") {
                "BROKEN_LINKS: ${newly.size} link(s) point at nothing, although they work in the stock firmware: " +
                    newly.take(LINKS_SHOWN).joinToString { "${it.path} -> ${it.target}" } +
                    (if (newly.size > LINKS_SHOWN) " and ${newly.size - LINKS_SHOWN} more" else "") +
                    ". Put the missing files back, or accept it in Build & Sign (Coverage)."
            }
        }
        return steps
    }

    /**
     * Every mount table that declares a dynamic partition must also declare it as the filesystem it is built as
     * (`MountTable`). The tree's fstabs are given the missing lines here; the first-stage fstab is inside a boot
     * image, so a gap there refuses the build until Assemble's mount table adds the lines to that image.
     */
    fun mountTableSteps(ctx: StageContext): List<PipelineStep> {
        val ws = ctx.wsPath
        val steps = mutableListOf<PipelineStep>(
            PipelineStep.Tool(
                Mounts.table(workspaceRoot = ToolPath(ws)).toStep(ws, pinnedTools = ctx.toolPaths),
                "read mount tables",
                MOUNT_TABLES_KEY,
            ),
        )
        val entries = ctx.value(MOUNT_TABLES_KEY)?.let(MountTable::parse) ?: return steps
        // A partition kept as shipped mounts as it always did: the stock fstab lines are its own.
        val wanted = ctx.target.dynamicPartitions.filterNot { it in ctx.snapshot.build.keepStock }
            .associateWith { BuildFilesystems.of(ctx.snapshot.build, it) }
        val (inTree, inImages) = MountTable.missing(entries, wanted).partition { it.source.startsWith("work/") }
        inTree.groupBy { it.source }.forEach { (source, gaps) ->
            val lines = gaps.associate { "/${it.partition}" to it.filesystem }
            steps += PipelineStep.EditFile(source, { FstabEditor.withFilesystems(it, lines) }, "mount lines in $source")
        }
        if (inImages.isNotEmpty()) {
            // The device tree's fstab is compiled into the dtb or dtbo: the Studio adds lines to a ramdisk only.
            val fix = if (inImages.any { ":dt" in it.source }) {
                "The device tree mounts them (Assemble > Mount table shows it); the Studio cannot edit a device " +
                    "tree, so build those partitions as "
            } else {
                "Add the mount lines in Assemble > Mount table, or build those partitions as "
            }
            steps += PipelineStep.Check("mount table") {
                "MOUNT_TABLE: " + inImages.joinToString("; ") {
                    "${it.source} mounts ${it.partition} only as ${it.declared.sorted().joinToString("/")}, " +
                        "not ${it.filesystem}"
                } + ". " + fix + inImages.first().declared.first() + "."
            }
        }
        return steps
    }

    /**
     * The boot kernel must mount every dynamic partition as the filesystem it is built as (`CONFIG_<FS>_FS`, built
     * in or a module, from the kernel's embedded config). A kernel without a config, or no boot image, says nothing.
     */
    fun kernelFilesystemSteps(ctx: StageContext): List<PipelineStep> {
        val steps = mutableListOf<PipelineStep>(
            PipelineStep.Tool(
                Kernel.facts(bootImage = ToolPath(ctx.abs("work/kernel/boot.img")))
                    .toStep(ctx.wsPath, pinnedTools = ctx.toolPaths),
                "read boot kernel config",
                KERNEL_KEY,
            ),
        )
        // An output with no CONFIG_ line at all (not the boot kernel's config) says nothing either.
        val facts = ctx.value(KERNEL_KEY)?.let(KernelFacts::parse)?.takeUnless { it.config.isNullOrEmpty() }
        val built = ctx.target.dynamicPartitions.filterNot { it in ctx.snapshot.build.keepStock }
            .associateWith { BuildFilesystems.of(ctx.snapshot.build, it) }
        val unmountable = built.filterValues { facts?.mounts(it) == false }
        val kernel = "the boot kernel${facts?.version?.let { " $it" }.orEmpty()}"
        if (facts != null && unmountable.isNotEmpty()) {
            val mountable = BuildFilesystems.SUPPORTED.filter { facts.mounts(it) == true }
            steps += PipelineStep.Check("kernel filesystems") {
                "KERNEL_FILESYSTEM: $kernel cannot mount " +
                    unmountable.entries.joinToString { "${it.key} as ${it.value}" } +
                    " (CONFIG_${unmountable.values.first().uppercase()}_FS is off). Build them as " +
                    mountable.joinToString(" or ") + "."
            }
        }
        // Deduplication asked for by hand on a kernel older than 6.1, which cannot read it.
        val version = ctx.value(KERNEL_KEY)?.let(KernelFacts::parse)?.version
        val forced = built.filter { (p, fs) ->
            fs == BuildFilesystems.EROFS && ctx.snapshot.build.partitionDedupe[p] == true &&
                BuildFilesystems.erofsDedupe(ctx.snapshot.build, p, version)
        }.keys
        if (version != null && forced.isNotEmpty() && !BuildFilesystems.kernelDedupes(version)) {
            steps += PipelineStep.Check("kernel erofs dedupe") {
                "KERNEL_FILESYSTEM: the boot kernel $version cannot read deduplicated EROFS (it needs 6.1 or " +
                    "newer): ${forced.joinToString()}. Set their deduplication to automatic or off."
            }
        }
        // A compressed EROFS image also needs the kernel's decoder for that compression (CONFIG_EROFS_FS_ZIP*).
        val readable = facts?.erofsCompressions?.takeIf { facts.mounts(BuildFilesystems.EROFS) == true }
        val undecodable = built.filterValues { it == BuildFilesystems.EROFS }.keys
            .associateWith { BuildFilesystems.erofsDecoder(ctx.snapshot.build, it) }
            .filterValues { it != null && readable != null && it !in readable }
        if (undecodable.isNotEmpty()) {
            steps += PipelineStep.Check("kernel erofs compression") {
                "KERNEL_FILESYSTEM: $kernel cannot read " +
                    undecodable.entries.joinToString { "${it.key} (${it.value})" } +
                    ": its EROFS reads " + (readable.orEmpty().ifEmpty { listOf("no") }).joinToString("/") +
                    " compression. Build them with " +
                    (readable.orEmpty().map { if (it == "lz4") "lz4hc" else it } + BuildFilesystems.NO_COMPRESSION)
                        .joinToString(" or ") + "."
            }
        }
        return steps
    }

    /**
     * Every APK of work/ must carry a signature (`ApkSignatures`): an unsigned one, dropped in by a mod or a script,
     * is not installed and its app is gone after boot. Refused until accepted ([BuildWarningKind.UnsignedApks]).
     */
    fun apkSignatureSteps(ctx: StageContext): List<PipelineStep> {
        val steps = mutableListOf<PipelineStep>(
            PipelineStep.Tool(
                Apk.signatures(workDir = ToolPath(ctx.abs("work"))).toStep(ctx.wsPath),
                "find unsigned APKs",
                UNSIGNED_KEY,
            ),
        )
        val unsigned = ctx.value(UNSIGNED_KEY)?.let(ApkSignatures::parse).orEmpty()
        val accepted = BuildWarningKind.UnsignedApks.name in ctx.snapshot.build.acknowledgedWarnings
        if (unsigned.isNotEmpty() && !accepted) {
            steps += PipelineStep.Check("apk signatures") {
                "UNSIGNED_APK: ${unsigned.size} APK(s) in work/ carry no signature, so Android will not install " +
                    "them: ${unsigned.take(LINKS_SHOWN).joinToString()}" +
                    (if (unsigned.size > LINKS_SHOWN) " and ${unsigned.size - LINKS_SHOWN} more" else "") +
                    ". Sign them in the mod or script that adds them, or accept it in Build & Sign > Coverage."
            }
        }
        return steps
    }

    /**
     * The system must meet the vendor's VINTF requirements, as AOSP's checkvintf judges them ([VintfCheck]): a
     * missing selected partition or SELinux mapping is always refused. A confirmed incompatibility must be
     * acknowledged for the specific result before Build & Sign can continue.
     */
    fun vintfSteps(ctx: StageContext): List<PipelineStep> {
        val archive = FirmwareAcquisitionStage.archiveRelPath(ctx.snapshot)
        val skuSourceChanged = ctx.snapshot.extraction.replacementImages.keys.any { it == "vendor" || it == "odm" }
        val steps = mutableListOf<PipelineStep>(
            PipelineStep.Tool(
                Vintf.check(
                    workDir = ToolPath(ctx.abs("work")),
                    dynamicPartitions = WorkTreeAssemblyStage.assembledPartitions(ctx),
                    firmwareArchive = archive.takeIf { it.isNotBlank() }?.let { ToolPath(ctx.abs(it)) },
                    skuSourceChanged = skuSourceChanged,
                ).toStep(ctx.wsPath, pinnedTools = ctx.toolPaths),
                "check vendor compatibility (VINTF)",
                VINTF_KEY,
            ),
        )
        val output = ctx.value(VINTF_KEY) ?: return steps
        VintfCheck.refusals(
            output,
            ctx.snapshot.build.vintfMismatchAcknowledgements,
            VintfCheck.acknowledgementScope(ctx.snapshot),
        ).forEach { refusal ->
            steps += PipelineStep.Check("vendor compatibility") { refusal }
        }
        return steps
    }

    /** Plans the two steps that find [tree]'s broken links into [steps]; the links once both ran, else null. */
    private fun brokenLinks(ctx: StageContext, tree: String, steps: MutableList<PipelineStep>): List<DeviceLink>? {
        val ws = ctx.wsPath
        val listKey = "build.links.$tree"
        steps += PipelineStep.Tool(
            Links.list(rootDir = ToolPath(ctx.abs(tree)), partitions = ctx.target.dynamicPartitions).toStep(ws),
            "list links in $tree",
            listKey,
        )
        val listing = ctx.value(listKey)?.let(LinkCheck::parse) ?: return null
        val endings = LinkCheck.resolve(listing)
        val paths = endings.values.filterIsInstance<LinkCheck.Ending.InTree>().map { it.treePath }.distinct()
        val missingKey = "build.links.$tree.missing"
        steps += PipelineStep.Tool(
            Links.exists(rootDir = ToolPath(ctx.abs(tree)), paths = paths).toStep(ws),
            "check link targets in $tree",
            missingKey,
        )
        val missing = ctx.value(missingKey)?.lines()?.filter(String::isNotBlank)?.toSet()
        return missing?.let { LinkCheck.broken(listing, endings, it) }
    }

    /** The refusal when a work-tree file has no fs_config or file_contexts entry (FR-015), once the check ran. */
    fun coverageRefusal(ctx: StageContext): PipelineStep.Check? {
        val json = ctx.value(COVERAGE_RESULT_KEY)
        val coverage = json?.let { runCatching { CoverageResult.decode(it) }.getOrNull() }
        // Not checked yet, or clean. An unreadable result is refused like a gap: the build must not go on blind.
        if (json == null || coverage?.isClean == true) return null
        val missing = coverage?.let { (it.uncoveredFsConfig + it.uncoveredContexts).distinct().sorted() }.orEmpty()
        val spaced = coverage?.unbuildableNames.orEmpty()
        fun listed(paths: List<String>) = paths.take(COVERAGE_SHOWN).joinToString() +
            (if (paths.size > COVERAGE_SHOWN) " and ${paths.size - COVERAGE_SHOWN} more" else "")
        val reason = if (coverage == null) {
            "COVERAGE_REFUSAL: $UNREADABLE_COVERAGE. Build again; if it stays, send the build log."
        } else if (spaced.isNotEmpty()) {
            "COVERAGE_REFUSAL: ${spaced.size} name(s) hold a space, which no permission or SELinux line can " +
                "describe: ${listed(spaced)}. Rename or delete them (Assemble > Image browser) and build again." +
                (if (missing.isEmpty()) "" else " ${missing.size} other file(s) have no permission or SELinux entry.")
        } else {
            "COVERAGE_REFUSAL: ${missing.size} file(s) have no permission or SELinux label entry, so the " +
                "image would not boot: ${listed(missing)}. Add the entries in Build & Sign (Coverage) and build again."
        }
        return PipelineStep.Check("coverage gate") { reason }
    }

    /**
     * Mounts the built image and rebuilds its sidecars exactly as Extract does; every path's owner, mode and
     * SELinux label must equal what `work/configs` asked for (FR-009). The image is only used when they do.
     */
    fun verifySteps(ctx: StageContext, p: String): List<PipelineStep> {
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        val mnt = ctx.abs("out/verify/$p")
        val statKey = "verify.$p.stat"
        val selinuxKey = "verify.$p.selinux"
        val fsKey = "verify.$p.fs_config"
        val ctxKey = "verify.$p.file_context"
        val fs = KeptPartition.imageFilesystem(ctx, p)
        val steps = mutableListOf<PipelineStep>()
        if (fs == BuildFilesystems.F2FS) {
            // No F2FS FUSE driver: dump.f2fs copies the image out, fakeroot keeps what it sets (one session).
            steps += PipelineStep.Tool(
                command = F2fs.readback(image = ToolPath(img), destDir = ToolPath(mnt), keepTree = false)
                    .toStep(ws, pinnedTools = ctx.toolPaths),
                label = "read back built $p",
                resultKey = statKey,
            )
        } else {
            steps += PipelineStep.Tool(
                MkdirCommand(parents = true, directories = listOf(mnt)).toStep(ws),
                "mkdir verify $p",
            )
            steps += PipelineStep.Tool(
                if (fs == BuildFilesystems.EXT4) {
                    Fuse2fsCommand(image = img, mountpoint = mnt, mountOptions = listOf("ro,fakeroot")).toStep(ws)
                } else {
                    ErofsfuseCommand(positionalArgs = listOf(img, mnt)).toStep(ws)
                },
                "mount built $p",
            )
            steps += PipelineStep.Tool(
                command = FindCommand(
                    rootPath = mnt,
                    expression = listOf("-exec", "stat", "-c", "%u %g %a %n", "{}", "+"),
                ).toStep(ws),
                label = "stat built $p",
                resultKey = statKey,
            )
            steps += PipelineStep.Tool(
                command = Selinux.labelDump(dir = ToolPath(mnt)).toStep(ws),
                label = "selinux built $p",
                resultKey = selinuxKey,
            )
            steps += PipelineStep.Tool(
                Fusermount3Command(unmount = true, mountpoint = mnt).toStep(ws),
                "unmount built $p",
            )
        }
        val treeKey = "build.$p.tree"
        steps += listOf(
            PipelineStep.Tool(
                command = FindCommand(
                    rootPath = ctx.abs("work/$p"),
                    mindepth = "1",
                    printfFormat = "%P\\n",
                ).toStep(ws),
                label = "list tree of $p",
                resultKey = treeKey,
                allowFailure = true,
            ),
            PipelineStep.Tool(
                command = CatCommand(files = listOf(ctx.abs("work/configs/fs_config-$p"))).toStep(ws),
                label = "read fs_config $p",
                resultKey = fsKey,
                allowFailure = true,
            ),
            PipelineStep.Tool(
                command = CatCommand(files = listOf(ctx.abs("work/configs/file_context-$p"))).toStep(ws),
                label = "read file_context $p",
                resultKey = ctxKey,
                allowFailure = true,
            ),
        )
        steps += PipelineStep.Check("verify built $p") { values ->
            // A partition Assemble did not lay out (system_ext folded into system) has no sidecars to compare with.
            if (values[fsKey].isNullOrBlank()) return@Check null
            if (fs == BuildFilesystems.F2FS) {
                F2fsImage.capabilityRefusal(
                    p,
                    values[fsKey].orEmpty(),
                )?.let { return@Check it }
            }
            val (statDump, labels) = if (fs == BuildFilesystems.F2FS) {
                F2fsImage.splitReadback(values[statKey].orEmpty(), p, mnt, values[fsKey].orEmpty())
            } else {
                values[statKey].orEmpty() to values[selinuxKey].orEmpty()
            }
            // mke2fs makes lost+found; the tree has none, so it is not compared.
            val stat = statDump.lines().filterNot { it.endsWith(" $mnt/lost+found") }
            val built = SidecarNormalizer.fromDumps(p, mnt, stat.joinToString("\n"), labels)
            val diffs = ImageVerify.sidecarDifferences(
                expectedFsConfig = values[fsKey].orEmpty(),
                expectedFileContexts = values[ctxKey].orEmpty(),
                builtFsConfig = built.fsConfigContent,
                builtFileContexts = built.fileContextContent,
            )
            val lost = ImageVerify.missingFromImage(values[treeKey].orEmpty(), statDump, mnt)
                .map { "$it is in work/$p but not in the image" }
            (lost + diffs).takeIf { it.isNotEmpty() }?.let {
                "IMAGE_VERIFY_FAILED: out/images/$p.img does not match work/$p: " +
                    it.take(COVERAGE_SHOWN).joinToString("; ") +
                    if (it.size > COVERAGE_SHOWN) " and ${it.size - COVERAGE_SHOWN} more" else ""
            }
        }
        return steps
    }

    /** The extra packages asked for, workspace-relative: Build's outputs (a deleted one rebuilds) and artifacts. */
    fun extraPackageFiles(ctx: StageContext): List<String> {
        val base = zipName(ctx).removeSuffix(".zip")
        return ctx.snapshot.build.extraPackages.flatMap { name ->
            when (name) {
                PackageKind.FullPackage.name -> listOf("out/package/$base-images.zip")

                PackageKind.Odin.name -> listOf("out/package/AP_$base.tar.md5")

                PackageKind.OdinTar.name -> listOf("out/package/AP_$base.tar")

                PackageKind.OdinLz4.name -> odinMembers(ctx).map { "out/package/odin/$it.lz4" }

                PackageKind.Payload.name -> listOf(
                    "out/package/$base-payload.bin",
                    "out/package/$base-payload_properties.txt",
                )

                else -> emptyList()
            }
        }
    }

    private fun odinMembers(ctx: StageContext) =
        listOf("super.img") + ctx.target.packagePolicy.flashableBootPartitions.map { "$it.img" }

    /**
     * The packages built besides the flashable zip: a fastboot images zip ([PackageKind.FullPackage]) and a
     * Samsung Odin AP ([PackageKind.Odin]), both from a full `super.img` (FR-013). vbmeta is never included.
     */
    fun extraPackageSteps(ctx: StageContext): List<PipelineStep> {
        val extras = ctx.snapshot.build.extraPackages
            .mapNotNull { name -> PackageKind.entries.firstOrNull { it.name == name } }
        val overlaps = ctx.snapshot.build.standaloneImages.filter { it in ctx.target.dynamicPartitions }
        val overlapAccepted = BuildWarningKind.SuperOverlap.name in ctx.snapshot.build.acknowledgedWarnings
        return when {
            extras.isEmpty() -> emptyList()

            // The payload alone is copied out of the A/B OTA, which only an A/B package type builds.
            PackageKind.Payload in extras && !ctx.snapshot.build.packageType.abOta -> listOf(
                PipelineStep.Check("payload alone") {
                    "PAYLOAD_NEEDS_AB_OTA: payload.bin alone is copied out of the A/B OTA. Set the package type to " +
                        "A/B OTA or both, or untick it."
                },
            )

            overlaps.isNotEmpty() && !overlapAccepted -> listOf(
                PipelineStep.Check("super overlap") {
                    "SUPER_OVERLAP: ${overlaps.joinToString()} are inside super.img and also chosen as standalone " +
                        "images. Accept the warning in Build & Sign or remove them."
                },
            )

            else -> (if (extras.any { it != PackageKind.Payload }) fullSuperSteps(ctx) else emptyList()) +
                (if (PackageKind.FullPackage in extras) imagesZipSteps(ctx) else emptyList()) +
                odinSteps(ctx, extras) +
                (if (PackageKind.Payload in extras) payloadSteps(ctx) else emptyList()) +
                extraPackageFiles(ctx).map { rel ->
                    PipelineStep.Tool(
                        Package.checksum(
                            dir = ToolPath(ctx.abs(rel.substringBeforeLast('/'))),
                            fileName = rel.substringAfterLast('/'),
                        ).toStep(ctx.wsPath),
                        "sha256 ${rel.substringAfterLast('/')}",
                    )
                }
        }
    }

    /** The A/B OTA's payload as it was signed into the OTA zip, copied out under the package's name. */
    private fun payloadSteps(ctx: StageContext): List<PipelineStep> {
        val base = ctx.abs("out/package/${zipName(ctx).removeSuffix(".zip")}")
        return listOf("payload.bin", "payload_properties.txt").map { name ->
            PipelineStep.Tool(
                CpCommand(force = true, paths = listOf(ctx.abs("${AbOtaPackage.DIR}/$name"), "$base-$name"))
                    .toStep(ctx.wsPath),
                "copy $name",
            )
        }
    }

    private fun fullSuperSteps(ctx: StageContext): List<PipelineStep> {
        val ws = ctx.wsPath
        val target = ctx.target
        val extra = ctx.abs(EXTRA_DIR)
        val group = target.superGroupName
        val partitions = target.dynamicPartitions.map { p ->
            "$p:readonly:${ctx.longValue(footeredSize(p))}:$group"
        }
        return listOf(
            PipelineStep.Tool(
                RmCommand(recursiveForce = true, paths = listOf(extra)).toStep(ws),
                "clear extra packages",
            ),
            PipelineStep.Tool(
                MkdirCommand(parents = true, directories = listOf("$extra/odin")).toStep(ws),
                "mkdir extra packages",
            ),
            PipelineStep.Tool(
                LpmakeCommand(
                    metadataSize = "65536",
                    superName = "super",
                    metadataSlots = target.superMetadataSlots.toString(),
                    device = "super:${target.superPartitionBytes}",
                    group = "$group:${target.superGroupBytes}",
                    virtualAb = target.virtualAb,
                    partition = partitions,
                    sparse = true,
                    output = ToolPath("$extra/super.img"),
                    image = target.dynamicPartitions.map { p -> "$p=${ctx.abs("out/images/$p.img")}" },
                ).toStep(ws),
                "lpmake full super",
            ),
        )
    }

    private fun imagesZipSteps(ctx: StageContext): List<PipelineStep> {
        val ws = ctx.wsPath
        val stage = ctx.abs(STAGE_DIR)
        val extra = ctx.abs(EXTRA_DIR)
        val images = ctx.abs("out/package/${zipName(ctx).removeSuffix(".zip")}-images.zip")
        // A standalone image asked for as sparse goes in as one (img2simg); the others as built.
        val sparse = ctx.snapshot.build.standaloneImages.filter { it in ctx.snapshot.build.sparseImages }
        val standalone = ctx.snapshot.build.standaloneImages.map {
            if (it in sparse) "$extra/$it.img" else ctx.abs("out/images/$it.img")
        }
        val filesToPack = listOf("$extra/super.img") +
            ctx.target.packagePolicy.flashableBootPartitions.map { "$stage/$it.img" } + standalone
        return sparse.map { p ->
            PipelineStep.Tool(
                Img2simgCommand(positionalArgs = listOf(ctx.abs("out/images/$p.img"), "$extra/$p.img")).toStep(ws),
                "sparse $p",
            )
        } + listOf(
            PipelineStep.Tool(RmCommand(force = true, paths = listOf(images)).toStep(ws), "remove old images zip"),
            PipelineStep.Tool(
                Image.normalizeTimestampsKeepingRecipes(
                    epochSeconds = BuildFlashableZipStage.REPRODUCIBLE_EPOCH,
                    files = filesToPack.map(::ToolPath),
                ).toStep(ws),
                "normalize fastboot images timestamps",
            ),
            PipelineStep.Tool(
                ZipCommand(junkPaths = true, noExtra = true, zipfile = images, files = filesToPack).toStep(ws),
                "zip fastboot images",
            ),
        )
    }

    private fun odinSteps(ctx: StageContext, extras: List<PackageKind>): List<PipelineStep> {
        val ws = ctx.wsPath
        val extra = ctx.abs(EXTRA_DIR)
        val stage = ctx.abs(STAGE_DIR)
        val members = odinMembers(ctx)
        val tar = "AP_${zipName(ctx).removeSuffix(".zip")}.tar"
        val tarred = PackageKind.Odin in extras || PackageKind.OdinTar in extras
        if (!tarred && PackageKind.OdinLz4 !in extras) return emptyList()
        val lz4 = members.map { m ->
            val source = if (m == "super.img") "$extra/super.img" else "$stage/$m"
            PipelineStep.Tool(
                Lz4Command(
                    blockSize6 = true,
                    contentSize = true,
                    force = true,
                    paths = listOf(source, "$extra/odin/$m.lz4"),
                ).toStep(ws),
                "lz4 $m",
            )
        }
        val alone = if (PackageKind.OdinLz4 in extras) {
            val dir = ctx.abs("out/package/odin")
            listOf(
                PipelineStep.Tool(RmCommand(recursiveForce = true, paths = listOf(dir)).toStep(ws), "clear odin lz4"),
                PipelineStep.Tool(
                    CpCommand(recursive = true, paths = listOf("$extra/odin", dir)).toStep(ws),
                    "copy odin lz4",
                ),
            )
        } else {
            emptyList()
        }
        val tarSteps = if (tarred) {
            listOf(
                PipelineStep.Tool(
                    TarCommand(
                        sort = "name",
                        mtime = "@${BuildFlashableZipStage.REPRODUCIBLE_EPOCH}",
                        owner = "0",
                        group = "0",
                        numericOwner = true,
                        format = "ustar",
                        createFile = ctx.abs("out/package/$tar"),
                        directory = "$extra/odin",
                        members = members.map { "$it.lz4" },
                    ).toStep(ws),
                    "tar odin AP",
                ),
            )
        } else {
            emptyList()
        }
        // Odin checks the md5sum line appended to the tar ("<hash>  <name>"), so it is computed in that folder.
        val md5 = if (PackageKind.Odin in extras) {
            listOf(
                PipelineStep.Tool(
                    Odin.writeMd5(packageDir = ToolPath(ctx.abs("out/package")), tarFileName = tar).toStep(ws),
                    "md5 odin AP",
                ),
            )
        } else {
            emptyList()
        }
        val plain = if (PackageKind.OdinTar !in extras && tarred) {
            listOf(
                PipelineStep.Tool(
                    RmCommand(force = true, paths = listOf(ctx.abs("out/package/$tar"))).toStep(ws),
                    "drop plain tar",
                ),
            )
        } else {
            emptyList()
        }
        return lz4 + alone + tarSteps + md5 + plain
    }
}
