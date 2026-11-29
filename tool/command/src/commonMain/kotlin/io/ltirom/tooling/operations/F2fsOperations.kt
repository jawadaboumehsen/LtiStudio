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

/** Result of preparing F2FS sidecars and measuring the partition tree. */
data class F2fsPreparedTree(val measure: TreeMeasure, val rootOwner: String)

/** Typed operations for preparing F2FS sidecars and reading back F2FS images under `fakeroot`. */
object F2fs {
    private const val PREPARE_FIELDS = 3
    private const val DUMP_F2FS_ARG_INDEX = 4

    internal const val PREPARE_SCRIPT: String = """
        set -e
        p="$4"
        if [ "${'$'}p" = system ]; then m=/; k='^ '; else m=/${'$'}p; k='^/ '; fi
        l=${'$'}(awk -v r="${'$'}m" '${'$'}1==r{print ${'$'}2; exit}' "$2")
        cp "$2" "$3/file_contexts"
        printf '%s %s\n' "${'$'}m${'$'}m" "${'$'}{l:-u:object_r:system_file:s0}" >> "$3/file_contexts"
        o=${'$'}(grep -m1 "${'$'}k" "$1" | awk '{print ${'$'}(NF-3)":"${'$'}(NF-2)}')
        printf '%s %s %s\n' "${'$'}(du -sb --apparent-size "$5" | cut -f1)" "${'$'}(find "$5" | wc -l)" "${'$'}{o:-0:0}"
    """

    internal const val READBACK_SCRIPT: String = """
        set -e
        rm -rf "$3"; mkdir -p "$3"
        "$1" -r -P -L -y -o "$3" "$2" >/dev/null
        find "$3" ! -type l -exec stat -c '%u %g %a %n' {} +
        find "$3" -type l -exec stat -c '%u %g L %n' {} +
        echo '#--'
        getfattr -R -h -n security.selinux --absolute-names "$3" || true
        getfattr -R -h -n security.capability -e hex --absolute-names "$3" 2>/dev/null || true
        [ "$4" = keep ] || rm -rf "$3"
    """

    fun writeSidecars(
        fsConfig: ToolPath,
        fileContexts: ToolPath,
        outDir: ToolPath,
        partition: String,
        treeDir: ToolPath,
    ): PureToolOperation<F2fsPreparedTree?> = WriteSidecars(
        fsConfig = fsConfig,
        fileContexts = fileContexts,
        outDir = outDir,
        partition = partition,
        treeDir = treeDir,
    )

    fun readback(image: ToolPath, destDir: ToolPath, keepTree: Boolean = false): PureToolOperation<String> =
        Readback(image = image, destDir = destDir, keepTree = keepTree)

    internal fun parsePrepare(output: String): F2fsPreparedTree? =
        output.trim().split(' ').takeIf { it.size == PREPARE_FIELDS }?.let {
            val measure = Ext4.parseMeasure("${it[0]} ${it[1]}") ?: return null
            F2fsPreparedTree(measure, it[2])
        }

    data class WriteSidecars(
        val fsConfig: ToolPath,
        val fileContexts: ToolPath,
        val outDir: ToolPath,
        val partition: String,
        val treeDir: ToolPath,
    ) : PureToolOperation<F2fsPreparedTree?> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(
            "-c",
            PREPARE_SCRIPT,
            "sh",
            fsConfig.value,
            fileContexts.value,
            outDir.value,
            partition,
            treeDir.value,
        )

        override fun parseResult(result: CommandExecutionResult): F2fsPreparedTree? = parsePrepare(result.stdout)
    }

    data class Readback(val image: ToolPath, val destDir: ToolPath, val keepTree: Boolean = false) :
        PureToolOperation<String> {
        override val toolName: String = "fakeroot"
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(DUMP_F2FS_ARG_INDEX to ToolId.DUMP_F2FS)

        override fun getArguments(): List<String> = listOf(
            "sh",
            "-c",
            READBACK_SCRIPT,
            "sh",
            "dump.f2fs",
            image.value,
            destDir.value,
        ) + if (keepTree) listOf("keep") else emptyList()

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}
