package io.ltirom.tooling.core

import io.ltirom.tooling.core.remote.RunCancelResponse
import io.ltirom.tooling.core.remote.RunHandle
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.core.remote.RunStatus
import io.ltirom.tooling.core.remote.SequencedStreamEvent
import io.ltirom.tooling.core.remote.StreamEvent
import kotlinx.coroutines.flow.Flow
import org.ide.lti.core.model.run.StepCommand

/**
 * Execution options for running a [PureToolCommand] or [PureToolOperation] through [ToolRunPort].
 */
data class CommandRunOptions(
    val workingDirectory: String? = null,
    val environment: Map<String, String> = emptyMap(),
    val timeoutMs: Long? = null,
    val purpose: RunPurpose = RunPurpose.WORKSPACE,
    val pinnedTools: Map<String, String> = emptyMap(),
    val executablePath: String? = null,
)

/**
 * Port for executing remote typed commands, typed operations, pipeline [StepCommand]s,
 * streaming output, and managing durable server runs without building transport payloads
 * outside `:tool`.
 */
interface ToolRunPort {
    suspend fun <R> execute(command: PureToolCommand<R>, options: CommandRunOptions = CommandRunOptions()): R

    suspend fun <R> execute(operation: PureToolOperation<R>, options: CommandRunOptions = CommandRunOptions()): R

    suspend fun executeRaw(
        command: PureToolCommand<*>,
        options: CommandRunOptions = CommandRunOptions(),
    ): CommandExecutionResult

    suspend fun executeRaw(
        operation: PureToolOperation<*>,
        options: CommandRunOptions = CommandRunOptions(),
    ): CommandExecutionResult

    suspend fun executeStep(
        step: StepCommand,
        environment: Map<String, String> = emptyMap(),
        purpose: RunPurpose = RunPurpose.WORKSPACE,
    ): CommandExecutionResult

    fun stream(command: PureToolCommand<*>, options: CommandRunOptions = CommandRunOptions()): Flow<StreamEvent>

    fun stream(operation: PureToolOperation<*>, options: CommandRunOptions = CommandRunOptions()): Flow<StreamEvent>

    suspend fun cancelExecution(executionId: String, signal: String = "SIGTERM"): Boolean = false

    suspend fun startRun(
        step: StepCommand,
        idempotencyKey: String,
        workspaceLock: String? = null,
        environment: Map<String, String> = emptyMap(),
        purpose: RunPurpose = RunPurpose.WORKSPACE,
    ): RunHandle

    suspend fun startRun(
        command: PureToolCommand<*>,
        idempotencyKey: String,
        workspaceLock: String? = null,
        options: CommandRunOptions = CommandRunOptions(),
    ): RunHandle

    suspend fun startRun(
        operation: PureToolOperation<*>,
        idempotencyKey: String,
        workspaceLock: String? = null,
        options: CommandRunOptions = CommandRunOptions(),
    ): RunHandle

    fun attachRun(runId: String, fromSeq: Long = 1L): Flow<SequencedStreamEvent>

    suspend fun getRun(runId: String): RunStatus?

    suspend fun listRuns(workspaceLock: String? = null): List<RunStatus>

    suspend fun cancelRun(runId: String, signal: String = "SIGTERM"): RunCancelResponse?
}
