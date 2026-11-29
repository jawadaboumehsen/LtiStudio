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
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Logical dynamic partition entry parsed from an fstab or device-tree mount table. */
data class MountEntry(val source: String, val mountPoint: String, val type: String)

/** Mount entry extracted from a device-tree `fstab` node (`dtb` or `dtbo`). */
data class DeviceTreeMountEntry(
    val source: String,
    val mountPoint: String,
    val device: String,
    val type: String,
    val mountFlags: String,
    val fsMgrFlags: String,
    val disabled: Boolean,
)

/** Parsed result of [Mounts.table], covering active logical mounts and device-tree fstab state. */
data class MountTableScan(
    val entries: List<MountEntry>,
    val deviceTreeMounts: List<DeviceTreeMountEntry>,
    val deviceTreeInUse: Boolean,
    val rawOutput: String,
)

/** Typed operations for inspecting in-tree, ramdisk, and device-tree mount tables. */
object Mounts {
    private const val MOUNT_POINT = 1
    private const val TYPE = 2
    private const val MOUNT_FLAGS = 3
    private const val FS_MGR_FLAGS = 4
    private const val UNPACK_ARG_INDEX = 4
    private const val DTBO_ARG_INDEX = 5
    private val TOKEN = Regex("""\S+""")

    internal const val SCRIPT: String = """
        w="$1"; u="$2"; m="${'$'}{3:-}"
        for f in "${'$'}w"/work/vendor/etc/fstab.* "${'$'}w"/work/odm/etc/fstab.*; do
          [ -f "${'$'}f" ] && sed "s#^#${'$'}{f#"${'$'}w"/}\t#" "${'$'}f"
        done
        t=${'$'}(mktemp -d); trap 'rm -rf "${'$'}t"' EXIT
        # The fstab nodes of a device tree as fstab lines: <dev> /<name> <type> <mnt_flags> <fsmgr_flags>.
        dtfstab() {
          dtc -q -I dtb -O dts "$1" 2>/dev/null | awk -v src="$2" '
            /\{[ \t]*$/ { line = $0; sub(/[ \t]*\{[ \t]*$/, "", line); n = split(line, w, /[ \t]+/)
              d++; path[d] = w[n]; if (path[d - 1] == "fstab") { cur = w[n]; split("", p) } next }
            /^[ \t]*\};/ { if (cur != "" && path[d - 1] == "fstab" && path[d] == cur) {
                printf "%s\t%s%s /%s %s %s %s\n", src, (p["status"] == "disabled" ? "#" : ""),
                  (p["dev"] != "" ? p["dev"] : "none"), cur, p["type"],
                  (p["mnt_flags"] != "" ? p["mnt_flags"] : "defaults"),
                  (p["fsmgr_flags"] != "" ? p["fsmgr_flags"] : "defaults"); cur = "" }
              d--; next }
            cur != "" && /=/ { k = $1; v = $0; sub(/^[^=]*=[ \t]*/, "", v); sub(/;[ \t]*$/, "", v); gsub(/"/, "", v)
              p[k] = v }'
        }
        for img in "${'$'}w"/work/kernel/*.img; do
          [ -f "${'$'}img" ] || continue
          n=${'$'}(basename "${'$'}img"); mkdir -p "${'$'}t/${'$'}n/r"
          if [ "${'$'}n" = dtbo.img ]; then
            [ -n "${'$'}m" ] || continue
            mkdir -p "${'$'}t/dtbo" && ( cd "${'$'}t/dtbo" && "${'$'}m" dump "${'$'}img" -b dt >/dev/null 2>&1 ) || continue
            for o in "${'$'}t"/dtbo/dt.*; do [ -f "${'$'}o" ] && dtfstab "${'$'}o" "dtbo.img:${'$'}(basename "${'$'}o")"; done
            continue
          fi
          "${'$'}u" --boot_img "${'$'}img" --out "${'$'}t/${'$'}n/u" >/dev/null 2>&1 || continue
          [ -s "${'$'}t/${'$'}n/u/dtb" ] && dtfstab "${'$'}t/${'$'}n/u/dtb" "${'$'}n:dtb"
          for rd in "${'$'}t/${'$'}n/u"/ramdisk "${'$'}t/${'$'}n/u"/vendor_ramdisk*; do
            [ -s "${'$'}rd" ] || continue
            ( cd "${'$'}t/${'$'}n/r" && { lz4 -dc "${'$'}rd" 2>/dev/null || zstd -dc "${'$'}rd" 2>/dev/null ||
              gzip -dc "${'$'}rd" 2>/dev/null || cat "${'$'}rd"; } | cpio -idmu --quiet 2>/dev/null ) || true
          done
          find "${'$'}t/${'$'}n/r" -type f -name 'fstab.*' | while read -r f; do
            sed "s#^#${'$'}n:${'$'}{f#"${'$'}t/${'$'}n/r/"}\t#" "${'$'}f"
          done
        done
    """

    fun table(workspaceRoot: ToolPath): PureToolOperation<MountTableScan> = Table(workspaceRoot)

    internal fun parse(output: String): MountTableScan {
        val rows = rows(output)
        val ramdisk = ramdiskHasMounts(rows)
        val entries = rows.filter { !(ramdisk && isDeviceTree(it.source)) }.mapNotNull { row ->
            val tokens = row.tokens
            val logical = tokens.getOrNull(FS_MGR_FLAGS)?.split(',')?.contains("logical") == true &&
                !tokens.first().startsWith("#")
            if (logical) MountEntry(row.source, tokens[MOUNT_POINT], tokens[TYPE]) else null
        }
        val dtMounts = rows.filter { isDeviceTree(it.source) && it.tokens.size > FS_MGR_FLAGS }.map { row ->
            val t = row.tokens
            DeviceTreeMountEntry(
                source = row.source,
                mountPoint = t[MOUNT_POINT],
                device = t[0].removePrefix("#"),
                type = t[TYPE],
                mountFlags = t[MOUNT_FLAGS],
                fsMgrFlags = t[FS_MGR_FLAGS],
                disabled = t[0].startsWith("#"),
            )
        }
        return MountTableScan(
            entries = entries,
            deviceTreeMounts = dtMounts,
            deviceTreeInUse = dtMounts.any { !it.disabled } && !ramdisk,
            rawOutput = output,
        )
    }

    private data class Row(val source: String, val tokens: List<String>)

    private fun rows(output: String): List<Row> = output.lines().mapNotNull { row ->
        val source = row.substringBefore('\t', "").ifEmpty { return@mapNotNull null }
        TOKEN.findAll(row.substringAfter('\t')).map { it.value }.toList().takeIf { it.isNotEmpty() }
            ?.let { Row(source, it) }
    }

    private fun isDeviceTree(source: String): Boolean = source.endsWith(":dtb") || source.contains(":dt.")

    private fun ramdiskHasMounts(rows: List<Row>): Boolean = rows.any {
        !it.source.startsWith("work/") && !isDeviceTree(it.source) && it.tokens.size > FS_MGR_FLAGS &&
            !it.tokens.first().startsWith("#")
    }

    data class Table(val workspaceRoot: ToolPath) : PureToolOperation<MountTableScan> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(
            UNPACK_ARG_INDEX to ToolId.UNPACK_BOOTIMG,
            DTBO_ARG_INDEX to ToolId.MKDTBOIMG,
        )

        override fun getArguments(): List<String> =
            listOf("-c", SCRIPT, "sh", workspaceRoot.value, "unpack_bootimg", "mkdtboimg")

        override fun parseResult(result: CommandExecutionResult): MountTableScan = parse(result.stdout)
    }
}
