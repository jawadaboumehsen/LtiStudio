package io.ltirom.tooling.core

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

fun File.toToolPath(): ToolPath = ToolPath(absolutePath)

object ArtifactValidator {
    fun validateInputs(toolId: ToolId, requirements: List<ArtifactRequirement>) {
        for (requirement in requirements) {
            if (!requirement.required || requirement.direction == ArtifactDirection.OUTPUT) continue
            val file = File(requirement.path.value)
            if (!matchesKind(file, requirement.kind) || hasSymlinkComponent(file)) {
                throw ToolArtifactException(
                    toolId,
                    file,
                    "Required ${requirement.kind.name.lowercase()} input '${requirement.name}' does not exist: ${requirement.path}",
                )
            }
        }
        validateDistinct(toolId, requirements)
    }

    fun validateOutputs(toolId: ToolId, requirements: List<ArtifactRequirement>) {
        for (requirement in requirements) {
            if (!requirement.required || requirement.direction == ArtifactDirection.INPUT) continue
            val file = File(requirement.path.value)
            if (!matchesKind(file, requirement.kind) || hasSymlinkComponent(file)) {
                throw ToolArtifactException(
                    toolId,
                    file,
                    "Expected ${requirement.kind.name.lowercase()} output '${requirement.name}' was not created: ${requirement.path}",
                )
            }
        }
    }

    private fun validateDistinct(toolId: ToolId, requirements: List<ArtifactRequirement>) {
        val inputs = requirements.filter { it.direction != ArtifactDirection.OUTPUT }
        val inputPaths = inputs.map { File(it.path.value).toPath().toAbsolutePath().normalize() }.toSet()
        for (output in requirements.filter { it.direction != ArtifactDirection.INPUT }) {
            val file = File(output.path.value)
            val normalized = file.toPath().toAbsolutePath().normalize()
            if (normalized in inputPaths && output.direction != ArtifactDirection.IN_PLACE) {
                throw ToolArtifactException(
                    toolId,
                    file,
                    "Input and output artifacts must be distinct unless direction is IN_PLACE: ${output.path}",
                )
            }
        }
    }

    private fun matchesKind(path: File, kind: ArtifactKind): Boolean = when (kind) {
        ArtifactKind.FILE -> path.isFile && !Files.isSymbolicLink(path.toPath())
        ArtifactKind.DIRECTORY -> path.isDirectory && !Files.isSymbolicLink(path.toPath())
    }

    private fun hasSymlinkComponent(path: File): Boolean {
        var current = path.toPath().toAbsolutePath().normalize().parent
        while (current != null) {
            if (Files.isSymbolicLink(current)) return true
            current = current.parent
        }
        return false
    }
}

interface ToolCommand<out R> : PureToolCommand<R> {
    /** Stable, operation-specific token used for non-interactive confirmation. */
    fun operationToken(): String {
        val canonical = buildString {
            append(toolId.logicalName)
            append('\u0000')
            append(getArguments().joinToString("\u0000"))
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return "lti-confirm-" + digest.joinToString("") { "%02x".format(it) }
    }

    /** Host-filesystem input checks; signapk's own invocation check replaces the generic one, as it always has. */
    fun validateInputArtifacts() = if (toolId == ToolId.SIGNAPK) {
        SignedArchiveValidator.validateSignApkArguments(getArguments())
    } else {
        ArtifactValidator.validateInputs(toolId, artifactRequirements)
    }
    fun validateOutputArtifacts() = ArtifactValidator.validateOutputs(toolId, artifactRequirements)
}

private class PureToolCommandAdapter<out R>(private val delegate: PureToolCommand<R>) :
    ToolCommand<R>,
    PureToolCommand<R> by delegate

private class BinaryPureToolCommandAdapter<out R>(private val delegate: PureBinaryToolCommand<R>) :
    BinaryToolCommand<R> {
    override val toolId: ToolId get() = delegate.toolId
    override val risk: ToolRisk get() = delegate.risk
    override val stdinMode: StdinMode get() = delegate.stdinMode
    override val stdoutMode: StdoutMode get() = delegate.stdoutMode
    override val stderrMode: StdoutMode get() = delegate.stderrMode
    override val stdinText: String? get() = delegate.stdinText
    override val timeoutMs: Long get() = delegate.timeoutMs
    override val acceptedExitCodes: Set<Int> get() = delegate.acceptedExitCodes
    override val artifactRequirements: List<ArtifactRequirement> get() = delegate.artifactRequirements
    override fun getArguments(): List<String> = delegate.getArguments()
    override fun parseBinaryResult(stdout: ByteArray, stderr: String): R = delegate.parseBinaryResult(stdout, stderr)
}

@Suppress("UNCHECKED_CAST")
fun <R> PureToolCommand<R>.asToolCommand(): ToolCommand<R> = when (this) {
    is ToolCommand<*> -> this as ToolCommand<R>
    is PureBinaryToolCommand<*> -> BinaryPureToolCommandAdapter(this as PureBinaryToolCommand<R>)
    else -> PureToolCommandAdapter(this)
}

/** Binds the selected device at the last possible point before process execution. */
class SerialBoundCommand<R>(private val delegate: ToolCommand<R>, private val serial: String) :
    ToolCommand<R> by delegate {
    init {
        require(serial.isNotBlank()) { "Device serial must not be blank" }
    }

    override fun getArguments(): List<String> {
        val original = delegate.getArguments()
        val withoutSelector = original.toMutableList()
        var index = 0
        while (index < withoutSelector.lastIndex) {
            if (withoutSelector[index] == "-s") {
                withoutSelector.subList(index, index + 2).clear()
                continue
            }
            index++
        }
        return listOf("-s", serial) + withoutSelector
    }

    override fun operationToken(): String {
        val canonical = buildString {
            append(toolId.logicalName)
            append('\u0000')
            append(serial)
            append('\u0000')
            append(getArguments().joinToString("\u0000"))
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return "lti-confirm-" + digest.joinToString("") { "%02x".format(it) }
    }
}

/** Command contract for stdout that must not be decoded as UTF-8 text. */
interface BinaryToolCommand<out R> : ToolCommand<R>, PureBinaryToolCommand<R> {
    override fun parseResult(result: CommandExecutionResult): R =
        parseBinaryResult(result.stdoutBytes ?: result.stdout.toByteArray(Charsets.ISO_8859_1), result.stderr)
}

class RawToolCommand(
    override val toolId: ToolId,
    private val args: List<String>,
    override val risk: ToolRisk = ToolRisk.READ_ONLY,
    override val timeoutMs: Long = 900000L,
) : ToolCommand<CommandExecutionResult> {
    override fun getArguments(): List<String> = args
    override fun parseResult(result: CommandExecutionResult): CommandExecutionResult = result
}

class RemoteCommand(val shellCommand: String, override val risk: ToolRisk = ToolRisk.DEVICE_WRITE) :
    ToolCommand<CommandExecutionResult> {
    override val toolId: ToolId get() = ToolId.ADB
    override fun getArguments(): List<String> {
        // Escaping check: verify command contains no unescaped control characters
        require(!shellCommand.contains("\r") && !shellCommand.contains("\n")) {
            "shellCommand must not contain raw carriage return or newline characters"
        }
        return listOf("shell", shellCommand)
    }
    override fun parseResult(result: CommandExecutionResult): CommandExecutionResult = result
}

class OemCommand(val oemArgs: List<String>, override val risk: ToolRisk = ToolRisk.IRREVERSIBLE) :
    ToolCommand<CommandExecutionResult> {
    override val toolId: ToolId get() = ToolId.FASTBOOT
    override fun getArguments(): List<String> = listOf("oem") + oemArgs
    override fun parseResult(result: CommandExecutionResult): CommandExecutionResult = result
}

class GhExtensionCommand(
    val extensionName: String,
    val extensionArgs: List<String>,
    override val risk: ToolRisk = ToolRisk.READ_ONLY,
) : ToolCommand<CommandExecutionResult> {
    override val toolId: ToolId get() = ToolId.GH
    override fun getArguments(): List<String> {
        require(extensionName.startsWith("ext-") || extensionName.matches(Regex("^[a-zA-Z0-9_-]+$"))) {
            "extensionName must be alphanumeric with dashes or underscores"
        }
        return listOf(extensionName) + extensionArgs
    }
    override fun parseResult(result: CommandExecutionResult): CommandExecutionResult = result
}

/** [SerialBoundCommand] for a command whose stdout is bytes: it stays a [BinaryToolCommand]. */
class BinarySerialBoundCommand<R>(private val delegate: BinaryToolCommand<R>, serial: String) :
    BinaryToolCommand<R> by delegate {
    private val bound = SerialBoundCommand(delegate, serial)

    override fun getArguments(): List<String> = bound.getArguments()

    override fun operationToken(): String = bound.operationToken()
}

/**
 * This command bound to the device [context] selects (`-s <serial>` first, as adb and fastboot read it). A command
 * naming another device itself is refused: it would write to a phone other than the one approved.
 */
fun <R> PureToolCommand<R>.boundTo(context: ExecutionContext): ToolCommand<R> {
    val apiCommand = asToolCommand()
    val serial = when (apiCommand.toolId) {
        ToolId.ADB -> context.adbSerial?.value
        ToolId.FASTBOOT -> context.fastbootSerial?.value
        else -> null
    } ?: return apiCommand
    val args = apiCommand.getArguments()
    val own = args.indices.filter { args[it] == "-s" }.mapNotNull { args.getOrNull(it + 1) }
    if (own.any { it != serial }) {
        throw ToolSafetyException(apiCommand.toolId, "SERIAL_CONFLICT", "The command names device ${own.first()}, not $serial")
    }
    @Suppress("UNCHECKED_CAST")
    return if (apiCommand is BinaryToolCommand<*>) {
        BinarySerialBoundCommand(apiCommand as BinaryToolCommand<R>, serial)
    } else {
        SerialBoundCommand(apiCommand, serial)
    }
}
