/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.ports

import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.toCheckStep
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.ToolResult
import org.ide.lti.core.model.run.StepCommand
import org.ide.lti.core.model.workspace.Workspace
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/**
 * Runs a typed [command] as a service step and reads it to its end. For long work outside the pipeline (publishing
 * gigabytes, apktool): the quick [PipelineExecutionPort.execute] call times out after 30 s while the command goes on.
 */
suspend fun PipelineExecutionPort.runToEnd(
    ws: Workspace,
    command: PureToolCommand<*>,
    exclusive: Boolean = true,
    timeoutMs: Long = 0L,
): ToolResult {
    val root = checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }
    val step = command.toCheckStep(workingDir = root, timeout = timeoutMs, exclusive = exclusive).command
    return runToEnd(ws, step)
}

/** Runs a typed [operation] as a service step and reads it to its end. */
suspend fun PipelineExecutionPort.runToEnd(
    ws: Workspace,
    operation: PureToolOperation<*>,
    exclusive: Boolean = true,
    timeoutMs: Long = 0L,
    pinnedTools: Map<String, String> = emptyMap(),
): ToolResult {
    val root = checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }
    val step = operation.toCheckStep(
        workingDir = root,
        timeout = timeoutMs,
        exclusive = exclusive,
        pinnedTools = pinnedTools,
    ).command
    return runToEnd(ws, step)
}

/**
 * Runs a pre-built [step] as a service step and reads it to its end.
 * Cancelling the caller, or a read that fails, cancels the command on the service too: the caller's job lock is
 * released next, so nothing may go on changing the workspace behind it.
 */
suspend fun PipelineExecutionPort.runToEnd(ws: Workspace, step: StepCommand): ToolResult {
    checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }
    val handle = startStep(ws, step, "host-${UUID.randomUUID()}")
    val stdout = StringBuilder()
    val stderr = StringBuilder()
    val exitCode = try {
        readToEnd(handle.runId, stdout, stderr)
    } catch (e: Exception) {
        withContext(NonCancellable) { runCatchingCancellable { cancel(handle.runId) } }
        throw e
    }
    return ToolResult(exitCode, stdout.toString(), stderr.toString())
}

private suspend fun PipelineExecutionPort.readToEnd(runId: String, stdout: StringBuilder, stderr: StringBuilder): Int {
    var exitCode: Int? = null
    var lastSeq = 0L
    while (exitCode == null) {
        observe(runId, if (lastSeq == 0L) 0L else lastSeq + 1).collect { event ->
            when (event) {
                is StepEvent.Output -> {
                    lastSeq = maxOf(lastSeq, event.seq)
                    (if (event.isError) stderr else stdout).appendCaptured(event.text)
                }

                is StepEvent.Finished -> exitCode = event.exitCode

                StepEvent.Heartbeat -> Unit
            }
        }
        if (exitCode == null) {
            val status = status(runId)
            if (status == null || status.status !in STILL_RUNNING) {
                exitCode = status?.exitCode ?: -1
            } else {
                delay(RETRY_MS.milliseconds)
            }
        }
    }
    return checkNotNull(exitCode)
}

/**
 * One output line of a command whose result is used. Past [MAX_CAPTURED_CHARS] it fails: a result that large (a
 * listing of millions of files) would exhaust the app's memory, so it says so instead.
 */
internal fun StringBuilder.appendCaptured(line: String) {
    check(length + line.length < MAX_CAPTURED_CHARS) {
        "The step's output is over ${MAX_CAPTURED_CHARS / CHARS_PER_MEGA}M characters; it is not kept."
    }
    append(line).append('\n')
}

private val STILL_RUNNING = setOf("RUNNING", "QUEUED")
private const val RETRY_MS = 1_000L

// ponytail: one cap for every captured result; stream to a file if a real step ever needs more.
private const val MAX_CAPTURED_CHARS = 64 * 1024 * 1024
private const val CHARS_PER_MEGA = 1024 * 1024
