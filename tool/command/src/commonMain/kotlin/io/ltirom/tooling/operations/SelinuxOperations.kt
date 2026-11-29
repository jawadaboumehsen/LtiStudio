/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Parsed SELinux contexts and Linux file capabilities captured by [Selinux.labelDump]. */
data class SelinuxDump(val labels: Map<String, String>, val capabilities: Map<String, String>, val rawOutput: String)

/** Typed operation for reading `security.selinux` and `security.capability` extended attributes. */
object Selinux {
    private const val HEX_RADIX = 16
    private const val OCTAL_RADIX = 8
    private const val BITS_PER_BYTE = 8
    private const val HIGH_WORD_SHIFT = 32
    private const val CAP_V1_BYTES = 12
    private const val CAP_V2_BYTES = 20
    private const val CAP_LOW_PERMITTED = 4
    private const val CAP_HIGH_PERMITTED = 12

    internal const val LABEL_DUMP_SCRIPT: String =
        "getfattr -R -h -n security.selinux --absolute-names \"\$1\" || exit; " +
            "getfattr -R -h -n security.capability -e hex --absolute-names \"\$1\" 2>/dev/null; exit 0"

    fun labelDump(dir: ToolPath): PureToolOperation<SelinuxDump> = LabelDump(dir)

    internal fun parseDump(raw: String): SelinuxDump = SelinuxDump(
        labels = parseGetfattr(raw),
        capabilities = parseCapabilities(raw),
        rawOutput = raw,
    )

    internal fun parseGetfattr(dump: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var currentPath: String? = null
        dump.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("# file: ") -> currentPath = decodeOctalPath(line.removePrefix("# file: "))

                line.startsWith("security.selinux=") -> currentPath?.let { path ->
                    result[path] = line.substringAfter('=').trim().trim('"')
                }
            }
        }
        return result
    }

    internal fun parseCapabilities(dump: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var currentPath: String? = null
        dump.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("# file: ") -> currentPath = decodeOctalPath(line.removePrefix("# file: "))

                line.startsWith("security.capability=0x") -> currentPath?.let { path ->
                    capabilityMask(line.substringAfter("=0x"))?.let { result[path] = "0x" + it.toString(HEX_RADIX) }
                }
            }
        }
        return result
    }

    private fun capabilityMask(hex: String): Long? {
        val bytes = hex.chunked(2).mapNotNull { it.toIntOrNull(HEX_RADIX) }
        if (bytes.size < CAP_V1_BYTES) return null
        fun word(at: Int): Long = (0..<4).fold(0L) { acc, i ->
            acc or (bytes[at + i].toLong() shl (BITS_PER_BYTE * i))
        }
        val high = if (bytes.size >= CAP_V2_BYTES) word(CAP_HIGH_PERMITTED) else 0L
        return (high shl HIGH_WORD_SHIFT) or word(CAP_LOW_PERMITTED)
    }

    private fun decodeOctalPath(printed: String): String {
        if ('\\' !in printed) return printed
        val bytes = ArrayList<Byte>(printed.length)
        var i = 0
        while (i < printed.length) {
            val end = minOf(i + 4, printed.length)
            val octal = if (i + 1 <= end) printed.substring(i + 1, end) else ""
            if (printed[i] == '\\' && octal.length == 3 && octal.all { it in '0'..'7' }) {
                bytes.add(octal.toInt(OCTAL_RADIX).toByte())
                i += 4
            } else {
                for (b in printed.substring(i, i + 1).encodeToByteArray()) {
                    bytes.add(b)
                }
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    data class LabelDump(val dir: ToolPath) : PureToolOperation<SelinuxDump> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LABEL_DUMP_SCRIPT, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult): SelinuxDump = parseDump(result.stdout)
    }
}
