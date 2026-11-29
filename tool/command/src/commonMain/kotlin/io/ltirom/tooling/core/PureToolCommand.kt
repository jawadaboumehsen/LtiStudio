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

data class CommandExecutionResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val stdoutBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CommandExecutionResult) return false
        return exitCode == other.exitCode &&
            stdout == other.stdout &&
            stderr == other.stderr &&
            durationMs == other.durationMs &&
            (stdoutBytes?.contentEquals(other.stdoutBytes) ?: (other.stdoutBytes == null))
    }

    override fun hashCode(): Int {
        var result = exitCode
        result = 31 * result + stdout.hashCode()
        result = 31 * result + stderr.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (stdoutBytes?.contentHashCode() ?: 0)
        return result
    }
}

enum class StdinMode {
    EMPTY,
    INHERIT,
    PIPE_TEXT,
}

enum class StdoutMode {
    CAPTURE_TEXT,
    INHERIT,
    DISCARD,
}

enum class ToolRisk {
    READ_ONLY,
    HOST_WRITE,
    DEVICE_WRITE,
    IRREVERSIBLE,
}

enum class ArtifactKind { FILE, DIRECTORY }

enum class ArtifactDirection { INPUT, OUTPUT, IN_PLACE }

data class ArtifactRequirement(
    val name: String,
    val path: ToolPath,
    val kind: ArtifactKind,
    val direction: ArtifactDirection,
    val required: Boolean = true,
)

private const val DEFAULT_TIMEOUT_MS = 900_000L

/**
 * Pure multiplatform description of a typed tool invocation and its output parser.
 * Host-filesystem artifact checks and confirmation tokens live in `:tool:api`'s JVM [ToolCommand].
 */
interface PureToolCommand<out R> {
    val toolId: ToolId
    val risk: ToolRisk

    fun getArguments(): List<String>

    val stdinMode: StdinMode get() = StdinMode.EMPTY
    val stdoutMode: StdoutMode get() = StdoutMode.CAPTURE_TEXT
    val stderrMode: StdoutMode get() = StdoutMode.CAPTURE_TEXT

    val stdinText: String? get() = null
    val timeoutMs: Long get() = DEFAULT_TIMEOUT_MS
    val acceptedExitCodes: Set<Int> get() = setOf(0)
    val artifactRequirements: List<ArtifactRequirement> get() = emptyList()

    fun parseResult(result: CommandExecutionResult): R
}

/** Pure multiplatform contract for commands whose stdout represents raw bytes. */
interface PureBinaryToolCommand<out R> : PureToolCommand<R> {
    fun parseBinaryResult(stdout: ByteArray, stderr: String): R

    override fun parseResult(result: CommandExecutionResult): R = parseBinaryResult(
        result.stdoutBytes ?: ByteArray(result.stdout.length) { result.stdout[it].code.toByte() },
        result.stderr,
    )
}

/**
 * Converts this typed command into a pipeline [StepCommand].
 *
 * A step carries only the tool, its arguments, the directory and a timeout ([timeout] 0 keeps the service's default),
 * so a command that needs piped stdin or accepts another exit status is refused rather than run differently.
 */
fun PureToolCommand<*>.toStep(workingDir: String? = null, timeout: Long = 0L, exclusive: Boolean = true): StepCommand {
    require(stdinMode == StdinMode.EMPTY && stdinText == null) {
        "${toolId.logicalName} reads stdin, which a pipeline step cannot pass"
    }
    require(acceptedExitCodes == setOf(0)) {
        "${toolId.logicalName} accepts exit codes $acceptedExitCodes; a pipeline step succeeds only on 0"
    }
    return StepCommand(
        toolId = toolId.logicalName,
        args = getArguments(),
        workingDir = workingDir,
        timeoutMs = timeout,
        exclusive = exclusive,
    )
}
