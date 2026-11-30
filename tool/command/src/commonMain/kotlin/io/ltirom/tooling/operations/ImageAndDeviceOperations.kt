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

import io.ltirom.tooling.adapters.mkfserofs.ExecuteCommand
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Typed nested-archive browsing and selective member extraction operation. */
object ArchiveBrowseOps {
    private const val SEVEN_ZZ_ARG_INDEX = 4

    const val SCRIPT: String = """
        set -e
        mode="$1"; z="$2"; c="$3"; dest="$4"; f="$5"; shift 5
        mkdir -p "${'$'}c"
        magic() { xxd -p -l 8 "$1" | tr -d '\n'; }
        stream() { case "$1" in 1f8b*|fd377a585a00*|28b52ffd*|425a68*) return 0 ;; esac; return 1; }
        lz4ish() { case "$1" in 04224d18*|02214c18*) return 0 ;; esac; return 1; }
        # Writes member $2 of file $1 (any member of a single stream) to stdout. sh has no locals: hence "_mg".
        cat_member() {
          _mg=$(magic "$1")
          if lz4ish "${'$'}_mg"; then lz4 -dc "$1"
          elif stream "${'$'}_mg"; then "${'$'}z" e -so "$1"
          else "${'$'}z" e -so -spd "$1" -- "$2"
          fi
        }
        container() {
          case "$1" in 504b0304*|504b0506*|377abcaf271c*|526172211a07*|1f8b*|fd377a585a00*|28b52ffd*|425a68*|04224d18*|02214c18*) return 0 ;; esac
          [ "$(printf %s "$1" | cut -c515-524)" = 7573746172 ]
        }
        while [ ${'$'}# -gt 0 ] && [ "$1" != "--" ]; do
          # Keyed by the parent's path, size and time: a replaced archive never serves its old members.
          k="${'$'}c/$(printf '%s\n' "${'$'}f" "$(stat -c %s.%.9Y.%i "${'$'}f")" "$1" | sha1sum | cut -c1-16)"
          if [ ! -s "${'$'}k" ]; then
            peek=$(cat_member "${'$'}f" "$1" 2>/dev/null | head -c 512 | xxd -p | tr -d '\n')
            if ! container "${'$'}peek"; then echo "magic ${'$'}peek"; echo "notarchive $1"; exit 0; fi
            # Its own side name: two reads of one member (reads take no job lock) never write the same file.
            p="${'$'}k.partial.${'$'}${'$'}"
            cat_member "${'$'}f" "$1" > "${'$'}p" && mv -T "${'$'}p" "${'$'}k" || { rm -f "${'$'}p"; exit 1; }
          fi
          f="${'$'}k"; shift
        done
        [ "${'$'}{1:-}" = "--" ] && shift
        echo "magic $(xxd -p -l 512 "${'$'}f" | tr -d '\n')"
        if [ "${'$'}mode" = list ]; then
          if lz4ish "$(magic "${'$'}f")"; then echo lz4; else "${'$'}z" l -slt -ba "${'$'}f" || [ ${'$'}? -eq 1 ]; fi
        else
          for m in "$@"; do
            case "/${'$'}m/" in */../*|//*) echo "unsafe member path: ${'$'}m" >&2; exit 2 ;; esac
            # Resolved, the folder must be inside dest before anything is made: a link must not lead the write out.
            mkdir -p "${'$'}dest"
            d="${'$'}dest/$(dirname "${'$'}m")"
            case "$(realpath -m "${'$'}d")/" in "$(realpath "${'$'}dest")"/*) ;;
              *) echo "unsafe member path: ${'$'}m" >&2; exit 2 ;; esac
            mkdir -p "${'$'}d"
            rm -f "${'$'}dest/${'$'}m"
            cat_member "${'$'}f" "${'$'}m" > "${'$'}dest/${'$'}m"
            echo "extracted ${'$'}m"
          done
        fi
    """

    fun list(cacheDir: ToolPath, archivePath: ToolPath, chain: List<String>): PureToolOperation<String> =
        Browse(mode = "list", cacheDir = cacheDir, destDir = "-", archivePath = archivePath, chain = chain)

    fun extract(
        cacheDir: ToolPath,
        destDir: ToolPath,
        archivePath: ToolPath,
        chain: List<String>,
        members: List<String>,
    ): PureToolOperation<String> = Browse(
        mode = "extract",
        cacheDir = cacheDir,
        destDir = destDir.value,
        archivePath = archivePath,
        chain = chain,
        members = members,
    )

    data class Browse(
        val mode: String,
        val cacheDir: ToolPath,
        val destDir: String,
        val archivePath: ToolPath,
        val chain: List<String> = emptyList(),
        val members: List<String> = emptyList(),
    ) : PureToolOperation<String> {
        override val risk: ToolRisk = if (mode == "list") ToolRisk.READ_ONLY else ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(SEVEN_ZZ_ARG_INDEX to ToolId.SEVEN_ZZ)

        override fun getArguments(): List<String> = buildList {
            add("-c")
            add(SCRIPT)
            add("sh")
            add(mode)
            add(ToolId.SEVEN_ZZ.logicalName)
            add(cacheDir.value)
            add(destDir)
            add(archivePath.value)
            addAll(chain)
            if (members.isNotEmpty() || mode == "extract") {
                add("--")
                addAll(members)
            }
        }

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Typed operations for read-only image mounting, sparse conversion, hashing, and selective export. */
object ImageBrowserOps {
    private const val MOUNTER_ARG_INDEX = 3
    private const val SIMG2IMG_CACHED_ARG_INDEX = 5
    private const val LPUNPACK_CACHED_ARG_INDEX = 5
    private const val LPDUMP_SPARSE_SIMG_ARG_INDEX = 3
    private const val LPDUMP_SPARSE_LPDUMP_ARG_INDEX = 4

    internal const val LIST_IMAGES_SCRIPT: String = """
    cd "$1" || exit 0
    for f in firmware/extracted/*.img firmware/raw/*.img firmware/replacements/*.img out/images/*.img out/extra/*.img; do
      [ -f "${'$'}f" ] && [ ! -L "${'$'}f" ] || continue
      printf '%s\t%s\t%s\t%s\t%s\n' "${'$'}f" "$(stat -c %s "${'$'}f")" "$(xxd -p -l 4 "${'$'}f")" \
        "$(xxd -p -s 1024 -l 64 "${'$'}f" | tr -d '\n')" "$(xxd -p -s 4096 -l 4 "${'$'}f")"
    done
"""

    internal const val EXPAND_SPARSE_SCRIPT: String =
        "s=$(stat -c '%s %y %z %i' \"$1\"); [ -f \"$2\" ] && " +
            "[ \"$(cat \"$2.src\" 2>/dev/null)\" = \"${'$'}s\" ] && exit 0; rm -f \"$2.partial\" \"$2.src\"; " +
            "\"$3\" \"$1\" \"$2.partial\" >&2 && " +
            "mv -f -T \"$2.partial\" \"$2\" && printf '%s' \"${'$'}s\" > \"$2.src\""

    internal const val UNPACK_SUPER_MEMBER_SCRIPT: String =
        "s=$(stat -c '%s %y %z %i' \"$1\"); [ -f \"$2/$4.img\" ] && " +
            "[ \"$(cat \"$2/$4.img.src\" 2>/dev/null)\" = \"${'$'}s\" ] && exit 0; mkdir -p \"$2\"; " +
            "rm -f \"$2/$4.img\" \"$2/$4.img.src\"; \"$3\" -p \"$4\" \"$1\" \"$2\" >&2 && " +
            "printf '%s' \"${'$'}s\" > \"$2/$4.img.src\""

    internal const val READ_MOUNTED_IMAGE_SCRIPT: String = """
    set -e
    m="$1"; img="$2"; mnt="$3"
    mkdir -p "${'$'}mnt"
    if [ "$4" = ext4 ]; then "${'$'}m" "${'$'}img" "${'$'}mnt" -o ro,fakeroot >&2; else "${'$'}m" "${'$'}img" "${'$'}mnt" >&2; fi
    trap 'fusermount3 -u "${'$'}mnt" 2>/dev/null; rmdir "${'$'}mnt" 2>/dev/null' EXIT
    find "${'$'}mnt" -mindepth 1 -printf "$5"
    echo '#--'
    find "${'$'}mnt" -exec stat -c '%u %g %a %n' {} +
    echo '#--'
    getfattr -R -h -n security.selinux --absolute-names "${'$'}mnt"
    getfattr -R -h -n security.capability -e hex --absolute-names "${'$'}mnt" 2>/dev/null || true
"""

    internal const val HASH_MOUNTED_IMAGE_SCRIPT: String = """
    set -e
    m="$1"; img="$2"; mnt="$3"
    mkdir -p "${'$'}mnt"
    if [ "$4" = ext4 ]; then "${'$'}m" "${'$'}img" "${'$'}mnt" -o ro,fakeroot >&2; else "${'$'}m" "${'$'}img" "${'$'}mnt" >&2; fi
    trap 'cd /; fusermount3 -u "${'$'}mnt" 2>/dev/null; rmdir "${'$'}mnt" 2>/dev/null' EXIT
    cd "${'$'}mnt"
    tr '\n' '\000' < "$5" | xargs -0 -r sha256sum --
"""

    internal const val TREE_HASH_SCRIPT: String =
        "cd \"\$1\" && tr '\\n' '\\000' < \"\$2\" | xargs -0 -r sha256sum --"

    internal const val COPY_ONE_SCRIPT: String = """
    set -e
    root=${'$'}(realpath -m "$1"); out=${'$'}(realpath -m "$2"); p="$3"
    from=${'$'}(realpath -m "${'$'}(dirname "$1/${'$'}p")"); to=${'$'}(realpath -m "${'$'}(dirname "$2/${'$'}p")")
    case "${'$'}from/" in "${'$'}root"/*) ;; *) echo "${'$'}p: a link on its way leaves the image" >&2; exit 3 ;; esac
    case "${'$'}to/" in "${'$'}out"/*) ;; *) echo "${'$'}p: a link on its way leaves the export folder" >&2; exit 3 ;; esac
    mkdir -p "${'$'}(dirname "$2/${'$'}p")"; rm -rf "$2/${'$'}p"
    cp -a -T "$1/${'$'}p" "$2/${'$'}p"
"""

    internal const val COPY_FROM_MOUNT_SCRIPT: String = """
    set -e
    m="$1"; img="$2"; mnt="$3"; fs="$4"; dest="$5"; INSIDE="$6"; shift 6
    mkdir -p "${'$'}mnt"
    if [ "${'$'}fs" = ext4 ]; then "${'$'}m" "${'$'}img" "${'$'}mnt" -o ro,fakeroot >&2; else "${'$'}m" "${'$'}img" "${'$'}mnt" >&2; fi
    trap 'fusermount3 -u "${'$'}mnt" 2>/dev/null; rmdir "${'$'}mnt" 2>/dev/null' EXIT
    for p; do sh -c "${'$'}INSIDE" sh "${'$'}mnt" "${'$'}dest" "${'$'}p"; done
"""

    internal const val UNPACK_MOUNTED_TREE_SCRIPT: String = """
            set -e
            m="$1"; img="$2"; tree="$3"; mnt="$3.mnt"
            mkdir -p "${'$'}mnt"
            # The mounter's own output (erofsfuse prints its version) goes to stderr: stdout is the dump.
            if [ "$4" = ext4 ]; then "${'$'}m" "${'$'}img" "${'$'}mnt" -o ro,fakeroot >&2; else "${'$'}m" "${'$'}img" "${'$'}mnt" >&2; fi
            trap 'fusermount3 -u "${'$'}mnt" 2>/dev/null; rmdir "${'$'}mnt" 2>/dev/null' EXIT
            find "${'$'}mnt" -exec stat -c '%u %g %a %n' {} +
            echo '#--'
            getfattr -R -h -n security.selinux --absolute-names "${'$'}mnt"
            getfattr -R -h -n security.capability -e hex --absolute-names "${'$'}mnt" 2>/dev/null || true
            rm -rf "${'$'}tree"
            cp -r --no-dereference --preserve=links,timestamps -T "${'$'}mnt" "${'$'}tree"
            rm -rf "${'$'}tree/lost+found"
        """

    internal const val LPDUMP_SPARSE_SCRIPT: String =
        "t=$(mktemp) && trap 'rm -f \"\$t\"' EXIT && \"$1\" \"$3\" \"\$t\" >&2 && \"$2\" \"\$t\""

    fun listWorkspaceImages(root: ToolPath): PureToolOperation<String> = ListWorkspaceImages(root)

    fun expandSparseIfStale(image: ToolPath, rawDest: ToolPath): PureToolOperation<Unit> =
        ExpandSparseIfStale(image, rawDest)

    fun unpackSuperMemberIfStale(rawImage: ToolPath, partsDir: ToolPath, member: String): PureToolOperation<Unit> =
        UnpackSuperMemberIfStale(rawImage, partsDir, member)

    fun readMountedImage(
        useFuse2fs: Boolean,
        image: ToolPath,
        mountPoint: ToolPath,
        fsName: String,
        findPrintfFormat: String,
    ): PureToolOperation<String> = ReadMountedImage(useFuse2fs, image, mountPoint, fsName, findPrintfFormat)

    fun hashInMountedImage(
        useFuse2fs: Boolean,
        image: ToolPath,
        mountPoint: ToolPath,
        fsName: String,
        listFile: ToolPath,
    ): PureToolOperation<String> = HashInMountedImage(useFuse2fs, image, mountPoint, fsName, listFile)

    fun hashInTreeFromList(folder: ToolPath, listFile: ToolPath): PureToolOperation<String> =
        HashInTreeFromList(folder, listFile)

    fun copyFromMountedImage(
        useFuse2fs: Boolean,
        image: ToolPath,
        mountPoint: ToolPath,
        fsName: String,
        destDir: ToolPath,
        paths: List<String>,
    ): PureToolOperation<Unit> = CopyFromMountedImage(useFuse2fs, image, mountPoint, fsName, destDir, paths)

    fun copyOneFromTree(treeDir: ToolPath, destDir: ToolPath, relPath: String): PureToolOperation<Unit> =
        CopyOneFromTree(treeDir, destDir, relPath)

    fun unpackMountedTree(
        useFuse2fs: Boolean,
        image: ToolPath,
        treeDir: ToolPath,
        fsName: String,
    ): PureToolOperation<String> = UnpackMountedTree(useFuse2fs, image, treeDir, fsName)

    fun lpdumpSparse(sparseImage: ToolPath): PureToolOperation<String> = LpdumpSparse(sparseImage)

    private fun mounterToolId(useFuse2fs: Boolean): ToolId = if (useFuse2fs) ToolId.FUSE2FS else ToolId.EROFSFUSE

    data class ListWorkspaceImages(val root: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LIST_IMAGES_SCRIPT, "sh", root.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class ExpandSparseIfStale(val image: ToolPath, val rawDest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(SIMG2IMG_CACHED_ARG_INDEX to ToolId.SIMG2IMG)

        override fun getArguments(): List<String> =
            listOf("-c", EXPAND_SPARSE_SCRIPT, "sh", image.value, rawDest.value, ToolId.SIMG2IMG.logicalName)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class UnpackSuperMemberIfStale(val rawImage: ToolPath, val partsDir: ToolPath, val member: String) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(LPUNPACK_CACHED_ARG_INDEX to ToolId.LPUNPACK)

        override fun getArguments(): List<String> = listOf(
            "-c",
            UNPACK_SUPER_MEMBER_SCRIPT,
            "sh",
            rawImage.value,
            partsDir.value,
            ToolId.LPUNPACK.logicalName,
            member,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ReadMountedImage(
        val useFuse2fs: Boolean,
        val image: ToolPath,
        val mountPoint: ToolPath,
        val fsName: String,
        val findPrintfFormat: String,
    ) : PureToolOperation<String> {
        private val mounter: ToolId = mounterToolId(useFuse2fs)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MOUNTER_ARG_INDEX to mounter)

        override fun getArguments(): List<String> = listOf(
            "-c",
            READ_MOUNTED_IMAGE_SCRIPT,
            "sh",
            mounter.logicalName,
            image.value,
            mountPoint.value,
            fsName,
            findPrintfFormat,
        )

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class HashInMountedImage(
        val useFuse2fs: Boolean,
        val image: ToolPath,
        val mountPoint: ToolPath,
        val fsName: String,
        val listFile: ToolPath,
    ) : PureToolOperation<String> {
        private val mounter: ToolId = mounterToolId(useFuse2fs)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MOUNTER_ARG_INDEX to mounter)

        override fun getArguments(): List<String> = listOf(
            "-c",
            HASH_MOUNTED_IMAGE_SCRIPT,
            "sh",
            mounter.logicalName,
            image.value,
            mountPoint.value,
            fsName,
            listFile.value,
        )

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class HashInTreeFromList(val folder: ToolPath, val listFile: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", TREE_HASH_SCRIPT, "sh", folder.value, listFile.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class CopyFromMountedImage(
        val useFuse2fs: Boolean,
        val image: ToolPath,
        val mountPoint: ToolPath,
        val fsName: String,
        val destDir: ToolPath,
        val paths: List<String>,
    ) : PureToolOperation<Unit> {
        private val mounter: ToolId = mounterToolId(useFuse2fs)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MOUNTER_ARG_INDEX to mounter)

        override fun getArguments(): List<String> = buildList {
            add("-c")
            add(COPY_FROM_MOUNT_SCRIPT)
            add("sh")
            add(mounter.logicalName)
            add(image.value)
            add(mountPoint.value)
            add(fsName)
            add(destDir.value)
            add(COPY_ONE_SCRIPT)
            addAll(paths)
        }

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyOneFromTree(val treeDir: ToolPath, val destDir: ToolPath, val relPath: String) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", COPY_ONE_SCRIPT, "sh", treeDir.value, destDir.value, relPath)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class UnpackMountedTree(
        val useFuse2fs: Boolean,
        val image: ToolPath,
        val treeDir: ToolPath,
        val fsName: String,
    ) : PureToolOperation<String> {
        private val mounter: ToolId = mounterToolId(useFuse2fs)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MOUNTER_ARG_INDEX to mounter)

        override fun getArguments(): List<String> = listOf(
            "-c",
            UNPACK_MOUNTED_TREE_SCRIPT,
            "sh",
            mounter.logicalName,
            image.value,
            treeDir.value,
            fsName,
        )

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class LpdumpSparse(val sparseImage: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(
            LPDUMP_SPARSE_SIMG_ARG_INDEX to ToolId.SIMG2IMG,
            LPDUMP_SPARSE_LPDUMP_ARG_INDEX to ToolId.LPDUMP,
        )

        override fun getArguments(): List<String> = listOf(
            "-c",
            LPDUMP_SPARSE_SCRIPT,
            "sh",
            ToolId.SIMG2IMG.logicalName,
            ToolId.LPDUMP.logicalName,
            sparseImage.value,
        )

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Typed operations for verifying a running device via ADB and saving check receipts. */
object DeviceOps {
    private const val ADB_ARG_INDEX = 3

    internal const val CHECK_SCRIPT: String = "timeout 60 \"\$1\" -s \"\$2\" shell \"\$3\" 2>&1"

    internal const val SAVE_SCRIPT: String = """cd "$1" || exit 1
d="$2"
[ -L records ] || [ -L "${'$'}d" ] || [ -L "${'$'}d/device-check.json" ] && { echo "a link is on the way" >&2; exit 1; }
mkdir -p "${'$'}d" || exit 1
t=${'$'}(mktemp "${'$'}d/device-check.json.XXXXXX") || exit 1
trap 'rm -f -- "${'$'}t"' EXIT
printf '%s\n' "$3" > "${'$'}t" && mv -f -T "${'$'}t" "${'$'}d/device-check.json""""

    internal fun phoneScript(crashLogLines: Int): String = "echo stamp=\$(getprop ro.lti.timestamp); " +
        "echo booted=\$(getprop sys.boot_completed); echo selinux=\$(getenforce 2>/dev/null); " +
        "echo vb=\$(getprop ro.boot.verifiedbootstate); " +
        "if logs=\$(logcat -b crash -d 2>/dev/null); then " +
        "echo crash-status=ok; printf '%s\\n' \"\$logs\" | sed -n " +
        "-e 's/.*Process: \\([^,]*\\),.*/crash=\\1/p' -e 's/.*>>> \\(.*\\) <<<.*/crash=\\1/p'; " +
        "printf '%s\\n' \"\$logs\" | tail -n $crashLogLines | sed 's/^/crash-log=/'; " +
        "else echo crash-status=unavailable; fi"

    fun runPhoneCheck(serial: String, crashLogLines: Int): PureToolOperation<String> =
        RunPhoneCheck(serial, crashLogLines)

    fun saveCheckResult(workspaceRoot: ToolPath, recordDir: String, resultJson: String): PureToolOperation<Unit> =
        SaveCheckResult(workspaceRoot, recordDir, resultJson)

    data class RunPhoneCheck(val serial: String, val crashLogLines: Int) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(ADB_ARG_INDEX to ToolId.ADB)

        override fun getArguments(): List<String> =
            listOf("-c", CHECK_SCRIPT, "sh", ToolId.ADB.logicalName, serial, phoneScript(crashLogLines))

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class SaveCheckResult(val workspaceRoot: ToolPath, val recordDir: String, val resultJson: String) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", SAVE_SCRIPT, "sh", workspaceRoot.value, recordDir, resultJson)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}

/** Typed operations for probing connected phones via ADB/fastboot and listing flashable workspace images. */
object PhoneOps {
    private const val DEVICE_TOOL_ARG_INDEX = 3

    internal const val LIST_SCRIPT: String = "timeout 15 \"\$1\" devices -l 2>&1"
    internal const val GETVAR_SCRIPT: String = "timeout 30 \"\$1\" -s \"\$2\" getvar all 2>&1"
    internal const val GETPROP_SCRIPT: String = "timeout 15 \"\$1\" -s \"\$2\" shell getprop 2>&1"
    internal const val REBOOT_SCRIPT: String = "timeout 15 \"\$1\" -s \"\$2\" reboot \$3 2>&1"

    internal const val IMAGES_SCRIPT: String = """cd "$1" || exit 1
for f in out/images/*.img out/package/.stage/*.img out/extra/super.img firmware/extracted/*.img; do
  [ -f "${'$'}f" ] || continue
  size=${'$'}(stat -c %s "${'$'}f"); full=${'$'}size; sparse=0
  if [ "${'$'}(od -An -tx4 -N4 "${'$'}f" | tr -d ' ')" = ed26ff3a ]; then
    blk=${'$'}(od -An -tu4 -j12 -N4 "${'$'}f" | tr -d ' '); n=${'$'}(od -An -tu4 -j16 -N4 "${'$'}f" | tr -d ' ')
    full=${'$'}((blk * n)); sparse=1
  fi
  printf '%s\t%s\t%s\t%s\n' "${'$'}f" "${'$'}size" "${'$'}full" "${'$'}sparse"
done"""

    fun listDevices(fastboot: Boolean): PureToolOperation<String> = ListDevices(fastboot)

    fun getvarAll(serial: String): PureToolOperation<String> = GetvarAll(serial)

    fun getprop(serial: String): PureToolOperation<String> = Getprop(serial)

    fun reboot(fastboot: Boolean, serial: String, target: String): PureToolOperation<Unit> =
        Reboot(fastboot, serial, target)

    fun listImages(workspaceRoot: ToolPath): PureToolOperation<String> = ListImages(workspaceRoot)

    data class ListDevices(val fastboot: Boolean) : PureToolOperation<String> {
        private val tool: ToolId = if (fastboot) ToolId.FASTBOOT else ToolId.ADB

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(DEVICE_TOOL_ARG_INDEX to tool)

        override fun getArguments(): List<String> = listOf("-c", LIST_SCRIPT, "sh", tool.logicalName)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class GetvarAll(val serial: String) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(DEVICE_TOOL_ARG_INDEX to ToolId.FASTBOOT)

        override fun getArguments(): List<String> =
            listOf("-c", GETVAR_SCRIPT, "sh", ToolId.FASTBOOT.logicalName, serial)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class Getprop(val serial: String) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(DEVICE_TOOL_ARG_INDEX to ToolId.ADB)

        override fun getArguments(): List<String> = listOf("-c", GETPROP_SCRIPT, "sh", ToolId.ADB.logicalName, serial)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class Reboot(val fastboot: Boolean, val serial: String, val target: String) : PureToolOperation<Unit> {
        private val tool: ToolId = if (fastboot) ToolId.FASTBOOT else ToolId.ADB

        override val risk: ToolRisk = ToolRisk.DEVICE_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(DEVICE_TOOL_ARG_INDEX to tool)

        override fun getArguments(): List<String> = listOf("-c", REBOOT_SCRIPT, "sh", tool.logicalName, serial, target)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ListImages(val workspaceRoot: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", IMAGES_SCRIPT, "sh", workspaceRoot.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Parameters for [ErofsTrialOps.timedMkfs]. */
data class ErofsTrialRequest(
    val outImage: ToolPath,
    val sourceTree: ToolPath,
    val mountPoint: String,
    val blockSize: Int,
    val compression: String?,
    val dedupe: Boolean,
    val clusterKib: Int?,
    val fsConfig: ToolPath,
    val fileContexts: ToolPath,
)

/** Typed operation for timing an EROFS build trial without leaving the trial image behind. */
object ErofsTrialOps {
    private const val KIB = 1024L
    private const val MKFS_ARG_INDEX = 3
    internal const val DEDUPE_FRAGMENTS: String = "dedupe,fragments"

    internal const val TIMED_SCRIPT: String = """
tool=$1; img=$2; shift 2
trap 'rm -f "${'$'}img"' EXIT
trap 'exit 143' TERM INT HUP
rm -f "${'$'}img"
start=${'$'}(date +%s.%N)
"${'$'}tool" "${'$'}@" || exit ${'$'}?
end=${'$'}(date +%s.%N)
printf '%s %s\n' "${'$'}(stat -c %s "${'$'}img")" "${'$'}(echo "${'$'}end - ${'$'}start" | bc 2>/dev/null || awk "BEGIN{print ${'$'}end-${'$'}start}")""""

    fun timedMkfs(request: ErofsTrialRequest): PureToolOperation<String> = TimedMkfs(request)

    data class TimedMkfs(val request: ErofsTrialRequest) : PureToolOperation<String> {
        private val mkfsCommand: ExecuteCommand = ExecuteCommand(
            B = request.blockSize.toString(),
            C = request.clusterKib?.let { (it * KIB).toString() },
            E = DEDUPE_FRAGMENTS.takeIf { request.dedupe },
            Z = request.compression,
            fileContexts = request.fileContexts.value,
            fsConfigFile = request.fsConfig.value,
            mountPoint = request.mountPoint,
            quiet = true,
            positionalArgs = listOf(request.outImage.value, request.sourceTree.value),
        )

        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(MKFS_ARG_INDEX to ToolId.MKFS_EROFS)

        override fun getArguments(): List<String> =
            listOf("-c", TIMED_SCRIPT, "sh", ToolId.MKFS_EROFS.logicalName, request.outImage.value) +
                mkfsCommand.getArguments()

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}
