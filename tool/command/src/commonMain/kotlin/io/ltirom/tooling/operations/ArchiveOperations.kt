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
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Supported stream decompressor binaries redirected to an output file by [Archive.decompress]. */
enum class ArchiveStreamTool(val toolId: ToolId) {
    GZIP(ToolId.GZIP),
    XZ(ToolId.XZ),
    LZ4(ToolId.LZ4),
    BZIP2(ToolId.BZIP2),
    ZSTD(ToolId.ZSTD),
    BROTLI(ToolId.BROTLI),
}

/** Typed operation for single-stream decompression (`<tool> -dc "$1" > "$2"`). */
object Archive {
    fun decompress(tool: ArchiveStreamTool, archivePath: ToolPath, destFile: ToolPath): PureToolOperation<Unit> =
        Decompress(tool = tool, archivePath = archivePath, destFile = destFile)

    internal fun scriptFor(tool: ArchiveStreamTool): String = "${tool.toolId.logicalName} -dc \"\$1\" > \"\$2\""

    data class Decompress(val tool: ArchiveStreamTool, val archivePath: ToolPath, val destFile: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", scriptFor(tool), "sh", archivePath.value, destFile.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
