/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk
import org.ide.lti.core.model.setup.RequirementCheck
import org.ide.lti.core.model.setup.SystemRequirement

private const val DEFAULT_PROBE_TIMEOUT_MS = 90_000L

/** Parsed output from [HostPrerequisites.probe]. */
data class HostPrerequisiteProbeOutput(
    val packageListsFresh: Boolean,
    val reported: Map<String, Boolean>,
    val aptCandidates: Map<String, String>,
) {
    fun isPresent(req: SystemRequirement): Boolean? = reported[req.id]

    fun isUnavailable(packages: List<String>): Boolean = packageListsFresh &&
        packages.any { pkg ->
            aptCandidates[pkg]?.let { it.isEmpty() || it == "none" || it == "(none)" } == true
        }
}

/** Typed operations for checking host and WSL environment prerequisites. */
object HostPrerequisites {
    private const val APT_POLICY = "APT_POLICY:"

    fun probe(
        requirements: List<SystemRequirement>,
        compressedLists: Boolean,
    ): PureToolOperation<HostPrerequisiteProbeOutput> = Probe(
        requirements = requirements,
        compressedLists = compressedLists,
    )

    internal fun buildScript(requirements: List<SystemRequirement>, compressedLists: Boolean): String = buildString {
        if (compressedLists) {
            appendLine("fresh=0")
            appendLine(
                "for f in /var/lib/apt/lists/*_Packages /var/lib/apt/lists/*_Packages.lz4 " +
                    "/var/lib/apt/lists/*_Packages.gz /var/lib/apt/lists/*_Packages.xz; do",
            )
            appendLine("  if [ -e \"\$f\" ]; then fresh=1; break; fi")
            appendLine("done")
            appendLine("echo PACKAGES_FRESH=\$fresh")
            appendLine("policy() {")
            appendLine("  for p in \"\$@\"; do")
            appendLine("    c=\$(apt-cache policy \"\$p\" 2>/dev/null | sed -n 's/^ *Candidate: *//p')")
            appendLine("    echo \"$APT_POLICY\$p:\${c:-none}\"")
            appendLine("  done")
            appendLine("}")
        } else {
            appendLine(
                "if ls /var/lib/apt/lists/*_Packages >/dev/null 2>&1; " +
                    "then echo PACKAGES_FRESH=1; else echo PACKAGES_FRESH=0; fi",
            )
            appendLine(
                "policy() { for p in \"\$@\"; do " +
                    "c=\$(apt-cache policy \"\$p\" 2>/dev/null | sed -n 's/^ *Candidate: *//p'); " +
                    "echo \"$APT_POLICY\$p:\${c:-none}\"; done; }",
            )
        }
        for (req in requirements) {
            val test = when (val check = req.check) {
                is RequirementCheck.Command -> "command -v ${check.name} >/dev/null 2>&1"
                is RequirementCheck.Package ->
                    "dpkg-query -W -f='\${Status}' ${check.name} 2>/dev/null | grep -Eq ' ok installed$'"
                is RequirementCheck.PythonImport ->
                    "python3 -c '${check.modules.joinToString(";") { "import $it" }}' >/dev/null 2>&1"
            }
            val packages = req.aptPackages.joinToString(" ")
            val missing = "echo '${req.id}=missing'; policy $packages"
            appendLine("if $test; then echo '${req.id}=present'; else $missing; fi")
        }
    }

    internal fun parseOutput(rawOutput: String): HostPrerequisiteProbeOutput {
        val lines = rawOutput.lines().map { it.trim() }
        val fresh = "PACKAGES_FRESH=1" in lines
        val candidates = lines
            .filter { it.startsWith(APT_POLICY) }
            .associate { line ->
                val parts = line.removePrefix(APT_POLICY).split(":", limit = 2)
                parts[0].trim() to parts.getOrElse(1) { "" }.trim()
            }
        val reported = lines.mapNotNull { line ->
            line.split("=", limit = 2)
                .takeIf { it.size == 2 && (it[1] == "present" || it[1] == "missing") }
                ?.let { it[0] to (it[1] == "present") }
        }.toMap()
        return HostPrerequisiteProbeOutput(
            packageListsFresh = fresh,
            reported = reported,
            aptCandidates = candidates,
        )
    }

    data class Probe(val requirements: List<SystemRequirement>, val compressedLists: Boolean) :
        PureToolOperation<HostPrerequisiteProbeOutput> {
        private val script: String = buildScript(requirements, compressedLists)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val timeoutMs: Long = DEFAULT_PROBE_TIMEOUT_MS

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): HostPrerequisiteProbeOutput =
            parseOutput(result.stdout)
    }
}

/** Typed operations for provisioning and validating RSA-4096 AVB signing keys. */
object AvbKeyOps {
    internal const val GENERATE_SCRIPT: String =
        "umask 077 && rm -f \"$1\" && openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out \"$1\" " +
            "2>/dev/null && chmod 600 \"$1\""

    internal const val CHECK_SCRIPT: String =
        "[ -f \"$1\" ] && [ \"$(stat -c %a \"$1\")\" = 600 ] && " +
            "openssl rsa -in \"$1\" -check -noout >/dev/null 2>&1 && " +
            "openssl rsa -in \"$1\" -noout -text 2>/dev/null | grep -q '(4096 bit'"

    private val CHECK_EXITS = setOf(0, 1)

    fun generate(partialKeyPath: ToolPath): PureToolOperation<Boolean> = Generate(partialKeyPath)

    fun check(keyPath: ToolPath): PureToolOperation<Boolean> = Check(keyPath)

    data class Generate(val partialKeyPath: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val acceptedExitCodes: Set<Int> = CHECK_EXITS

        override fun getArguments(): List<String> = listOf("-c", GENERATE_SCRIPT, "sh", partialKeyPath.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class Check(val keyPath: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = CHECK_EXITS

        override fun getArguments(): List<String> = listOf("-c", CHECK_SCRIPT, "sh", keyPath.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }
}

/**
 * Typed probe command for executing an installed tool binary by explicit `executablePath` in [CommandRunOptions].
 */
data class ToolBinaryProbeCommand(val probeArgs: List<String>) : PureToolCommand<Int> {
    override val toolId: ToolId = ToolId.TEST
    override val risk: ToolRisk = ToolRisk.READ_ONLY

    override fun getArguments(): List<String> = probeArgs

    override fun parseResult(result: CommandExecutionResult): Int = result.exitCode
}
