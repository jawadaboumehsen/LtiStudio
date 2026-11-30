package io.ltirom.tooling.client

import io.ltirom.tooling.client.wsl.WslCliExecutor
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ExecutionContext
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolCommand
import io.ltirom.tooling.core.ToolRepository
import io.ltirom.tooling.core.boundTo
import org.jetbrains.annotations.TestOnly

/**
 * Typed [ToolRepository] backed by a local [WslCliExecutor], allowing pre-daemon
 * and host-level WSL probes to run typed commands and operations without touching
 * [WslCliExecutor] directly outside `:tool`.
 */
class LocalWslToolRepository(
    private val cli: WslCliExecutor = WslCliExecutor(),
    private val defaultDistro: suspend () -> String? = { null },
    private val defaultUser: String? = null,
) : ToolRepository {
    override suspend fun <R> execute(command: ToolCommand<R>, context: ExecutionContext): R {
        val boundCommand = command.boundTo(context)
        boundCommand.validateInputArtifacts()
        val distro = defaultDistro()
            ?: error("No WSL distribution resolved for '${boundCommand.toolId.logicalName}'")
        return execute(distro, boundCommand as PureToolCommand<R>, user = defaultUser)
    }

    suspend fun <R> execute(
        distro: String,
        command: PureToolCommand<R>,
        timeoutSeconds: Long? = null,
        user: String? = defaultUser,
        binaryPath: String? = null,
    ): R = command.parseOrThrow(executeRaw(distro, command, timeoutSeconds, user, binaryPath))

    suspend fun executeRaw(
        distro: String,
        command: PureToolCommand<*>,
        timeoutSeconds: Long? = null,
        user: String? = defaultUser,
        binaryPath: String? = null,
    ): CommandExecutionResult {
        val argv = listOf(binaryPath ?: command.toolId.logicalName) + command.getArguments()
        return runCli(
            distro = distro,
            argv = argv,
            timeoutMs = command.timeoutMs,
            timeoutSecondsOverride = timeoutSeconds,
            user = user,
            stdin = command.stdinText,
        )
    }

    suspend fun <R> execute(
        distro: String,
        operation: PureToolOperation<R>,
        timeoutSeconds: Long? = null,
        user: String? = defaultUser,
        pinnedTools: Map<String, String> = emptyMap(),
    ): R = operation.parseOrThrow(executeRaw(distro, operation, timeoutSeconds, user, pinnedTools))

    suspend fun executeRaw(
        distro: String,
        operation: PureToolOperation<*>,
        timeoutSeconds: Long? = null,
        user: String? = defaultUser,
        pinnedTools: Map<String, String> = emptyMap(),
    ): CommandExecutionResult {
        val argv = listOf(operation.toolName) + operation.resolvedArguments(pinnedTools)
        return runCli(
            distro = distro,
            argv = argv,
            timeoutMs = operation.timeoutMs,
            timeoutSecondsOverride = timeoutSeconds,
            user = user,
            stdin = operation.stdinText,
        )
    }

    /** Test-only access to the underlying [WslCliExecutor] for assertion/verification doubles. */
    @TestOnly
    fun underlyingExecutor(): WslCliExecutor = cli

    private suspend fun runCli(
        distro: String,
        argv: List<String>,
        timeoutMs: Long,
        timeoutSecondsOverride: Long?,
        user: String?,
        stdin: String?,
    ): CommandExecutionResult {
        val timeoutSeconds = timeoutSecondsOverride ?: maxOf(1L, (timeoutMs + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND)
        val started = System.currentTimeMillis()
        val res = cli.run(
            distro = distro,
            command = argv,
            timeoutSeconds = timeoutSeconds,
            user = user,
            stdin = stdin,
        )
        return CommandExecutionResult(
            exitCode = res.exitCode,
            stdout = res.output,
            stderr = res.error,
            durationMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
        )
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
    }
}
