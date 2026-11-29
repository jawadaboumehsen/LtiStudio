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

import org.ide.lti.core.model.run.StepCommand

private const val DEFAULT_OPERATION_TIMEOUT_MS = 900_000L

/**
 * Pure multiplatform contract for an internal shell operation with typed inputs, fixed script text,
 * and a typed output parser.
 */
interface PureToolOperation<out R> {
    val toolName: String get() = "sh"
    val risk: ToolRisk

    fun getArguments(): List<String>

    val stdinMode: StdinMode get() = StdinMode.EMPTY
    val stdoutMode: StdoutMode get() = StdoutMode.CAPTURE_TEXT
    val stderrMode: StdoutMode get() = StdoutMode.CAPTURE_TEXT
    val stdinText: String? get() = null
    val timeoutMs: Long get() = DEFAULT_OPERATION_TIMEOUT_MS
    val acceptedExitCodes: Set<Int> get() = setOf(0)

    /** Argument indices in [getArguments] naming catalog tools eligible for tool-layer pinning. */
    val pinnedToolArguments: Map<Int, ToolId> get() = emptyMap()

    fun parseResult(result: CommandExecutionResult): R
}

private fun PureToolOperation<*>.buildOperationStepCommand(
    workingDir: String?,
    timeout: Long,
    exclusive: Boolean,
    pinnedTools: Map<String, String>,
): StepCommand {
    require(stdinMode == StdinMode.EMPTY && stdinText == null) {
        "$toolName reads stdin, which a pipeline step cannot pass"
    }
    val baseArgs = getArguments()
    val resolvedArgs = if (pinnedToolArguments.isEmpty() || pinnedTools.isEmpty()) {
        baseArgs
    } else {
        baseArgs.mapIndexed { idx, arg ->
            val tool = pinnedToolArguments[idx]
            if (tool != null) pinnedTools[tool.logicalName] ?: arg else arg
        }
    }
    return StepCommand(
        toolId = toolName,
        args = resolvedArgs,
        workingDir = workingDir,
        timeoutMs = timeout,
        exclusive = exclusive,
    )
}

/**
 * Converts this typed operation into a pipeline [StepCommand].
 *
 * Refuses piped stdin or non-zero [PureToolOperation.acceptedExitCodes], matching [PureToolCommand.toStep].
 */
fun PureToolOperation<*>.toStep(
    workingDir: String? = null,
    timeout: Long = 0L,
    exclusive: Boolean = true,
    pinnedTools: Map<String, String> = emptyMap(),
): StepCommand {
    require(acceptedExitCodes == setOf(0)) {
        "$toolName accepts exit codes $acceptedExitCodes; a pipeline step succeeds only on 0"
    }
    return buildOperationStepCommand(workingDir, timeout, exclusive, pinnedTools)
}

/**
 * Converts a checking operation (whose [PureToolOperation.acceptedExitCodes] include non-zero codes
 * such as `1`) into a [PipelineCheckStep] without loosening [toStep].
 */
fun PureToolOperation<*>.toCheckStep(
    workingDir: String? = null,
    timeout: Long = 0L,
    exclusive: Boolean = true,
    pinnedTools: Map<String, String> = emptyMap(),
): PipelineCheckStep = PipelineCheckStep(
    command = buildOperationStepCommand(workingDir, timeout, exclusive, pinnedTools),
    acceptedExitCodes = acceptedExitCodes,
)
