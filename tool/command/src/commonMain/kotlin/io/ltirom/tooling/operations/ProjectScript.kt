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

/**
 * Typed operations for user-authored project scripts (`scripts/<name>.sh`): the one allowed
 * arbitrary shell execution outside `:tool`.
 */
object ProjectScript {
    fun check(path: ToolPath): PureToolOperation<Unit> = Check(path)

    fun run(path: ToolPath, args: List<String> = emptyList()): PureToolOperation<Unit> =
        Run(path = path, scriptArgs = args)

    data class Check(val path: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-n", path.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class Run(val path: ToolPath, val scriptArgs: List<String> = emptyList()) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(path.value) + scriptArgs

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
