/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength", "TooManyFunctions")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Supported ramdisk compression schemes and their shell stream pipelines. */
enum class RamdiskCompressionKind(val decompressScript: String, val compressScript: String) {
    GZIP("gzip -dc \"$1\" > \"$2\"", "gzip -9nc \"$1\" > \"$2\""),
    LZ4_LEGACY("lz4 -dc \"$1\" > \"$2\"", "lz4 -l -12 --favor-decSpeed -c \"$1\" > \"$2\""),
    LZ4_FRAME("lz4 -dc \"$1\" > \"$2\"", "lz4 -12 -c \"$1\" > \"$2\""),
    XZ("xz -dc \"$1\" > \"$2\"", "xz --check=crc32 -c \"$1\" > \"$2\""),
    NONE("cp -f \"$1\" \"$2\"", "cp -f \"$1\" \"$2\""),
}

/** Typed operations for boot image workbench unpacking, repacking, DTB inspection, and kernel patching. */
object BootOps {
    private const val MKBOOTFS_ARG_INDEX = 5
    private const val KPTOOLS_ARG_INDEX = 5
    private val OCTAL_BYTES_REGEX = Regex("""(\\[0-7]{3})+""")

    internal const val LIST_WORK_FSTABS_SCRIPT: String = "cd \"$1\" && find . -path './*/etc/fstab*' -type f | sort"

    internal const val UNPACK_RAMDISK_CPIO_SCRIPT: String =
        "mkdir -p \"$1\" && fakeroot -s \"$3\" -- sh -c " +
            "'cd \"$1\" && cpio -idmu --no-absolute-filenames --quiet < \"$2\"' sh \"$1\" \"$2\""

    internal const val REPACK_RAMDISK_CPIO_SCRIPT: String =
        "if [ -f \"$4\" ]; then fakeroot -i \"$4\" -s \"$4\" -- \"$3\" \"$1\" > \"$2\"; " +
            "else \"$3\" \"$1\" > \"$2\"; fi"

    internal const val LIST_CPIO_SCRIPT: String = "cpio -itv --quiet --numeric-uid-gid < \"$1\""

    internal const val INSPECT_INIT_SCRIPT: String =
        "if [ -L \"$1/init\" ]; then t=$(readlink \"$1/init\"); case \"\$t\" in " +
            "/*) f=\"$1\$t\";; *) f=\"$1/\$t\";; esac; " +
            "if [ -f \"\$f\" ] && [ -x \"\$f\" ]; then echo link; else echo dangling; fi; " +
            "elif [ -f \"$1/init\" ]; then h=$(xxd -p -l 4 \"$1/init\"); " +
            "if [ -n \"\$h\" ] && [ ! -x \"$1/init\" ]; then echo notexecutable; " +
            "else echo \"${'$'}{h:-empty}\"; fi; " +
            "elif [ -e \"$1/init\" ]; then echo notfile; fi"

    internal const val FINGERPRINT_SCRIPT: String = """
            cd "$1" && {
              if [ -d ramdisk ]; then
                (cd ramdisk && find . -printf '%p %m %l\n' | LC_ALL=C sort && find . -type f -print0 | LC_ALL=C sort -z | xargs -0 -r sha256sum)
              fi
              if [ -f dtb.dts ]; then sha256sum dtb.dts; fi
              if [ -f unpacked/kernel ]; then sha256sum unpacked/kernel; fi
            } | sha256sum | cut -c1-64
        """

    internal const val MANIFEST_SCRIPT: String = """
            cd "$1" || exit 0
            if [ -d ramdisk ]; then
              (cd ramdisk && find . -mindepth 1 | LC_ALL=C sort | while IFS= read -r f; do
                h=-
                if [ -f "${'$'}f" ] && [ ! -L "${'$'}f" ]; then h=${'$'}(sha256sum < "${'$'}f" | cut -c1-64); fi
                m=${'$'}(stat -c %a "${'$'}f"); l=${'$'}(readlink "${'$'}f")
                printf 'ramdisk/%s\t%s\t%s\t%s\n' "${'$'}{f#./}" "${'$'}m" "${'$'}l" "${'$'}h"
              done)
            fi
            for f in dtb.dts unpacked/kernel; do
              [ -f "${'$'}f" ] && printf '%s\t\t\t%s\n' "${'$'}f" "${'$'}(sha256sum < "${'$'}f" | cut -c1-64)"
            done
            exit 0
        """

    internal const val DTB_UNPACK_SCRIPT: String = """
            set -e
            cd "$1"
            cp -f unpacked/dtb dtb.orig
            size=${'$'}(stat -c %s dtb.orig); off=0; n=0
            while [ ${'$'}off -lt ${'$'}size ] && [ "${'$'}(xxd -p -s ${'$'}off -l 4 dtb.orig)" = d00dfeed ]; do
              sz=${'$'}((0x${'$'}(xxd -p -s ${'$'}((off + 4)) -l 4 dtb.orig)))
              [ ${'$'}sz -gt 0 ] && [ ${'$'}((off + sz)) -le ${'$'}size ] || break
              off=${'$'}((off + sz)); n=${'$'}((n + 1))
            done
            "$2" -q -I dtb -O dts -o dtb.first.dts dtb.orig
            "$2" -q -I dts -O dtb -o dtb.check dtb.first.dts
            first=${'$'}((0x${'$'}(xxd -p -s 4 -l 4 dtb.orig)))
            if head -c ${'$'}first dtb.orig | cmp -s - dtb.check; then rt=same; else rt=differs; fi
            echo ${'$'}rt > dtb.roundtrip
            {
              if [ ${'$'}n -gt 1 ]; then
                echo "// This dtb holds ${'$'}n device trees; this is the first. Repack keeps the others as they are."
              fi
              if [ ${'$'}rt = same ]; then
                echo "// Compiled back, this tree gives the same bytes: an edit changes only what you change."
              else
                echo "// Compiled back, this tree does not give the same bytes (dtc lays it out its own way): an edit rewrites the whole tree. Leave it unedited to keep the original bytes."
              fi
              cat dtb.first.dts
            } > dtb.dts
            rm -f dtb.first.dts dtb.check
            sha256sum dtb.dts > dtb.dts.sha
        """

    internal const val DTB_REPACK_SCRIPT: String = """
            set -e
            cd "$1"
            if [ ! -f dtb.orig ] || { [ -f dtb.dts.sha ] && sha256sum -c --status dtb.dts.sha; }; then
              [ -f dtb.orig ] && cp -f dtb.orig unpacked/dtb
              exit 0
            fi
            "$2" -q -I dts -O dtb -o dtb.first dtb.dts
            first=${'$'}((0x${'$'}(xxd -p -s 4 -l 4 dtb.orig)))
            { cat dtb.first; tail -c +${'$'}((first + 1)) dtb.orig; } > unpacked/dtb
            rm -f dtb.first
            if [ "${'$'}(cat dtb.roundtrip 2>/dev/null)" = differs ]; then echo rewritten; fi
        """

    internal const val AVB_FOOTER_MAGIC_SCRIPT: String = "tail -c 64 \"$1\" | head -c 4"

    internal const val DOWNLOAD_KPIMG_SCRIPT: String =
        "[ -f \"$1\" ] && echo \"$2  $1\" | sha256sum -c --status && exit 0; " +
            "mkdir -p \"$(dirname \"$1\")\" && curl -fsSL --retry 3 \"$3\" -o \"$1.partial\" && " +
            "echo \"$2  $1.partial\" | sha256sum -c --status && mv -f -T \"$1.partial\" \"$1\""

    internal const val PATCH_KERNEL_SCRIPT: String =
        "\"$3\" -p -i \"$1\" -k \"$4\" --skey-fd 3 -o \"$1.new\" 3< \"$2\" && mv -f -T \"$1.new\" \"$1\""

    fun listWorkFstabs(workDir: ToolPath): PureToolOperation<List<String>> = ListWorkFstabs(workDir)

    fun decompressRamdisk(kind: RamdiskCompressionKind, input: ToolPath, output: ToolPath): PureToolOperation<Unit> =
        DecompressRamdisk(kind, input, output)

    fun compressRamdisk(kind: RamdiskCompressionKind, input: ToolPath, output: ToolPath): PureToolOperation<Unit> =
        CompressRamdisk(kind, input, output)

    fun unpackRamdiskCpio(ramdiskDir: ToolPath, cpioFile: ToolPath, fakerootState: ToolPath): PureToolOperation<Unit> =
        UnpackRamdiskCpio(ramdiskDir, cpioFile, fakerootState)

    fun repackRamdiskCpio(ramdiskDir: ToolPath, cpioFile: ToolPath, fakerootState: ToolPath): PureToolOperation<Unit> =
        RepackRamdiskCpio(ramdiskDir, cpioFile, fakerootState)

    fun listCpio(cpioFile: ToolPath): PureToolOperation<String> = ListCpio(cpioFile)

    fun inspectInit(ramdiskDir: ToolPath): PureToolOperation<String> = InspectInit(ramdiskDir)

    fun unpackDtb(dir: ToolPath): PureToolOperation<Unit> = UnpackDtb(dir)

    fun repackDtb(dir: ToolPath): PureToolOperation<String> = RepackDtb(dir)

    fun fingerprint(dir: ToolPath): PureToolOperation<String> = Fingerprint(dir)

    fun manifest(dir: ToolPath): PureToolOperation<String> = Manifest(dir)

    fun readAvbFooterMagic(image: ToolPath): PureToolOperation<String> = ReadAvbFooterMagic(image)

    fun downloadKpimgIfNeeded(kpimgPath: ToolPath, expectedSha256: String, url: String): PureToolOperation<Unit> =
        DownloadKpimgIfNeeded(kpimgPath, expectedSha256, url)

    fun patchKernelWithKptools(kernel: ToolPath, keyFile: ToolPath, kpimg: ToolPath): PureToolOperation<Unit> =
        PatchKernelWithKptools(kernel, keyFile, kpimg)

    fun patchVbmetaFlagsBytes(partialImage: ToolPath, octalBytes: String, offset: Int): PureToolOperation<Unit> =
        PatchVbmetaFlagsBytes(partialImage, octalBytes, offset)

    data class ListWorkFstabs(val workDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LIST_WORK_FSTABS_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> =
            result.stdout.lines().filter(String::isNotBlank)
    }

    data class DecompressRamdisk(val kind: RamdiskCompressionKind, val input: ToolPath, val output: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", kind.decompressScript, "sh", input.value, output.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CompressRamdisk(val kind: RamdiskCompressionKind, val input: ToolPath, val output: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", kind.compressScript, "sh", input.value, output.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class UnpackRamdiskCpio(val ramdiskDir: ToolPath, val cpioFile: ToolPath, val fakerootState: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", UNPACK_RAMDISK_CPIO_SCRIPT, "sh", ramdiskDir.value, cpioFile.value, fakerootState.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class RepackRamdiskCpio(val ramdiskDir: ToolPath, val cpioFile: ToolPath, val fakerootState: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MKBOOTFS_ARG_INDEX to ToolId.MKBOOTFS)

        override fun getArguments(): List<String> = listOf(
            "-c",
            REPACK_RAMDISK_CPIO_SCRIPT,
            "sh",
            ramdiskDir.value,
            cpioFile.value,
            ToolId.MKBOOTFS.logicalName,
            fakerootState.value,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ListCpio(val cpioFile: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LIST_CPIO_SCRIPT, "sh", cpioFile.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class InspectInit(val ramdiskDir: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", INSPECT_INIT_SCRIPT, "sh", ramdiskDir.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class UnpackDtb(val dir: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", DTB_UNPACK_SCRIPT, "sh", dir.value, "dtc")

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class RepackDtb(val dir: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", DTB_REPACK_SCRIPT, "sh", dir.value, "dtc")

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class Fingerprint(val dir: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FINGERPRINT_SCRIPT, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }

    data class Manifest(val dir: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", MANIFEST_SCRIPT, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class ReadAvbFooterMagic(val image: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", AVB_FOOTER_MAGIC_SCRIPT, "sh", image.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }

    data class DownloadKpimgIfNeeded(val kpimgPath: ToolPath, val expectedSha256: String, val url: String) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", DOWNLOAD_KPIMG_SCRIPT, "sh", kpimgPath.value, expectedSha256, url)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class PatchKernelWithKptools(val kernel: ToolPath, val keyFile: ToolPath, val kpimg: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(KPTOOLS_ARG_INDEX to ToolId.KPTOOLS)

        override fun getArguments(): List<String> = listOf(
            "-c",
            PATCH_KERNEL_SCRIPT,
            "sh",
            kernel.value,
            keyFile.value,
            ToolId.KPTOOLS.logicalName,
            kpimg.value,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class PatchVbmetaFlagsBytes(val partialImage: ToolPath, val octalBytes: String, val offset: Int) :
        PureToolOperation<Unit> {
        init {
            require(OCTAL_BYTES_REGEX.matches(octalBytes)) { "Invalid octal byte sequence: $octalBytes" }
            require(offset >= 0) { "Negative offset: $offset" }
        }

        private val script: String =
            "printf '$octalBytes' | dd of=\"$1\" bs=1 seek=$offset conv=notrunc status=none"

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script, "sh", partialImage.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
