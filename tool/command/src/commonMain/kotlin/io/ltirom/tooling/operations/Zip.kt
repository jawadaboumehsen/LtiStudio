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

/** Typed operations for deterministic zip staging preparation. */
object Zip {
    internal const val NORMALIZE_TIMESTAMPS_SCRIPT: String =
        "find \"\$1\" -exec touch -h -d \"@\$2\" {} +"

    fun normalizeTimestamps(stageDir: ToolPath, epochSeconds: String): PureToolOperation<Unit> =
        NormalizeTimestamps(stageDir = stageDir, epochSeconds = epochSeconds)

    data class NormalizeTimestamps(val stageDir: ToolPath, val epochSeconds: String) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", NORMALIZE_TIMESTAMPS_SCRIPT, "sh", stageDir.value, epochSeconds)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
