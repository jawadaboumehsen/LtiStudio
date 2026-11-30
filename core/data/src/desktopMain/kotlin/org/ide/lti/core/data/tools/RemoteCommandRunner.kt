/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.tools

import io.ltirom.tooling.client.RemoteToolRunAdapter
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.RemoteCancellationUnconfirmedException
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunHandle
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.core.remote.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.tools.ToolError
import org.ide.lti.core.domain.tools.ToolErrorException
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

enum class CommandCategory(val defaultTimeoutSeconds: Long) {
    SHORT(60L),
    NETWORK(1200L),
    BUILD(3600L),
    GRADLE(1800L),
}

/**
 * Single class used by KotlinToolStoreAdapter and KotlinRecipeRunner to execute commands
 * through [ToolRunPort] with categorized timeouts, streaming, cancellation, and network retries.
 */
@Suppress("TooManyFunctions")
class RemoteCommandRunner(
    transport: RemoteTransportPort,
    private val networkBackoffMs: List<Long> = listOf(1000L, 2000L, 4000L),
    private val toolRun: ToolRunPort = RemoteToolRunAdapter(transport),
) {
    private val activeExecutions = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun execute(
        command: PureToolCommand<*>,
        category: CommandCategory = CommandCategory.SHORT,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        executablePath: String? = null,
    ): Result<CommandExecutionResult> = executeInternal(category, timeoutSeconds) { effectiveTimeout ->
        val options = CommandRunOptions(
            workingDirectory = effectiveCwd(cwd),
            environment = env,
            executablePath = executablePath,
            timeoutMs = effectiveTimeout * 1000L,
            purpose = RunPurpose.WORKSPACE,
        )
        toolRun.executeRaw(command, options)
    }

    suspend fun execute(
        operation: PureToolOperation<*>,
        category: CommandCategory = CommandCategory.SHORT,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
    ): Result<CommandExecutionResult> = executeInternal(category, timeoutSeconds) { effectiveTimeout ->
        val options = CommandRunOptions(
            workingDirectory = effectiveCwd(cwd),
            environment = env,
            timeoutMs = effectiveTimeout * 1000L,
            purpose = RunPurpose.WORKSPACE,
        )
        toolRun.executeRaw(operation, options)
    }

    @Suppress("ReturnCount")
    private suspend fun executeInternal(
        category: CommandCategory,
        timeoutSeconds: Long,
        invoke: suspend (timeoutSeconds: Long) -> CommandExecutionResult,
    ): Result<CommandExecutionResult> {
        val maxAttempts = if (category == CommandCategory.NETWORK) 3 else 1
        var lastResponse: CommandExecutionResult? = null
        var lastError: Throwable? = null

        for (attempt in 0..<maxAttempts) {
            try {
                val resp =
                    withContext(Dispatchers.IO) {
                        withTimeout(timeoutSeconds.seconds + 15.seconds) {
                            invoke(timeoutSeconds)
                        }
                    }
                if (resp.exitCode == 0) {
                    return Result.success(resp)
                }
                lastResponse = resp
                if (category != CommandCategory.NETWORK) {
                    return Result.success(resp)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
                if (category != CommandCategory.NETWORK) {
                    return Result.failure(t)
                }
            }

            if (category == CommandCategory.NETWORK && attempt < maxAttempts - 1) {
                val backoff = networkBackoffMs.getOrElse(attempt) { 1000L }
                delay(backoff.milliseconds)
            }
        }

        val errorMsg =
            lastError?.message ?: lastResponse?.stderr ?: "Network command failed after $maxAttempts attempts"
        return Result.failure(ToolErrorException(ToolError.Network(errorMsg)))
    }

    companion object {
        /** Compiler command lines (erofs-utils forces CMAKE_VERBOSE_MAKEFILE) run to kilobytes each. */
        const val MAX_LOG_LINE_CHARS: Int = 1000

        /** The service ends a run that hit its time limit with a summary containing this. */
        const val TIMED_OUT_MARKER: String = "timed out"

        private const val STOP_CONFIRM_MS = 6_000L
        private const val STOP_POLL_MS = 100L
        private val FINISHED_STATES =
            setOf(
                io.ltirom.tooling.core.remote.RunStatusValue.COMPLETED,
                io.ltirom.tooling.core.remote.RunStatusValue.FAILED,
                io.ltirom.tooling.core.remote.RunStatusValue.CANCELLED,
                io.ltirom.tooling.core.remote.RunStatusValue.INTERRUPTED,
            )
        private const val START_ATTEMPTS = 3
        private const val START_RETRY_DELAY_MS = 2_000L

        private const val NO_RESULT = "the run ended without a result (was the build service restarted?)"

        fun isTimeout(summary: String?): Boolean = summary?.contains(TIMED_OUT_MARKER) == true

        const val DEFAULT_MAX_OUTPUT_CHARS: Int = 512 * 1024
        const val MAX_DIAGNOSTIC_CHARS: Int = 64 * 1024
    }

    suspend fun streamCollect(
        command: PureToolCommand<*>,
        category: CommandCategory = CommandCategory.SHORT,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        maxOutputChars: Int = DEFAULT_MAX_OUTPUT_CHARS,
    ): Result<String> = streamCollectInternal(category, maxOutputChars) { onFinished, onSummary ->
        stream(
            command = command,
            category = category,
            timeoutSeconds = timeoutSeconds,
            cwd = cwd,
            env = env,
            onFinished = onFinished,
            onSummary = onSummary,
            raw = true,
        )
    }

    suspend fun streamCollect(
        operation: PureToolOperation<*>,
        category: CommandCategory = CommandCategory.SHORT,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        maxOutputChars: Int = DEFAULT_MAX_OUTPUT_CHARS,
    ): Result<String> = streamCollectInternal(category, maxOutputChars) { onFinished, onSummary ->
        stream(
            operation = operation,
            category = category,
            timeoutSeconds = timeoutSeconds,
            cwd = cwd,
            env = env,
            onFinished = onFinished,
            onSummary = onSummary,
            raw = true,
        )
    }

    @Suppress("ReturnCount")
    private suspend fun streamCollectInternal(
        category: CommandCategory,
        maxOutputChars: Int,
        openStream: (onFinished: (Int) -> Unit, onSummary: (String?) -> Unit) -> Flow<String>,
    ): Result<String> {
        val maxAttempts = if (category == CommandCategory.NETWORK) 3 else 1
        var lastError: Throwable? = null
        var lastExitCode = -1

        for (attempt in 0..<maxAttempts) {
            try {
                val outputBuffer = StringBuilder()
                var cut = false
                val diagnosticTail = StringBuilder()
                var exitCode = -1
                var summary: String? = null
                openStream({ exitCode = it }, { summary = it }).collect { chunk ->
                    val line = if (chunk.endsWith("\n")) chunk else "$chunk\n"
                    if (outputBuffer.length + line.length <= maxOutputChars) outputBuffer.append(line) else cut = true
                    diagnosticTail.append(line)
                    if (diagnosticTail.length > MAX_DIAGNOSTIC_CHARS * 2) {
                        diagnosticTail.delete(0, diagnosticTail.length - MAX_DIAGNOSTIC_CHARS)
                    }
                }

                if (exitCode == 0) {
                    // A caller parses this output: part of it would be read as all of it.
                    return if (cut) {
                        Result.failure(
                            IllegalStateException("The command printed more than $maxOutputChars characters."),
                        )
                    } else {
                        Result.success(outputBuffer.toString())
                    }
                }
                lastExitCode = exitCode
                if (isTimeout(summary)) {
                    return Result.failure(ToolErrorException(ToolError.Timeout(summary.orEmpty())))
                }
                val errOutput = diagnosticTail.toString().trim()
                lastError = Exception(if (errOutput.isNotBlank()) errOutput else "Command exited with code $exitCode")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
            }

            if (category == CommandCategory.NETWORK && attempt < maxAttempts - 1) {
                val backoff = networkBackoffMs.getOrElse(attempt) { 1000L }
                delay(backoff.milliseconds)
            }
        }

        val errorMsg = lastError?.message ?: "Command failed with exit code $lastExitCode after $maxAttempts attempts"
        return Result.failure(ToolErrorException(ToolError.Network(errorMsg)))
    }

    fun stream(
        command: PureToolCommand<*>,
        category: CommandCategory = CommandCategory.BUILD,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        onFinished: ((Int) -> Unit)? = null,
        onSummary: ((String?) -> Unit)? = null,
        /** Each output line whole; otherwise a long line is shortened for the log. */
        raw: Boolean = false,
    ): Flow<String> = streamInternal(
        timeoutSeconds = timeoutSeconds,
        cwd = cwd,
        env = env,
        onFinished = onFinished,
        onSummary = onSummary,
        raw = raw,
        start = { execId, options -> toolRun.startRun(command, idempotencyKey = execId, options = options) },
        fallbackStream = { options -> toolRun.stream(command, options) },
    )

    fun stream(
        operation: PureToolOperation<*>,
        category: CommandCategory = CommandCategory.BUILD,
        timeoutSeconds: Long = category.defaultTimeoutSeconds,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        onFinished: ((Int) -> Unit)? = null,
        onSummary: ((String?) -> Unit)? = null,
        /** Each output line whole; otherwise a long line is shortened for the log. */
        raw: Boolean = false,
    ): Flow<String> = streamInternal(
        timeoutSeconds = timeoutSeconds,
        cwd = cwd,
        env = env,
        onFinished = onFinished,
        onSummary = onSummary,
        raw = raw,
        start = { execId, options -> toolRun.startRun(operation, idempotencyKey = execId, options = options) },
        fallbackStream = { options -> toolRun.stream(operation, options) },
    )

    @Suppress("CyclomaticComplexMethod", "LongParameterList")
    private fun streamInternal(
        timeoutSeconds: Long,
        cwd: String?,
        env: Map<String, String>,
        onFinished: ((Int) -> Unit)?,
        onSummary: ((String?) -> Unit)?,
        raw: Boolean,
        start: suspend (execId: String, options: CommandRunOptions) -> RunHandle,
        fallbackStream: (options: CommandRunOptions) -> Flow<StreamEvent>,
    ): Flow<String> = channelFlow {
        val execId = UUID.randomUUID().toString()
        val key = env["LTI_TOOL_GROUP"] ?: execId
        activeExecutions[key] = execId
        var finished = false

        try {
            val options = CommandRunOptions(
                workingDirectory = effectiveCwd(cwd),
                environment = env + ("LTI_TRACE_ID" to execId),
                timeoutMs = timeoutSeconds * 1000L,
                purpose = RunPurpose.WORKSPACE,
            )

            val runHandle = startRunRetrying { start(execId, options) }

            if (runHandle != null) {
                activeExecutions[key] = runHandle.runId
                withContext(Dispatchers.IO) {
                    withTimeout(timeoutSeconds.seconds + 30.seconds) {
                        toolRun.attachRun(runHandle.runId).collect { event ->
                            when (val ev = event.event) {
                                is StreamEvent.OutputChunk -> send(if (raw) ev.text else ev.text.forLog())

                                is StreamEvent.ExecutionFinished -> {
                                    finishedReason(ev.exitCode, ev.summary)?.let { send(it) }
                                    onSummary?.invoke(ev.summary)
                                    onFinished?.invoke(ev.exitCode)
                                    finished = true
                                }

                                is StreamEvent.ProgressUpdate -> {}

                                is StreamEvent.Heartbeat -> {}
                            }
                        }
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    withTimeout(timeoutSeconds.seconds + 30.seconds) {
                        fallbackStream(options).collect { event ->
                            when (event) {
                                is StreamEvent.OutputChunk -> send(if (raw) event.text else event.text.forLog())

                                is StreamEvent.ExecutionFinished -> {
                                    finishedReason(event.exitCode, event.summary)?.let { send(it) }
                                    onSummary?.invoke(event.summary)
                                    onFinished?.invoke(event.exitCode)
                                    finished = true
                                }

                                is StreamEvent.ProgressUpdate -> {}

                                is StreamEvent.Heartbeat -> {}
                            }
                        }
                    }
                }
            }
            // A run the service interrupted (e.g. it restarted) replays its output and ends with no result.
            // Callers would keep their default exit code, so a lost run must never read as a success.
            if (!finished) {
                send("[run] exit -1: $NO_RESULT")
                onSummary?.invoke(NO_RESULT)
                onFinished?.invoke(-1)
            }
        } catch (_: TimeoutCancellationException) {
            // Our own deadline passed without a finish event: stop the run and report it as a timeout,
            // not as a user cancel.
            val currentId = activeExecutions[key] ?: execId
            if (!stopConfirmed(currentId, durable = currentId != execId)) {
                send("[run] could not confirm that the timed-out process stopped")
            }
            send("[run] exit -1: $TIMED_OUT_MARKER after ${timeoutSeconds}s")
            onSummary?.invoke("$TIMED_OUT_MARKER after ${timeoutSeconds}s")
            onFinished?.invoke(-1)
        } catch (ce: CancellationException) {
            // This coroutine is already cancelled: the request to stop the remote build has to run outside that
            // cancellation, or it is abandoned at its first suspension and the build keeps compiling unseen.
            val currentId = activeExecutions[key] ?: execId
            if (!stopConfirmed(currentId, durable = currentId != execId)) {
                throw RemoteCancellationUnconfirmedException(currentId)
            }
            throw ce
        } catch (e: Exception) {
            // Nobody reads this run any more and the caller is about to report a failure: it must not go on unseen.
            val currentId = activeExecutions[key] ?: execId
            // Unconfirmed goes first: the caller must keep the tool's slot while the process may still run.
            if (!stopConfirmed(currentId, durable = currentId != execId)) {
                throw RemoteCancellationUnconfirmedException(currentId).apply { addSuppressed(e) }
            }
            throw e
        } finally {
            activeExecutions.remove(key)
        }
    }

    private fun effectiveCwd(cwd: String?): String = cwd?.takeIf { it.isNotBlank() && it.startsWith("/") } ?: "/tmp"

    /**
     * Starts the durable run, retrying with the same idempotency key: a start whose answer was lost was
     * already accepted, and the service hands back that run instead of starting the script again. Falling
     * back to a plain stream on any error used to run the script twice, and even after a cancel. Null only
     * for a transport without durable runs.
     */
    private suspend fun startRunRetrying(start: suspend () -> RunHandle): RunHandle? {
        var attempt = 1
        while (true) {
            val started = runCatching { withContext(Dispatchers.IO) { start() } }
            val error = started.exceptionOrNull()
            when {
                error == null -> return started.getOrThrow()
                error is UnsupportedOperationException -> return null
                error is CancellationException || attempt >= START_ATTEMPTS -> throw error
            }
            attempt++
            delay(START_RETRY_DELAY_MS.milliseconds)
        }
    }

    /** [stopRemote] outside any cancellation of the caller, for a bounded time; no answer in time is no. */
    private suspend fun stopConfirmed(id: String, durable: Boolean): Boolean = withContext(NonCancellable) {
        withTimeoutOrNull(STOP_CONFIRM_MS.milliseconds) { stopRemote(id, durable) }
    } == true

    /**
     * Asks the service to stop [id]; whether it did. A [durable] run has a record, so only that can say, whatever
     * either request answered ([awaitFinished]); one that refused because it had just finished is confirmed too. A
     * plain stream has none, and the answer to its cancel is all there is.
     */
    private suspend fun stopRemote(id: String, durable: Boolean): Boolean {
        val accepted = runCatchingCancellable { toolRun.cancelRun(id) }.getOrNull()?.accepted == true
        val asked = accepted || runCatchingCancellable { toolRun.cancelExecution(id) }.getOrDefault(false)
        return if (durable) awaitFinished(id) else asked
    }

    /**
     * Whether [id] ends finished with nothing left alive. A status that could not be read is read again (every caller
     * bounds this wait, and no answer is unconfirmed); one the service does not have proves nothing, so the callers
     * keep the tool's slot.
     */
    private suspend fun awaitFinished(id: String): Boolean {
        while (true) {
            val read = runCatching { toolRun.getRun(id) }
            read.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val status = read.getOrNull()
            if (read.isSuccess && status == null) return false
            if (status != null && status.status in FINISHED_STATES) return status.unconfirmedSurvivors.isEmpty()
            delay(STOP_POLL_MS.milliseconds)
        }
    }

    /**
     * Asks every requested run to stop, even after one refuses. The handles stay until each run's own stream ends
     * ([stream]'s `finally`): a cancel that failed can be tried again, and its stream can still stop the right run.
     */
    suspend fun cancelActive(key: String? = null): Boolean {
        val ids = if (key != null) listOfNotNull(activeExecutions[key]) else activeExecutions.values.toList()
        return ids.map { requestStop(it) }.all { it }
    }

    private suspend fun requestStop(id: String): Boolean {
        val runResult = runCatchingCancellable { toolRun.cancelRun(id) }.getOrNull()
        return runResult?.accepted == true || runCatchingCancellable { toolRun.cancelExecution(id) }.getOrDefault(false)
    }
}

private fun String.forLog(): String = if (length <= RemoteCommandRunner.MAX_LOG_LINE_CHARS) {
    this
} else {
    take(RemoteCommandRunner.MAX_LOG_LINE_CHARS) +
        " … (${length - RemoteCommandRunner.MAX_LOG_LINE_CHARS} more chars)"
}

private fun finishedReason(exitCode: Int, summary: String?): String? =
    summary?.takeIf { exitCode != 0 && it.isNotBlank() }?.let { "[run] exit $exitCode: $it" }
