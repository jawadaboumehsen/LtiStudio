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
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Apparent byte size and entry count of a partition tree directory. */
data class TreeMeasure(val bytes: Long, val entries: Long) {
    val inodes: Long get() = entries + SPARE_INODES

    private companion object {
        const val SPARE_INODES = 64
    }
}

/** Typed operations for measuring partition trees and preparing ext4 image sidecars. */
object Ext4 {
    internal const val MEASURE_SCRIPT: String =
        "printf '%s %s\\n' \"\$(du -sb --apparent-size \"\$1\" | cut -f1)\" \"\$(find \"\$1\" | wc -l)\""

    internal const val SIDECARS_SCRIPT: String = """
        set -e
        p="$4"
        cp "$1" "$3/fs_config"; cp "$2" "$3/file_contexts"
        if [ "${'$'}p" = system ]; then r=/; lf='/lost\+found'; k=lost+found; else r=/${'$'}p; lf="/${'$'}p/lost\\+found"; k=${'$'}p/lost+found; fi
        l=${'$'}(awk -v r="${'$'}r" '${'$'}1==r{print ${'$'}2; exit}' "$3/file_contexts")
        printf '%s %s\n' "${'$'}lf" "${'$'}{l:-u:object_r:system_file:s0}" >> "$3/file_contexts"
        printf '%s 0 0 700 capabilities=0x0\n' "${'$'}k" >> "$3/fs_config"
    """

    fun measureTree(treeDir: ToolPath): PureToolOperation<TreeMeasure?> = MeasureTree(treeDir)

    fun writeSidecars(
        fsConfig: ToolPath,
        fileContexts: ToolPath,
        outDir: ToolPath,
        partition: String,
    ): PureToolOperation<Unit> = WriteSidecars(
        fsConfig = fsConfig,
        fileContexts = fileContexts,
        outDir = outDir,
        partition = partition,
    )

    internal fun parseMeasure(output: String): TreeMeasure? = output.trim().split(' ').takeIf { it.size == 2 }?.let {
        val bytes = it[0].toLongOrNull() ?: return null
        val entries = it[1].toLongOrNull() ?: return null
        TreeMeasure(bytes, entries)
    }

    data class MeasureTree(val treeDir: ToolPath) : PureToolOperation<TreeMeasure?> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", MEASURE_SCRIPT, "sh", treeDir.value)

        override fun parseResult(result: CommandExecutionResult): TreeMeasure? = parseMeasure(result.stdout)
    }

    data class WriteSidecars(
        val fsConfig: ToolPath,
        val fileContexts: ToolPath,
        val outDir: ToolPath,
        val partition: String,
    ) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(
            "-c",
            SIDECARS_SCRIPT,
            "sh",
            fsConfig.value,
            fileContexts.value,
            outDir.value,
            partition,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
