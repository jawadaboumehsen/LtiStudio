/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.core

/** Stable transfer telemetry extracted from adb push/pull diagnostics. */
data class AdbTransferProgress(
    val percent: Int?,
    val transferredBytes: Long?,
    val totalBytes: Long?,
    val rawLines: List<String>,
)

object AdbTransferProgressParser : ToolOutputParser<AdbTransferProgress> {
    private val percentPattern = Regex("(?<!\\d)(\\d{1,3})%")
    private val bytesPattern = Regex("(?i)(\\d+)\\s+bytes")

    override fun parse(stdout: String, stderr: String): AdbTransferProgress {
        val separator = if (stdout.isNotEmpty() && stderr.isNotEmpty()) "\n" else ""
        val lines = (stdout + separator + stderr)
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()
        val percentages = lines.mapNotNull { percentPattern.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        require(percentages.all { it in 0..MAX_PERCENT }) { "adb transfer percentage is outside 0..100" }
        require(percentages.zipWithNext().all { (left, right) -> right >= left }) {
            "adb transfer percentage regressed"
        }
        val bytes = lines.mapNotNull { bytesPattern.find(it)?.groupValues?.get(1)?.toLongOrNull() }
        return AdbTransferProgress(
            percent = percentages.lastOrNull(),
            transferredBytes = bytes.lastOrNull(),
            totalBytes = null,
            rawLines = lines,
        )
    }

    private const val MAX_PERCENT = 100
}
