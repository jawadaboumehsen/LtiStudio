/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workbench

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.F2fs
import io.ltirom.tooling.operations.ImageBrowserOps
import io.ltirom.tooling.operations.Links
import io.ltirom.tooling.operations.WorkbenchOps
import org.ide.lti.core.domain.pipeline.stages.FirmwareExtractionStage
import org.ide.lti.core.domain.pipeline.text.EntryKind
import org.ide.lti.core.domain.pipeline.text.SidecarNormalizer
import org.ide.lti.core.domain.pipeline.toolkit.CoverageFix
import org.ide.lti.core.domain.pipeline.toolkit.CoverageRule
import org.ide.lti.core.domain.pipeline.toolkit.F2fsImage
import org.ide.lti.core.domain.pipeline.toolkit.FsType
import org.ide.lti.core.domain.pipeline.toolkit.ImageInfo
import org.ide.lti.core.domain.pipeline.toolkit.ImageTree
import org.ide.lti.core.domain.pipeline.toolkit.LinkCheck
import org.ide.lti.core.domain.pipeline.toolkit.Refusal
import org.ide.lti.core.domain.pipeline.toolkit.RefusalException
import org.ide.lti.core.domain.pipeline.toolkit.SuperLayout
import org.ide.lti.core.domain.pipeline.toolkit.SuperTool
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.img2simg.ExecuteCommand as Img2simgCommand
import io.ltirom.tooling.adapters.lpdump.ExecuteCommand as LpdumpCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.mv.ExecuteCommand as MvCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.simg2img.ExecuteCommand as Simg2imgCommand
import io.ltirom.tooling.adapters.split.ExecuteCommand as SplitCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.xxd.ExecuteCommand as XxdCommand

/** A browsed partition: its entries and where its files are, as Windows sees them (to open in Explorer). */
data class PartitionTree(val tree: ImageTree, val source: String, val hostFolder: String?)

/** An image opened read-only: the partitions of a super image, or a filesystem's files. */
sealed interface OpenedImage {
    data class Super(val layout: SuperLayout) : OpenedImage

    data class Files(val tree: PartitionTree) : OpenedImage
}

/**
 * What the build records for one item: its device path, its fs_config line and SELinux label (null when it has
 * none yet), and, when one is missing, what the build gives it ([preview]).
 */
data class EntryDetails(
    val devicePath: String,
    val fsConfigLine: String?,
    val label: String?,
    val preview: CoverageFix.Preview?,
    /** For a symbolic link: where it ends on the phone, said in words. */
    val resolves: String? = null,
)

/**
 * Partition images (FR-008..FR-012). A partition is browsed from the tree Extract unpacked from its image (or
 * the assembled `work/` tree, which carries the edits), with owner, mode and SELinux label from the sidecars
 * Extract read off the mounted image; nothing is guessed.
 */
class ImageWorkbench(
    private val runner: WorkbenchRunner,
    /** A Windows path as WSL sees it (`C:\\system.img` -> `/mnt/c/system.img`). */
    private val toLinuxPath: (String) -> String = { it },
) {
    /**
     * Copies the user's own image for [partition] to `firmware/replacements/<p>.img`, raw
     * (a sparse one is expanded), and returns its SHA-256 for the Extract settings. EROFS, ext4 or F2FS: Extract
     * reads them with erofsfuse, fuse2fs and dump.f2fs.
     */
    suspend fun importReplacement(workspaceId: String, partition: String, windowsPath: String): String =
        runner.job(workspaceId, "Import $partition image") {
            val source = toLinuxPath(windowsPath)
            val dest = FirmwareExtractionStage.replacementPath(partition)
            val partial = "$dest.partial"
            requireFolderInside(dest, "")
            run(MkdirCommand(parents = true, directories = listOf(abs(FirmwareExtractionStage.REPLACEMENTS))))
            // A leftover (or a link) under the side name is removed, never written through.
            run(RmCommand(force = true, paths = listOf(abs(partial))))
            val sparse = run(XxdCommand(plain = true, length = "4", file = source)).trim() == SPARSE_MAGIC_LE
            if (sparse) {
                run(Simg2imgCommand(positionalArgs = listOf(source, abs(partial))))
            } else {
                run(CpCommand(force = true, paths = listOf(source, abs(partial))))
            }
            val fs = fsOfImage(partial)
            if (fs !in listOf(FsType.Erofs, FsType.Ext4, FsType.F2fs)) {
                run(RmCommand(force = true, paths = listOf(abs(partial))))
                throw RefusalException(
                    Refusal(
                        "Only an EROFS, ext4 or F2FS image can replace a partition; this one is " +
                            "${fs.name.lowercase()}.",
                        windowsPath.substringAfterLast('\\'),
                        "Pick an EROFS, ext4 or F2FS image (a sparse one is fine).",
                    ),
                )
            }
            run(MvCommand(force = true, noTargetDirectory = true, paths = listOf(abs(partial), abs(dest))))
            run(Sha256sumCommand(files = listOf(abs(dest)))).trim().substringBefore(' ')
        }

    suspend fun tree(workspaceId: String, partition: String): PartitionTree = runner.read(workspaceId) {
        val (dir, configs) = when {
            exists("work/$partition") -> "work/$partition" to "work/configs"

            exists("${FirmwareExtractionStage.EXTRACTED}/$partition") ->
                "${FirmwareExtractionStage.EXTRACTED}/$partition" to FirmwareExtractionStage.EXTRACTED

            else -> throw RefusalException(
                Refusal("The $partition tree is not unpacked yet.", "$partition.img", "Run the build through Extract."),
            )
        }
        val listing = run(FindCommand(rootPath = abs(dir), mindepth = "1", printfFormat = "%y\\t%s\\t%l\\t%P\\n"))
        val entries = treeEntries(
            partition,
            listing,
            readText("$configs/fs_config-$partition").orEmpty(),
            readText("$configs/file_context-$partition").orEmpty(),
        )
        PartitionTree(ImageTree(entries), dir, hostPath(dir))
    }

    /**
     * Entries of every partition in [partitions] whose name contains [query], as `<partition>/<path>` with owner,
     * mode and label. Partitions not unpacked yet are skipped; at most [SEARCH_LIMIT] hits.
     */
    suspend fun search(workspaceId: String, partitions: List<String>, query: String): ImageTree {
        require(query.trim().length >= 2) { "Search for at least two characters." }
        val hits = partitions.flatMap { p ->
            val tree = try {
                tree(workspaceId, p)
            } catch (_: RefusalException) {
                return@flatMap emptyList()
            }
            tree.tree.entries
                .filter { it.path.trimEnd('/').substringAfterLast('/').contains(query.trim(), ignoreCase = true) }
                .map { it.copy(path = "$p/${it.path}") }
        }
        return ImageTree(hits.take(SEARCH_LIMIT))
    }

    /** Copies [path] of [partition]'s tree to `out/toolkit/<partition>/<path>`; returns it as Windows sees it. */
    suspend fun extract(workspaceId: String, partition: String, path: String): String =
        extractMany(workspaceId, partition, listOf(path))

    /**
     * Copies each of [paths] of [partition]'s tree to `out/toolkit/<partition>/<path>`; returns
     * the copy of a single path, else the `out/toolkit/<partition>` folder, as Windows sees it.
     */
    suspend fun extractMany(workspaceId: String, partition: String, paths: List<String>): String =
        runner.job(workspaceId, "Extract $partition") {
            val source = tree(workspaceId, partition).source
            val rels = paths.map { it.trimEnd('/') }.distinct()
            rels.forEach { rel ->
                val export = "out/toolkit/$partition/$rel"
                require(".." !in rel.split('/')) { "This path leaves the export folder: $rel" }
                requireFolderInside(export, "out/toolkit/$partition")
                run(WorkbenchOps.exportCopy(ToolPath(abs("$source/$rel")), ToolPath(abs(export))))
            }
            val dest = "out/toolkit/$partition" + (rels.singleOrNull()?.let { "/$it" } ?: "")
            hostPath(dest) ?: abs(dest)
        }

    /**
     * Unpacks `firmware/extracted/<partition>.img` into its tree and sidecars again, as Extract
     * does: the user's own image first when Extract uses one for [partition] ([replacementSha256], checked).
     */
    suspend fun reextract(workspaceId: String, partition: String, replacementSha256: String? = null): Unit =
        runner.job(workspaceId, "Re-extract $partition") {
            val extracted = FirmwareExtractionStage.EXTRACTED
            val image = "$extracted/$partition.img"
            requireFolderInside(image, "")
            replacementSha256?.let { expected ->
                val own = FirmwareExtractionStage.replacementPath(partition)
                val actual = run(Sha256sumCommand(files = listOf(abs(own)))).trim().substringBefore(' ')
                if (actual != expected) {
                    throw RefusalException(
                        Refusal("$own is not the image imported for $partition.", own, "Import it again in Extract."),
                    )
                }
                run(CpCommand(force = true, removeDestination = true, paths = listOf(abs(own), abs(image))))
            }
            // The user's own image was copied over the stock one; only a run of Extract brings the stock one back.
            val own = FirmwareExtractionStage.replacementPath(partition)
            if (replacementSha256 == null && exists(image) && exists(own) &&
                run(Sha256sumCommand(files = listOf(abs(image)))).substringBefore(' ') ==
                run(Sha256sumCommand(files = listOf(abs(own)))).substringBefore(' ')
            ) {
                throw RefusalException(
                    Refusal(
                        "$partition.img is still your own image, not the stock one.",
                        image,
                        "Run the build through Extract to unpack the stock image again.",
                    ),
                )
            }
            if (!exists(image)) {
                throw RefusalException(
                    Refusal("$partition.img is not extracted yet.", image, "Run the build through Extract first."),
                )
            }
            val tree = abs("$extracted/$partition")
            val (prefix, stat, labels) = when (val fs = fsOfImage(image)) {
                FsType.F2fs -> {
                    val out = run(F2fs.readback(ToolPath(abs(image)), ToolPath(tree), keepTree = true))
                    val (s, l) = F2fsImage.splitReadback(out, partition, tree, expectedFsConfig = "")
                    Triple(tree, s, l)
                }

                FsType.Erofs, FsType.Ext4 -> {
                    val out = run(
                        ImageBrowserOps.unpackMountedTree(
                            useFuse2fs = fs == FsType.Ext4,
                            image = ToolPath(abs(image)),
                            treeDir = ToolPath(tree),
                            fsName = fs.name.lowercase(),
                        ),
                    )
                    Triple("$tree.mnt", out.substringBefore("\n#--"), out.substringAfter("#--\n", ""))
                }

                else -> throw RefusalException(
                    Refusal(
                        "$partition.img is ${fs.name.lowercase()}, which Extract cannot read.",
                        image,
                        "Use an EROFS, ext4 or F2FS image.",
                    ),
                )
            }
            val sidecars = SidecarNormalizer.fromDumps(partition, prefix, stat, labels)
            writeText("$extracted/fs_config-$partition", sidecars.fsConfigContent)
            writeText("$extracted/file_context-$partition", sidecars.fileContextContent)
        }

    /** The superblock of [partition]'s stock image and of its last built one. */
    suspend fun imageInfo(workspaceId: String, partition: String): ImageInfo = runner.read(workspaceId) {
        ImageInfo(
            stock = superblockOf("${FirmwareExtractionStage.EXTRACTED}/$partition.img"),
            built = superblockOf("out/images/$partition.img"),
        )
    }

    /** Converts a sparse image to raw, or raw to sparse, into `out/toolkit/` (FR-010). */
    suspend fun convert(workspaceId: String, image: String, toSparse: Boolean): String =
        runner.job(workspaceId, "Convert ${image.substringAfterLast('/')}") {
            val name = image.substringAfterLast('/').removeSuffix(".img")
            val dest = "out/toolkit/$name.${if (toSparse) "sparse" else "raw"}.img"
            requireFolderInside(dest, "out/toolkit")
            run(MkdirCommand(parents = true, directories = listOf(abs("out/toolkit"))))
            // A side name until it is complete: a cancelled conversion never leaves an image that looks whole.
            run(RmCommand(force = true, paths = listOf(abs("$dest.partial"))))
            val convertCmd = if (toSparse) {
                Img2simgCommand(positionalArgs = listOf(abs(image), abs("$dest.partial")))
            } else {
                Simg2imgCommand(positionalArgs = listOf(abs(image), abs("$dest.partial")))
            }
            run(convertCmd)
            run(MvCommand(force = true, noTargetDirectory = true, paths = listOf(abs("$dest.partial"), abs(dest))))
            dest
        }

    /**
     * Cuts [image] into parts of at most [maxMegabytes] (`<name>.img.parts/<name>.img.part00`, …; join them with `cat`)
     * (FR-010). These are byte parts, not sparse chunks: the tool groups build no `simg2simg`.
     */
    suspend fun split(workspaceId: String, image: String, maxMegabytes: Int): List<String> =
        runner.job(workspaceId, "Split ${image.substringAfterLast('/')}") {
            require(maxMegabytes > 0) { "The part size must be positive." }
            val name = "${image.substringAfterLast('/')}.part"
            val partial = "out/toolkit/.$name.partial"
            val folder = "out/toolkit/${name}s"
            requireFolderInside(partial, "out/toolkit")
            requireFolderInside(folder, "out/toolkit")
            // Parts are made in a side folder that becomes the set in one rename: never a partial or mixed one.
            run(WorkbenchOps.cleanMkdir(ToolPath(abs(partial))))
            // Enough suffix digits for any part count (split stops at 100 with two).
            val bytes = run(StatCommand(format = "%s", files = listOf(abs(image)))).trim().toLong()
            val count = (bytes + maxMegabytes * MIB - 1) / (maxMegabytes * MIB)
            val digits = maxOf(2, count.toString().length)
            run(
                SplitCommand(
                    bytes = "${maxMegabytes}M",
                    numericSuffixes = true,
                    suffixLength = "$digits",
                    inputFile = abs(image),
                    prefix = abs("$partial/$name"),
                ),
            )
            val parts = run(
                FindCommand(rootPath = abs(partial), maxdepth = "1", name = "$name*", printfFormat = "%P\\n"),
            ).lines().filter { it.isNotBlank() }.sorted()
            run(WorkbenchOps.replaceDir(ToolPath(abs(partial)), ToolPath(abs(folder))))
            parts.map { "$folder/$it" }
        }

    /** The EROFS, ext4, F2FS and super images in the workspace (firmware, the user's own, the built ones). */
    suspend fun images(workspaceId: String): List<WorkspaceImage> = runner.read(
        workspaceId,
    ) { workspaceImages() }

    /**
     * Opens [image] read-only: a super image (also a sparse one, once expanded) gives the partitions inside it to
     * pick from; a filesystem image gives its files at once.
     */
    suspend fun open(workspaceId: String, image: String): OpenedImage =
        runner.job(workspaceId, "Read ${image.substringAfterLast('/')}") {
            val img = readableImage(image, member = null)
            if (isSuperImage(img)) {
                val dumped = runStdout(LpdumpCommand(positionalArgs = listOf(abs(img))))
                OpenedImage.Super(SuperTool.parseLpdumpOutput(dumped))
            } else {
                val entries = readImage(img, partitionOf(image, null), fsOfImage(img))
                OpenedImage.Files(PartitionTree(ImageTree(entries), "$image (read-only)", null))
            }
        }

    /**
     * [image]'s files with owner, mode, SELinux label and capabilities read straight off the image, without
     * unpacking it into the project; with [member], that partition of a super image. Only [BROWSE_CACHE] is written
     * (a sparse image expanded, a partition taken out of super, an F2FS image dumped).
     */
    suspend fun browse(workspaceId: String, image: String, member: String? = null): PartitionTree =
        runner.job(workspaceId, "Read ${member ?: image.substringAfterLast('/')}") {
            val img = readableImage(image, member)
            val entries = readImage(img, partitionOf(image, member), fsOfImage(img))
            val name = member?.let { "$it in ${image.substringAfterLast('/')}" } ?: image
            PartitionTree(ImageTree(entries), "$name (read-only)", null)
        }

    /** Copies [paths] out of [image] (or its [member]) to `out/toolkit/<partition>/`; returns that folder. */
    suspend fun extractFromImage(workspaceId: String, image: String, member: String?, paths: List<String>): String =
        runner.job(workspaceId, "Copy out of ${member ?: image.substringAfterLast('/')}") {
            val img = readableImage(image, member)
            val folder = partitionOf(image, member)
            copyOutOfImage(img, fsOfImage(img), folder, paths.map { it.trimEnd('/') }.distinct())
            hostPath("out/toolkit/$folder") ?: abs("out/toolkit/$folder")
        }

    /**
     * What the build records for [path] of [partition] in the tree at [source] (`work/<p>` or the extracted one):
     * its fs_config and SELinux lines, and for a missing one what the build adds and why ([coverageRules] first,
     * then the ROM's own rules, then Android's defaults or the folder).
     */
    suspend fun details(
        workspaceId: String,
        partition: String,
        path: String,
        kind: EntryKind,
        source: String,
        coverageRules: String = "",
    ): EntryDetails = runner.read(workspaceId) {
        val tree = source.substringBeforeLast('/')
        val configs = if (tree == "work") "work/configs" else tree
        val clean = path.trim('/')
        val fsKey = SidecarNormalizer.fsConfigPath(partition, clean)
        val ctxKey = SidecarNormalizer.escapeRegex(SidecarNormalizer.fileContextPath(partition, clean))
        val fsText = readText("$configs/fs_config-$partition").orEmpty()
        val ctxText = readText("$configs/file_context-$partition").orEmpty()
        val fsLine = fsText.lineSequence().firstOrNull { it.substringBefore(' ') == fsKey }
        val ctxLine = ctxText.lineSequence().firstOrNull { it.substringBefore(' ') == ctxKey }
        val preview = if (fsLine == null || ctxLine == null) {
            CoverageFix.preview(
                ctxText,
                partition,
                clean,
                kind,
                CoverageRule.parse(coverageRules).first,
                platformMetadata(tree),
            )
        } else {
            null
        }
        val resolves = if (kind == EntryKind.Link) resolution(this, tree, partition, clean) else null
        EntryDetails(
            SidecarNormalizer.fileContextPath(partition, clean),
            fsLine,
            ctxLine?.substringAfter(' ')?.trim(),
            preview,
            resolves,
        )
    }

    /** Where the link [path] of [partition] ends, as the phone resolves it across the partitions of [tree]. */
    private suspend fun resolution(job: WorkbenchRunner.Job, tree: String, partition: String, path: String): String =
        with(job) {
            val parts = run(
                FindCommand(
                    rootPath = abs(tree),
                    mindepth = "1",
                    maxdepth = "1",
                    entryType = "d",
                    printfFormat = "%f\\n",
                ),
            ).lines().filter { it.isNotBlank() && it != "configs" && it != "kernel" }
            val scan = run(Links.list(ToolPath(abs(tree)), parts))
            val listing = LinkCheck.Listing(scan.links, scan.runtimeRoots, scan.partitions)
            val device = if (partition == "system") "/$path" else "/$partition/$path"
            when (val end = LinkCheck.resolve(listing)[device]) {
                null -> "unknown (not a link of this tree)"

                LinkCheck.Ending.Loop -> "no: it loops back on itself"

                LinkCheck.Ending.Runtime -> "provided at boot, not on disk"

                is LinkCheck.Ending.InTree -> {
                    val missing = run(Links.exists(ToolPath(abs(tree)), listOf(end.treePath))).isNotEmpty()
                    // On the phone: system's tree is the root, every other partition is mounted on /<name>.
                    val onDevice = "/" + end.treePath.removePrefix("system/")
                    if (missing) "no: $onDevice is not in the tree" else "yes: $onDevice"
                }
            }
        }

    /** The groups, partitions and free space of the workspace's super image (FR-011), from `lpdump`. */
    suspend fun superLayout(workspaceId: String, stockOnly: Boolean = false): SuperLayout = runner.read(workspaceId) {
        val candidates = if (stockOnly) STOCK_SUPER_CANDIDATES else SUPER_CANDIDATES
        val image = candidates.firstOrNull { exists(it) }
            ?: throw RefusalException(
                Refusal("No super image in the workspace.", "super.img", "Run the build through Extract or Build."),
            )
        // lpdump reads raw images only: a sparse one (Build's sparse output) is expanded for the read and dropped.
        val sparse = run(XxdCommand(plain = true, length = "4", file = abs(image))).trim() == SPARSE_MAGIC_LE
        SuperTool.parseLpdumpOutput(
            if (sparse) {
                run(ImageBrowserOps.lpdumpSparse(ToolPath(abs(image))))
            } else {
                runStdout(LpdumpCommand(positionalArgs = listOf(abs(image))))
            },
        )
    }

    private companion object {
        const val MIB = 1024L * 1024L
        const val SEARCH_LIMIT = 2000
        const val SPARSE_MAGIC_LE = "3aff26ed"
        val STOCK_SUPER_CANDIDATES = listOf("firmware/raw/super.raw.img", "firmware/raw/super.img")
        val SUPER_CANDIDATES = STOCK_SUPER_CANDIDATES + "out/extra/super.img"
    }
}
