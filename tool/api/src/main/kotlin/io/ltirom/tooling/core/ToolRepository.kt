package io.ltirom.tooling.core

interface ToolRepository {
    suspend fun <R> execute(
        command: ToolCommand<R>,
        context: ExecutionContext
    ): R

    suspend fun <R> execute(
        command: PureToolCommand<R>,
        context: ExecutionContext
    ): R = execute(command.asToolCommand(), context)
}
