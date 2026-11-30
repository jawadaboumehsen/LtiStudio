package io.ltirom.tooling.client

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunCancelResponse
import io.ltirom.tooling.core.remote.RunHandle
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.core.remote.RunStatus
import io.ltirom.tooling.core.remote.SequencedStreamEvent
import io.ltirom.tooling.core.remote.StartRunRequest
import io.ltirom.tooling.core.remote.StreamEvent
import io.ltirom.tooling.core.remote.ToolExecutionRequest
import kotlinx.coroutines.flow.Flow
import org.ide.lti.core.model.run.StepCommand

/**
 * Default [ToolRunPort] backed by [RemoteTransportPort], keeping `ToolExecutionRequest`
 * and `StartRunRequest` construction inside `:tool:client`.
 */
class RemoteToolRunAdapter(
    private val transport: RemoteTransportPort,
) : ToolRunPort {
    override suspend fun <R> execute(command: PureToolCommand<R>, options: CommandRunOptions): R =
        command.parseOrThrow(executeRaw(command, options))

    override suspend fun <R> execute(operation: PureToolOperation<R>, options: CommandRunOptions): R =
        operation.parseOrThrow(executeRaw(operation, options))

    override suspend fun executeRaw(
        command: PureToolCommand<*>,
        options: CommandRunOptions,
    ): CommandExecutionResult = executeRequest(command.toExecutionRequest(options, streamOutput = false))

    override suspend fun executeRaw(
        operation: PureToolOperation<*>,
        options: CommandRunOptions,
    ): CommandExecutionResult = executeRequest(operation.toExecutionRequest(options, streamOutput = false))

    override suspend fun executeStep(
        step: StepCommand,
        environment: Map<String, String>,
        purpose: RunPurpose,
    ): CommandExecutionResult = executeRequest(
        step.toExecutionRequest(environment = environment, purpose = purpose, streamOutput = false),
    )

    override fun stream(command: PureToolCommand<*>, options: CommandRunOptions): Flow<StreamEvent> =
        transport.stream(command.toExecutionRequest(options, streamOutput = true))

    override fun stream(operation: PureToolOperation<*>, options: CommandRunOptions): Flow<StreamEvent> =
        transport.stream(operation.toExecutionRequest(options, streamOutput = true))

    override suspend fun cancelExecution(executionId: String, signal: String): Boolean =
        transport.cancel(executionId, signal)

    override suspend fun startRun(
        step: StepCommand,
        idempotencyKey: String,
        workspaceLock: String?,
        environment: Map<String, String>,
        purpose: RunPurpose,
    ): RunHandle = transport.startRun(
        StartRunRequest(
            request = step.toExecutionRequest(environment = environment, purpose = purpose, streamOutput = true),
            idempotencyKey = idempotencyKey,
            workspaceLock = workspaceLock,
            purpose = purpose,
        ),
    )

    override suspend fun startRun(
        command: PureToolCommand<*>,
        idempotencyKey: String,
        workspaceLock: String?,
        options: CommandRunOptions,
    ): RunHandle = transport.startRun(
        StartRunRequest(
            request = command.toExecutionRequest(options, streamOutput = true),
            idempotencyKey = idempotencyKey,
            workspaceLock = workspaceLock,
            purpose = options.purpose,
        ),
    )

    override suspend fun startRun(
        operation: PureToolOperation<*>,
        idempotencyKey: String,
        workspaceLock: String?,
        options: CommandRunOptions,
    ): RunHandle = transport.startRun(
        StartRunRequest(
            request = operation.toExecutionRequest(options, streamOutput = true),
            idempotencyKey = idempotencyKey,
            workspaceLock = workspaceLock,
            purpose = options.purpose,
        ),
    )

    override fun attachRun(runId: String, fromSeq: Long): Flow<SequencedStreamEvent> =
        transport.attachRun(runId, fromSeq)

    override suspend fun getRun(runId: String): RunStatus? = transport.getRun(runId)

    override suspend fun listRuns(workspaceLock: String?): List<RunStatus> = transport.listRuns(workspaceLock)

    override suspend fun cancelRun(runId: String, signal: String): RunCancelResponse? =
        transport.cancelRun(runId, signal)

    private suspend fun executeRequest(request: ToolExecutionRequest): CommandExecutionResult {
        val resp = transport.execute(request)
        return CommandExecutionResult(
            exitCode = resp.exitCode,
            stdout = resp.stdout,
            stderr = resp.stderr,
            durationMs = resp.durationMs,
        )
    }

    private fun PureToolCommand<*>.toExecutionRequest(
        options: CommandRunOptions,
        streamOutput: Boolean,
    ): ToolExecutionRequest = ToolExecutionRequest(
        toolId = options.executablePath ?: toolId.logicalName,
        arguments = getArguments(),
        workingDirectory = options.workingDirectory,
        environment = options.environment,
        stdinText = stdinText,
        timeoutMs = options.timeoutMs ?: timeoutMs,
        acceptedExitCodes = acceptedExitCodes,
        streamOutput = streamOutput,
        purpose = options.purpose,
    )

    private fun PureToolOperation<*>.toExecutionRequest(
        options: CommandRunOptions,
        streamOutput: Boolean,
    ): ToolExecutionRequest = ToolExecutionRequest(
        toolId = options.executablePath ?: toolName,
        arguments = resolvedArguments(options.pinnedTools),
        workingDirectory = options.workingDirectory,
        environment = options.environment,
        stdinText = stdinText,
        timeoutMs = options.timeoutMs ?: timeoutMs,
        acceptedExitCodes = acceptedExitCodes,
        streamOutput = streamOutput,
        purpose = options.purpose,
    )

    private fun StepCommand.toExecutionRequest(
        environment: Map<String, String>,
        purpose: RunPurpose,
        streamOutput: Boolean,
    ): ToolExecutionRequest = ToolExecutionRequest(
        toolId = toolId,
        arguments = args,
        workingDirectory = workingDir,
        environment = environment,
        timeoutMs = timeoutMs,
        streamOutput = streamOutput,
        purpose = purpose,
    )
}
