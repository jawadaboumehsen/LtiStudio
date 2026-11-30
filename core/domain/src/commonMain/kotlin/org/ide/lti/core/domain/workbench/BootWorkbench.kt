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

import io.ltirom.tooling.adapters.unpack_bootimg.ExecuteFormatType
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.BootOps
import io.ltirom.tooling.operations.Kernel
import io.ltirom.tooling.operations.Mounts
import io.ltirom.tooling.operations.RamdiskCompressionKind
import io.ltirom.tooling.operations.WorkbenchOps
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.ide.lti.core.domain.pipeline.digestToken
import org.ide.lti.core.domain.pipeline.text.FstabEditor
import org.ide.lti.core.domain.pipeline.toolkit.AvbFooterInfo
import org.ide.lti.core.domain.pipeline.toolkit.BootFlagDiff
import org.ide.lti.core.domain.pipeline.toolkit.BootHeaderFacts
import org.ide.lti.core.domain.pipeline.toolkit.BootParts
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.DeviceTreeDiff
import org.ide.lti.core.domain.pipeline.toolkit.FormatDetector
import org.ide.lti.core.domain.pipeline.toolkit.KernelFacts
import org.ide.lti.core.domain.pipeline.toolkit.KernelOverrides
import org.ide.lti.core.domain.pipeline.toolkit.MountTable
import org.ide.lti.core.domain.pipeline.toolkit.RamdiskCheck
import org.ide.lti.core.domain.pipeline.toolkit.RamdiskCheckResult
import org.ide.lti.core.domain.pipeline.toolkit.RamdiskEntry
import org.ide.lti.core.domain.pipeline.toolkit.Refusal
import org.ide.lti.core.domain.pipeline.toolkit.RefusalException
import org.ide.lti.core.domain.pipeline.toolkit.RootPatcherType
import org.ide.lti.core.domain.pipeline.toolkit.RootStatus
import org.ide.lti.core.domain.pipeline.toolkit.SigningPlan
import org.ide.lti.core.domain.pipeline.toolkit.VerityRemovalResult
import io.ltirom.tooling.adapters.avbtool.AddHashFooterCommand as AvbAddHashFooterCommand
import io.ltirom.tooling.adapters.avbtool.InfoImageCommand as AvbInfoImageCommand
import io.ltirom.tooling.adapters.dtc.ExecuteCommand as DtcCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.kptools.ExecuteCommand as KptoolsCommand
import io.ltirom.tooling.adapters.mkbootimg.ExecuteCommand as MkbootimgCommand
import io.ltirom.tooling.adapters.mv.ExecuteCommand as MvCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand
import io.ltirom.tooling.adapters.unpack_bootimg.ExecuteCommand as UnpackBootimgCommand
import io.ltirom.tooling.adapters.xxd.ExecuteCommand as XxdCommand

/** A repacked image saved as the partition's override, with the SHA-256 the Assemble settings record. */
data class SavedOverride(val partition: String, val sha256: String, val check: RamdiskCheckResult)

/** What [BootWorkbench.editFstabs] does to the first-stage mount table. */
enum class FstabEdit(val title: String) {
    /**
     * Lets every dynamic partition mount as each buildable filesystem: a line is added for whichever is missing,
     * after the existing ones, so the stock one is still tried first.
     */
    MOUNT_LINES("Add mount lines") {
        override fun apply(fstab: String): String {
            val points = FstabEditor.logicalMountPoints(fstab)
            return BuildFilesystems.SUPPORTED.fold(fstab) { t, fs ->
                FstabEditor.withFilesystems(t, points.associateWith { fs })
            }
        }
    },

    /** Removes the AVB and verity flags: no partition is mounted with dm-verity. */
    NO_INTEGRITY("Remove integrity flags") {
        override fun apply(fstab: String): String = FstabEditor.withoutIntegrity(fstab)
    },
    ;

    abstract fun apply(fstab: String): String
}

/**
 * Boot, vendor_boot and init_boot work in WSL with the AOSP tools: `unpack_bootimg` / `mkbootimg` (the
 * `--format mkbootimg` arguments make the round trip exact), `cpio` / `mkbootfs` for the ramdisk folder,
 * `dtc`, `avbtool`; APatch with KernelPatch's `kptools`.
 */
class BootWorkbench(
    internal val runner: WorkbenchRunner,
    /** A Windows path as WSL sees it (`C:\boot.img` -> `/mnt/c/boot.img`). */
    private val toLinuxPath: (String) -> String,
) {

    /** Unpacks [partition]'s current image (override, assembled, or extracted) into `workbench/boot/<p>/`. */
    suspend fun unpack(workspaceId: String, partition: String): BootParts =
        runner.job(workspaceId, "Unpack $partition") {
            val source = sourceOf(this, partition)
            val dir = dir(partition)
            run(WorkbenchOps.cleanMkdirSubdir(ToolPath(abs(dir)), "unpacked"))
            val info = runStdout(
                UnpackBootimgCommand(
                    bootImg = abs(source),
                    format = ExecuteFormatType.INFO,
                    out = abs("$dir/unpacked"),
                ),
            )
            val args = runStdout(
                UnpackBootimgCommand(
                    bootImg = abs(source),
                    format = ExecuteFormatType.MKBOOTIMG,
                    nullValue = true,
                    out = abs("$dir/unpacked"),
                ),
            )
            writeText("$dir/$ARGS", args)

            val ramdisk = RAMDISK_NAMES.firstOrNull {
                tryRun(TestCommand(nonEmpty = abs("$dir/unpacked/$it"))).exitCode == 0
            }
            val compression = ramdisk?.let { name ->
                val magic = run(XxdCommand(plain = true, length = "6", file = abs("$dir/unpacked/$name"))).trim()
                RamdiskCompression.of(FormatDetector.fromHex(magic)).also { c ->
                    run(
                        BootOps.decompressRamdisk(
                            c.opKind,
                            ToolPath(abs("$dir/unpacked/$name")),
                            ToolPath(abs("$dir/ramdisk.cpio")),
                        ),
                    )
                    // Inside fakeroot, whose state keeps what a user cannot create (the /dev nodes of an init_boot
                    // ramdisk, root ownership) for repack to put back.
                    run(
                        BootOps.unpackRamdiskCpio(
                            ToolPath(abs("$dir/$RAMDISK_DIR")),
                            ToolPath(abs("$dir/ramdisk.cpio")),
                            ToolPath(abs("$dir/$FAKEROOT_STATE")),
                        ),
                    )
                }
            }
            val hasDtb = tryRun(TestCommand(nonEmpty = abs("$dir/unpacked/dtb"))).exitCode == 0
            if (hasDtb) run(BootOps.unpackDtb(ToolPath(abs(dir))))
            val footer = footerOf(this, source)
            // The size a new footer is made for is the stock partition's: the assembled copy in work/kernel has no
            // footer under the "erase" policy, and its file size is the bare image, not the partition.
            val partitionSize = (footerOf(this, "firmware/extracted/$partition.img") ?: footer)?.imageSize
            val state = BootState(source, ramdisk, compression, partitionSize, fingerprintOf(this, dir))
            writeText("$dir/$STATE", json.encodeToString(BootState.serializer(), state))
            writeText("$dir/$MANIFEST", run(BootOps.manifest(ToolPath(abs(dir)))))
            BootParts(
                imageName = partition,
                kernelPath = "$dir/unpacked/kernel".takeIf { exists(it) },
                ramdiskFolderPath = ramdisk?.let { "$dir/$RAMDISK_DIR" },
                dtbPath = "$dir/$DTS".takeIf { hasDtb },
                header = parseHeader(info),
                footer = footer,
            )
        }

    /**
     * The kernel of the boot image the next build uses: its version and what it can read (EROFS compression,
     * ramdisk formats), from its embedded config. Null when the image carries no kernel (init_boot, vendor_boot).
     */
    suspend fun kernelFacts(workspaceId: String): KernelFacts? = runner.read(workspaceId) {
        KernelFacts.parse(runStdout(Kernel.facts(ToolPath(abs(sourceOf(this, KERNEL_IMAGE))))))
    }

    /** The ramdisk folder as Windows sees it (to open in Explorer); refuses when the image has none (FR-021). */
    suspend fun ramdiskFolder(workspaceId: String, partition: String): String = runner.read(workspaceId) {
        val folder = "${dir(partition)}/$RAMDISK_DIR"
        if (!exists(folder)) {
            throw RefusalException(
                Refusal("This image has no ramdisk.", "$partition.img", "It may live in vendor_boot or init_boot."),
            )
        }
        hostPath(folder) ?: abs(folder)
    }

    /** Removes the dm-verity keys from the unpacked ramdisk, nothing else (FR-025). */
    suspend fun removeVerityKeys(workspaceId: String, partition: String): VerityRemovalResult =
        runner.job(workspaceId, "Remove verity keys") {
            val folder = abs("${dir(partition)}/$RAMDISK_DIR")
            val found = run(
                FindCommand(
                    rootPath = folder,
                    entryType = "f",
                    expression = listOf("(", "-name", "verity_key", "-o", "-name", "*.avbpubkey", ")"),
                ),
            ).lines().filter { it.isNotBlank() }
            found.forEach { run(RmCommand(force = true, paths = listOf(it))) }
            VerityRemovalResult(removedKeys = found.map { it.removePrefix("$folder/") }, restorePointId = null)
        }

    /** The device tree source of the unpacked image, for editing (FR-022). */
    suspend fun deviceTree(workspaceId: String, partition: String): String? =
        runner.read(workspaceId) { readText("${dir(partition)}/$DTS") }

    /** Shows what saving [newDts] would change, without saving. */
    suspend fun previewDeviceTree(workspaceId: String, partition: String, newDts: String): DeviceTreeDiff {
        val old = deviceTree(workspaceId, partition).orEmpty()
        return DeviceTreeDiff(old, newDts, lineChanges(old, newDts))
    }

    suspend fun saveDeviceTree(workspaceId: String, partition: String, newDts: String) {
        runner.job(workspaceId, "Edit device tree") {
            val candidate = "${dir(partition)}/$DTS.new"
            writeText(candidate, newDts)
            val checked = tryRun(
                DtcCommand(
                    quiet = true,
                    inFormat = "dts",
                    outFormat = "dts",
                    outFile = "/dev/null",
                    inputFile = abs(candidate),
                ),
            )
            if (checked.exitCode != 0) {
                tryRun(RmCommand(force = true, paths = listOf(abs(candidate))))
                throw RefusalException(
                    Refusal(
                        "The device tree does not compile; the saved one is unchanged.",
                        "$partition: $DTS",
                        "Fix the error and save again.",
                        details = checked.stderr.trim(),
                    ),
                )
            }
            run(
                MvCommand(
                    force = true,
                    noTargetDirectory = true,
                    paths = listOf(abs(candidate), abs("${dir(partition)}/$DTS")),
                ),
            )
        }
    }

    /**
     * Rebuilds the image from the unpacked parts and saves it as the partition's override. The new ramdisk is
     * read back and compared with the folder first; a mismatch blocks the result (FR-021). When [plan] is given
     * the AVB footer is re-signed with it; an image that had a footer gets an unsigned one otherwise (FR-024).
     */
    suspend fun repack(workspaceId: String, partition: String, plan: SigningPlan? = null): SavedOverride =
        runner.job(workspaceId, "Repack $partition") {
            val dir = dir(partition)
            val state = readText("$dir/$STATE")?.let { json.decodeFromString(BootState.serializer(), it) }
                ?: throw RefusalException(Refusal("The image is not unpacked.", "$partition.img", "Unpack it first."))
            var check = RamdiskCheckResult(ok = true)
            if (state.ramdisk != null && state.compression != null) {
                val folder = abs("$dir/$RAMDISK_DIR")
                // The unpack's fakeroot state brings back the device nodes; without it they would be empty files.
                run(
                    BootOps.repackRamdiskCpio(
                        ToolPath(folder),
                        ToolPath(abs("$dir/ramdisk.new.cpio")),
                        ToolPath(abs("$dir/$FAKEROOT_STATE")),
                    ),
                )
                val archived = run(BootOps.listCpio(ToolPath(abs("$dir/ramdisk.new.cpio"))))
                val listed = run(FindCommand(rootPath = folder, mindepth = "1", printfFormat = "%y %s %P\\n"))
                RamdiskCheck.missingInit(
                    partition,
                    folderEntries(listed).map { it.path },
                )?.let { throw RefusalException(it) }
                val initHead = run(BootOps.inspectInit(ToolPath(folder)))
                RamdiskCheck.badInit(partition, initHead.trim())?.let { throw RefusalException(it) }
                check = RamdiskCheck.compare(cpioEntries(archived), folderEntries(listed))
                if (!check.ok) return@job SavedOverride(partition, "", check)
                run(
                    BootOps.compressRamdisk(
                        state.compression.opKind,
                        ToolPath(abs("$dir/ramdisk.new.cpio")),
                        ToolPath(abs("$dir/unpacked/${state.ramdisk}")),
                    ),
                )
            }
            if (exists("$dir/$DTS") && "rewritten" in run(BootOps.repackDtb(ToolPath(abs(dir))))) {
                report(
                    LogLevel.WRN,
                    "$partition: the edited device tree does not compile back to its original bytes, so dtc rewrote " +
                        "the whole first tree in its own layout",
                )
            }
            // Empty values stay (`--ramdisk_name ''` of a v4 vendor ramdisk); only the trailing newline goes.
            val args = mkbootimgArgs(readText("$dir/$ARGS").orEmpty())
            // A vendor_boot is written with --vendor_boot: with --output, mkbootimg refuses its ramdisk fragments.
            val vendor = run(XxdCommand(plain = true, length = "8", file = abs(state.source))).trim() ==
                VENDOR_BOOT_MAGIC_HEX
            run(
                MkbootimgCommand(
                    positionalArgs = args + listOf(
                        if (vendor) "--vendor_boot" else "--output",
                        abs("$dir/new.img"),
                    ),
                ),
            )
            val partitionSize = plan?.partitionSize ?: state.footerImageSize
            if (partitionSize != null) {
                run(
                    AvbAddHashFooterCommand(
                        image = abs("$dir/new.img"),
                        partitionSize = partitionSize.toString(),
                        partitionName = partition,
                        key = plan?.let { abs(it.keyPath) },
                        algorithm = plan?.algorithmName ?: "NONE",
                    ),
                )
            }
            run(
                UnpackBootimgCommand(
                    bootImg = abs("$dir/new.img"),
                    format = ExecuteFormatType.INFO,
                    out = abs("$dir/verify"),
                ),
            )
            val saved = saveOverride(this, partition, "$dir/new.img").copy(check = check)
            // What is in the folder now is built: only later edits count as not built.
            writeText(
                "$dir/$STATE",
                json.encodeToString(BootState.serializer(), state.copy(fingerprint = fingerprintOf(this, dir))),
            )
            writeText("$dir/$MANIFEST", run(BootOps.manifest(ToolPath(abs(dir)))))
            saved
        }

    /**
     * Copies a boot image patched elsewhere (the Magisk app) from [windowsPath] into the partition's override,
     * refusing one the device would not boot: an AVB footer avbtool cannot read (the bootloader reads it first), or
     * a ramdisk compressed in a format the boot kernel does not unpack.
     */
    suspend fun importPatched(workspaceId: String, partition: String, windowsPath: String): SavedOverride =
        runner.job(workspaceId, "Import $partition") {
            val linuxSource = toLinuxPath(windowsPath)
            val head = run(XxdCommand(plain = true, length = "8", file = linuxSource)).trim()
            val wanted = if (partition.startsWith("vendor_boot")) VENDOR_BOOT_MAGIC_HEX else BOOT_MAGIC_HEX
            if (head != wanted) {
                throw RefusalException(
                    Refusal(
                        "The file is not a $partition image.",
                        linuxSource.substringAfterLast('/'),
                        "Pick the patched .img file.",
                    ),
                )
            }
            checkImported(this, partition, linuxSource)
            saveOverride(this, partition, linuxSource)
        }

    // A lambda, not a function: the class is at detekt's function limit.
    private val checkImported: suspend (WorkbenchRunner.Job, String, String) -> Unit = { job, partition, image ->
        with(job) {
            if (footerOf(this, image) == null &&
                run(BootOps.readAvbFooterMagic(ToolPath(image))).trim() == AVB_FOOTER_MAGIC
            ) {
                throw RefusalException(
                    Refusal(
                        "Its AVB footer cannot be read (it points outside the image or at no vbmeta block).",
                        "$partition.img",
                        "Patch the stock image again and import the new file.",
                    ),
                )
            }
            val t = "${dir(partition)}/import-check"
            run(WorkbenchOps.cleanMkdir(ToolPath(abs(t))))
            // The magic bytes alone do not make a boot image: one unpack_bootimg cannot read is never saved.
            val unpacked = tryRun(UnpackBootimgCommand(bootImg = image, format = null, out = abs(t)))
            if (unpacked.exitCode != 0) {
                tryRun(RmCommand(recursiveForce = true, paths = listOf(abs(t))))
                throw RefusalException(
                    Refusal(
                        "unpack_bootimg cannot read it: ${unpacked.stderr.trim().lines().lastOrNull().orEmpty()}",
                        "$partition.img",
                        "Patch the stock image again and import the new file.",
                    ),
                )
            }
            val ramdisk = RAMDISK_NAMES.firstOrNull { tryRun(TestCommand(nonEmpty = abs("$t/$it"))).exitCode == 0 }
            val format = ramdisk?.let {
                val magic = run(XxdCommand(plain = true, length = "6", file = abs("$t/$it"))).trim()
                RamdiskCompression.of(FormatDetector.fromHex(magic)).kernelName
            }
            tryRun(RmCommand(recursiveForce = true, paths = listOf(abs(t))))
            // The kernel that unpacks it: the imported boot's own, else the workspace's boot image.
            val kernelImage = if (partition == KERNEL_IMAGE) image else abs(sourceOf(this, KERNEL_IMAGE))
            val kernel = KernelFacts.parse(runStdout(Kernel.facts(ToolPath(kernelImage))))
            RamdiskCheck.unreadableRamdisk(partition, format, kernel?.ramdiskFormats)
                ?.let { throw RefusalException(it) }
        }
    }

    /** Whether the unpacked image already carries Magisk (ramdisk) or APatch (kernel) (FR-026). */
    suspend fun rootStatus(workspaceId: String, partition: String): RootStatus = runner.read(workspaceId) {
        val dir = dir(partition)
        when {
            exists("$dir/$RAMDISK_DIR/.backup/.magisk") || exists("$dir/$RAMDISK_DIR/overlay.d/sbin") ->
                RootStatus.AlreadyPatched(RootPatcherType.MAGISK, "Magisk files in the ramdisk")

            exists("$dir/unpacked/kernel") && kpatchInfo(this, "$dir/unpacked/kernel")?.contains("[kpimg]") == true ->
                RootStatus.AlreadyPatched(RootPatcherType.APATCH, "KernelPatch in the kernel")

            else -> RootStatus.NotPatched
        }
    }

    /**
     * Patches the unpacked kernel with KernelPatch (APatch) and [superKey]. The key reaches `kptools` through
     * a file descriptor, never the command line, and the file is removed afterwards. Repack to save. Returns the
     * patched kernel's size.
     */
    suspend fun patchApatch(workspaceId: String, partition: String, superKey: String): Long? {
        require(superKey.length >= MIN_SUPERKEY) { "The superkey needs at least $MIN_SUPERKEY characters." }
        return runner.job(workspaceId, "APatch $partition") {
            val kernel = "${dir(partition)}/unpacked/kernel"
            if (!exists(kernel)) {
                throw RefusalException(
                    Refusal("This image has no kernel.", "$partition.img", "Patch boot.img instead."),
                )
            }
            if (kpatchInfo(this, kernel)?.contains("[kpimg]") == true) {
                throw RefusalException(
                    Refusal("The kernel is already patched with APatch.", "$partition.img", "Nothing to do."),
                )
            }
            // kpimg is the kernel-side half of the same KernelPatch release; fetched once, checked by SHA-256.
            run(BootOps.downloadKpimgIfNeeded(ToolPath(abs(KPIMG)), KPIMG_SHA256, KPIMG_URL))
            val keyFile = "${dir(partition)}/.skey"
            run(WorkbenchOps.createPrivateEmptyFile(ToolPath(abs(keyFile))))
            writeText(keyFile, superKey)
            try {
                run(BootOps.patchKernelWithKptools(ToolPath(abs(kernel)), ToolPath(abs(keyFile)), ToolPath(abs(KPIMG))))
            } finally {
                withContext(NonCancellable) { tryRun(RmCommand(force = true, paths = listOf(abs(keyFile)))) }
            }
            run(StatCommand(format = "%s", endOfOptions = true, files = listOf(abs(kernel)))).trim().toLongOrNull()
        }
    }

    /** The AVB flags of the workspace's `vbmeta` image (FR-023). */
    suspend fun vbmetaFlags(workspaceId: String, image: String = VBMETA): Int = runner.read(workspaceId) {
        readVbmetaFlags(this, image)
    }

    /**
     * Writes a copy of [image] with [newFlags] to `out/toolkit/` (vbmeta is flashed by hand, never packaged) and
     * returns the change and the copy's path.
     */
    suspend fun writeVbmetaFlags(
        workspaceId: String,
        newFlags: Int,
        image: String = VBMETA,
    ): Pair<BootFlagDiff, String> = runner.job(workspaceId, "Edit vbmeta flags") {
        val old = readVbmetaFlags(this, image)
        val out = "out/toolkit/${image.substringAfterLast('/')}"
        requireFolderInside(out, "out/toolkit")
        // Made and patched under a side name, then renamed over `out`: a link there is replaced, never written through.
        val partial = "$out.partial"
        run(WorkbenchOps.preparePartialCopy(ToolPath(abs(image)), ToolPath(abs(partial))))
        val bytes = (0..<INT_BYTES).joinToString("") { i ->
            "\\" + ((newFlags ushr (BITS_PER_BYTE * (INT_BYTES - 1 - i))) and BYTE_MASK).toString(
                OCTAL,
            ).padStart(3, '0')
        }
        run(BootOps.patchVbmetaFlagsBytes(ToolPath(abs(partial)), bytes, VBMETA_FLAGS_OFFSET))
        run(MvCommand(force = true, noTargetDirectory = true, paths = listOf(abs(partial), abs(out))))
        BootFlagDiff.compute(old, newFlags) to out
    }

    /** The signing plan for [partition]: the workspace AVB key and the image's partition size (FR-024). */
    suspend fun signingPlan(
        workspaceId: String,
        partition: String,
        keyRef: String,
        algorithm: String = DEFAULT_ALGORITHM,
    ): SigningPlan = runner.read(workspaceId) {
        if (!exists(keyRef)) {
            throw RefusalException(Refusal("The AVB key is missing.", keyRef, "Set the AVB key in Build & Sign."))
        }
        val source = sourceOf(this, partition)
        // The stock partition's size, as in unpack: work/kernel's copy may have had its footer erased.
        // Only a footer says the partition's size; a bare image is usually smaller than its partition.
        val size = (footerOf(this, "firmware/extracted/$partition.img") ?: footerOf(this, source))?.imageSize
            ?: throw RefusalException(
                Refusal(
                    "The partition size is unknown: neither the stock nor this $partition.img has an AVB footer.",
                    "$partition.img",
                    "Read it on the phone (fastboot getvar partition-size:$partition) and sign it by hand.",
                ),
            )
        SigningPlan(partitionName = partition, algorithmName = algorithm, keyPath = keyRef, partitionSize = size)
    }

    private suspend fun saveOverride(job: WorkbenchRunner.Job, partition: String, image: String): SavedOverride = with(
        job,
    ) {
        val target = KernelOverrides.path(partition)
        requireFolderInside(target, "")
        if (exists(target)) backup(TOOL, target)
        // Complete before it replaces the override: stopped midway, the old one is still whole.
        run(WorkbenchOps.stageCopy(ToolPath(abs(image)), ToolPath(abs(target))))
        SavedOverride(
            partition,
            run(Sha256sumCommand(files = listOf(abs(target)))).digestToken(),
            RamdiskCheckResult(ok = true),
        )
    }

    private suspend fun sourceOf(job: WorkbenchRunner.Job, partition: String): String =
        // Stock before work/: Assemble's copy is the last build's image, which may be an override dropped since.
        listOf(KernelOverrides.path(partition), "firmware/extracted/$partition.img", "work/kernel/$partition.img")
            .firstOrNull { job.exists(it) }
            ?: throw RefusalException(
                Refusal(
                    "No $partition.img in the workspace.",
                    "$partition.img",
                    "Run the build through Extract first.",
                ),
            )

    private suspend fun footerOf(job: WorkbenchRunner.Job, image: String): AvbFooterInfo? {
        val info = job.tryRun(AvbInfoImageCommand(image = job.abs(image)))
        if (info.exitCode != 0 || "Footer version" !in info.stdout) return null
        fun field(name: String) = Regex(
            """^\s*$name:\s*(.+)$""",
            RegexOption.MULTILINE,
        ).find(info.stdout)?.groupValues?.get(1)?.trim()
        return AvbFooterInfo(
            algorithmName = field("Algorithm").orEmpty(),
            keyId = field("Public key \\(sha1\\)").orEmpty(),
            partitionName = field("Partition Name").orEmpty(),
            imageSize = field("Image size")?.substringBefore(' ')?.toLongOrNull() ?: 0L,
            originalFooterSize = field("Original image size")?.substringBefore(' ')?.toLongOrNull() ?: 0L,
        )
    }

    private suspend fun readVbmetaFlags(job: WorkbenchRunner.Job, image: String): Int {
        if (!job.exists(image)) {
            throw RefusalException(
                Refusal("No vbmeta image in the workspace.", image, "Run the build through Extract first."),
            )
        }
        val magic = job.run(XxdCommand(plain = true, length = "4", file = job.abs(image))).trim()
        if (magic != AVB_MAGIC_HEX) {
            throw RefusalException(Refusal("The file is not a vbmeta image.", image, "Pick the stock vbmeta.img."))
        }
        return job.run(
            XxdCommand(
                plain = true,
                seek = "$VBMETA_FLAGS_OFFSET",
                length = "$INT_BYTES",
                file = job.abs(image),
            ),
        ).trim().toLong(HEX).toInt()
    }

    internal fun dir(partition: String): String = "workbench/boot/$partition"

    companion object {
        const val TOOL: String = "boot"
        private const val KERNEL_IMAGE = "boot"

        const val VBMETA: String = "firmware/extracted/vbmeta.img"
        const val DEFAULT_ALGORITHM: String = "SHA256_RSA4096"
        private const val ARGS = "mkbootimg.args"
        private const val STATE = "state.json"
        private const val FAKEROOT_STATE = "fakeroot.state"

        private suspend fun fingerprintOf(job: WorkbenchRunner.Job, dir: String): String =
            job.run(BootOps.fingerprint(ToolPath(job.abs(dir)))).trim()

        /** The per-file list ([BootOps.manifest]) of an unpacked image as it was unpacked or last repacked. */
        private const val MANIFEST = "manifest.tsv"

        /**
         * For each image [unbuiltEdits] names, the files that differ from when it was unpacked or last repacked; null
         * for an image unpacked before the app kept that list.
         */
        suspend fun unbuiltFiles(runner: WorkbenchRunner, workspaceId: String): Map<String, ManifestDiff?> =
            unbuiltEdits(runner, workspaceId).associateWith { image ->
                runner.read(workspaceId) {
                    val dir = "workbench/boot/$image"
                    readText("$dir/$MANIFEST")?.let { ManifestDiff.of(it, run(BootOps.manifest(ToolPath(abs(dir))))) }
                }
            }

        /**
         * `unpack_bootimg --format mkbootimg -0` output as arguments: NUL-separated, then one newline. Only that last
         * piece goes; an empty value before it (`--cmdline ''` of an init_boot) is an argument and stays.
         */
        fun mkbootimgArgs(text: String): List<String> =
            text.split('\u0000').let { if (it.lastOrNull()?.isBlank() == true) it.dropLast(1) else it }

        /**
         * The device tree's fstab of the images in `work/kernel/` (boot and vendor_boot dtb, dtbo overlays)
         * and whether the phone uses it. Without mkdtboimg (optional in its tool group)
         * the dtbo overlays are not read.
         */
        suspend fun deviceTreeMounts(runner: WorkbenchRunner, workspaceId: String): MountTable.DeviceTree =
            runner.read(workspaceId) {
                MountTable.deviceTree(runStdout(Mounts.table(ToolPath(root))))
            }

        /**
         * The unpacked boot images whose ramdisk folder or device tree changed since they were unpacked or last
         * repacked: those edits are not in the next build until repacked.
         */
        suspend fun unbuiltEdits(runner: WorkbenchRunner, workspaceId: String): List<String> =
            runner.read(workspaceId) {
                // Nothing unpacked yet: no folder, so find fails and finds nothing.
                tryRun(
                    FindCommand(
                        rootPath = abs("workbench/boot"),
                        mindepth = "2",
                        maxdepth = "2",
                        name = STATE,
                    ),
                ).stdout
                    .lines().filter(String::isNotBlank).mapNotNull { path ->
                        val dir = path.removePrefix("$root/").substringBeforeLast('/')
                        val state = readText("$dir/$STATE")?.let { json.decodeFromString(BootState.serializer(), it) }
                        dir.substringAfterLast('/').takeIf {
                            state?.fingerprint != null && state.fingerprint != fingerprintOf(this, dir)
                        }
                    }.sorted()
            }
        private const val DTS = "dtb.dts"

        /** `same` or `differs`: whether the unpacked first device tree compiles back to its own bytes. */
        const val DTB_ROUND_TRIP: String = "dtb.roundtrip"
        internal const val RAMDISK_DIR = "ramdisk"
        private val RAMDISK_NAMES = listOf("ramdisk", "vendor_ramdisk00", "vendor_ramdisk")
        private const val BOOT_MAGIC_HEX = "414e44524f494421" // ANDROID!
        private const val VENDOR_BOOT_MAGIC_HEX = "564e4452424f4f54" // VNDRBOOT
        private const val AVB_MAGIC_HEX = "41564230" // AVB0
        private const val AVB_FOOTER_MAGIC = "AVBf" // the last 64 bytes of an image with an AVB footer
        private const val VBMETA_FLAGS_OFFSET = 120 // AvbVBMetaImageHeader.flags, big-endian uint32
        private const val INT_BYTES = 4
        private const val BITS_PER_BYTE = 8
        private const val BYTE_MASK = 0xFF
        private const val OCTAL = 8
        private const val HEX = 16
        private const val MIN_SUPERKEY = 8

        /** KernelPatch 0.13.9's kpimg, matching the pinned kptools (`ToolGroupCatalog.KPTOOLS`). */
        private const val KPIMG = "workbench/kernelpatch/0.13.9/kpimg-android"
        private const val KPIMG_URL = "https://github.com/bmax121/KernelPatch/releases/download/0.13.9/kpimg-android"
        private const val KPIMG_SHA256 = "eb2e3d16fe69410150efcf6f9425baf8cad9ac0c39f051fc8b40ce57c7143adb"
        private val json = Json { ignoreUnknownKeys = true }

        /** `unpack_bootimg --format info` lines (`key: value`) as header facts. */
        fun parseHeader(info: String): BootHeaderFacts {
            val fields = info.lines().mapNotNull { line ->
                line.split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().lowercase() to it[1].trim() }
            }.toMap().filterValues { it != "None" } // How unpack_bootimg writes a field this image does not have.
            fun long(vararg keys: String) = keys.firstNotNullOfOrNull {
                fields[it]?.substringBefore(
                    ' ',
                )?.toLongOrNull()
            } ?: 0L
            return BootHeaderFacts(
                headerVersion = long(
                    "boot image header version",
                    "header version",
                    "vendor boot image header version",
                ).toInt(),
                osVersion = fields["os version"].orEmpty(),
                osPatchLevel = fields["os patch level"].orEmpty(),
                pageSize = long("page size").toInt().takeIf { it > 0 } ?: BootHeaderFacts().pageSize,
                cmdline = fields["command line args"] ?: fields["vendor command line args"].orEmpty(),
                kernelSize = long("kernel_size", "kernel size"),
                ramdiskSize = long("ramdisk size", "vendor ramdisk total size"),
                dtbSize = long("dtb size"),
                recoveryDtboSize = long("recovery dtbo size"),
            )
        }

        /** kptools' listing of [kernel]'s KernelPatch parts, or null when it has none. */
        private suspend fun kpatchInfo(job: WorkbenchRunner.Job, kernel: String): String? =
            job.tryRun(KptoolsCommand(list = true, image = job.abs(kernel))).takeIf { it.exitCode == 0 }?.stdout

        /**
         * `cpio -itv --numeric-uid-gid` lines: mode, links, uid, gid, size, three date fields, name (`a -> b` for a
         * link). A directory's size is not compared (it differs between cpio and a filesystem).
         */
        internal fun cpioEntries(listing: String): List<RamdiskEntry> = listing.lines().mapNotNull { line ->
            val t = line.trim().split(Regex("""\s+"""))
            // A device node lists "major, minor" where the size is: one field more, and no size.
            val device = t.getOrNull(CPIO_SIZE_FIELD)?.endsWith(",") == true
            val nameField = CPIO_NAME_FIELD + if (device) 1 else 0
            if (t.size < nameField + 1) return@mapNotNull null
            val name = t.drop(nameField).joinToString(" ").substringBefore(" -> ").removePrefix("./")
            val dir = t[0].startsWith("d")
            val size = if (dir || device) 0L else t[CPIO_SIZE_FIELD].toLongOrNull() ?: 0L
            RamdiskEntry(name, size, dir)
                .takeIf { name.isNotEmpty() && name != "." }
        }

        /** `find -printf '%y %s %P'` lines of the ramdisk folder, as [cpioEntries] reads the archive. */
        internal fun folderEntries(listing: String): List<RamdiskEntry> = listing.lines().mapNotNull { line ->
            val parts = line.split(
                ' ',
                limit = 3,
            ).takeIf { it.size == 3 && it[2].isNotEmpty() } ?: return@mapNotNull null
            val dir = parts[0] == "d"
            RamdiskEntry(parts[2], if (dir) 0L else parts[1].toLongOrNull() ?: 0L, dir)
        }

        private const val CPIO_SIZE_FIELD = 4
        private const val CPIO_NAME_FIELD = 8

        private fun lineChanges(old: String, new: String): List<String> {
            val a = old.lines()
            val b = new.lines()
            return (0..<maxOf(a.size, b.size)).mapNotNull { i ->
                val was = a.getOrNull(i)
                val now = b.getOrNull(i)
                when {
                    was == now -> null
                    was == null -> "Line ${i + 1}: + $now"
                    now == null -> "Line ${i + 1}: - $was"
                    else -> "Line ${i + 1}: - $was | + $now"
                }
            }
        }
    }
}

/** How the unpacked image was laid out, kept in `workbench/boot/<p>/state.json` for the repack. */
@Serializable
private data class BootState(
    val source: String,
    val ramdisk: String?,
    val compression: RamdiskCompression?,
    val footerImageSize: Long?,
    /** [BootWorkbench.FINGERPRINT_SCRIPT] of the folder when it was unpacked or last repacked. */
    val fingerprint: String? = null,
)

/** The entries of an unpacked boot image changed, added and removed since it was unpacked or last repacked. */
data class ManifestDiff(val changed: Int, val added: Int, val removed: Int) {
    val total: Int get() = changed + added + removed

    companion object {
        /** [before] and [after] as `BootWorkbench.MANIFEST_SCRIPT` prints them. */
        fun of(before: String, after: String): ManifestDiff {
            fun entries(text: String) = text.lineSequence().filter(String::isNotBlank)
                .associate { it.substringBefore('\t') to it.substringAfter('\t') }
            val old = entries(before)
            val new = entries(after)
            return ManifestDiff(
                changed = old.keys.intersect(new.keys).count { old[it] != new[it] },
                added = (new.keys - old.keys).size,
                removed = (old.keys - new.keys).size,
            )
        }
    }
}

/** A ramdisk's compression, from its first bytes; the scripts take the input as `$1` and the output as `$2`. */
@Serializable
enum class RamdiskCompression(
    /** The kernel's name for its decoder (`CONFIG_RD_<name>`, `KernelFacts.ramdiskFormats`); null needs none. */
    val kernelName: String?,
) {
    GZIP("gzip"),
    LZ4_LEGACY("lz4"),
    LZ4_FRAME("lz4"),
    XZ("xz"),
    NONE(null),
    ;

    val opKind: RamdiskCompressionKind
        get() = when (this) {
            GZIP -> RamdiskCompressionKind.GZIP
            LZ4_LEGACY -> RamdiskCompressionKind.LZ4_LEGACY
            LZ4_FRAME -> RamdiskCompressionKind.LZ4_FRAME
            XZ -> RamdiskCompressionKind.XZ
            NONE -> RamdiskCompressionKind.NONE
        }

    companion object {
        fun of(head: ByteArray): RamdiskCompression {
            fun starts(vararg b: Int) = head.size >= b.size && b.indices.all { head[it] == b[it].toByte() }
            return when {
                starts(0x1f, 0x8b) -> GZIP
                starts(0x02, 0x21, 0x4c, 0x18) -> LZ4_LEGACY
                starts(0x04, 0x22, 0x4d, 0x18) -> LZ4_FRAME
                starts(0xfd, 0x37, 0x7a, 0x58, 0x5a) -> XZ
                else -> NONE
            }
        }
    }
}
