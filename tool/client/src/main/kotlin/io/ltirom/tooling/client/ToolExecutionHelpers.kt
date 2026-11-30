package io.ltirom.tooling.client

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolExitException
import io.ltirom.tooling.core.ToolOperationExitException

internal fun PureToolOperation<*>.resolvedArguments(pinnedTools: Map<String, String>): List<String> {
    val baseArgs = getArguments()
    if (pinnedToolArguments.isEmpty() || pinnedTools.isEmpty()) return baseArgs
    return baseArgs.mapIndexed { idx, arg ->
        val tool = pinnedToolArguments[idx]
        if (tool != null) pinnedTools[tool.logicalName] ?: arg else arg
    }
}

internal fun <R> PureToolCommand<R>.parseOrThrow(result: CommandExecutionResult): R {
    if (result.exitCode !in acceptedExitCodes) {
        throw ToolExitException(
            toolId = toolId,
            exitCode = result.exitCode,
            stdout = result.stdout,
            stderr = result.stderr,
            message = "Command '${toolId.logicalName}' exited with code ${result.exitCode}: " +
                result.stderr.ifBlank { result.stdout },
        )
    }
    return parseResult(result)
}

internal fun <R> PureToolOperation<R>.parseOrThrow(result: CommandExecutionResult): R {
    if (result.exitCode !in acceptedExitCodes) {
        throw ToolOperationExitException(
            operationTool = toolName,
            exitCode = result.exitCode,
            stdout = result.stdout,
            stderr = result.stderr,
        )
    }
    return parseResult(result)
}
