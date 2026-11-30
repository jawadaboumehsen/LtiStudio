/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.setup

import io.ltirom.tooling.client.RemoteToolRunAdapter
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunPurpose
import org.ide.lti.core.domain.setup.ToolCapabilities
import org.ide.lti.core.domain.setup.ToolGroupCatalog
import org.ide.lti.core.domain.setup.ToolOutputKind
import io.ltirom.tooling.adapters.java.ExecuteCommand as JavaCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand

/** Where a tool's binary is, and whether it is a jar (run with `java -jar`). */
internal data class ToolBinary(val path: String, val isJar: Boolean)

/** Whether the binary is there, and whether its probe (`--version` or the tool's own) answered as expected. */
internal data class ToolProbeResult(val exists: Boolean, val verified: Boolean)

/**
 * [toolId]'s installed binary under [home]: the current version of its group (`LtiRomTools/bin/<group>/current/…`),
 * or [fallbackName] in the flat bin folder for a tool no group builds.
 */
internal fun toolBinary(home: String, toolId: String, fallbackName: String): ToolBinary {
    val group = ToolGroupCatalog.allGroups.firstOrNull { g -> g.outputs.any { it.toolId == toolId } }
    val output = group?.outputs?.firstOrNull { it.toolId == toolId }
    return if (group != null && output != null) {
        ToolBinary("$home/LtiRomTools/bin/${group.id.value}/current/${output.file}", output.kind == ToolOutputKind.JAR)
    } else {
        ToolBinary("$home/LtiRomTools/bin/$fallbackName", isJar = false)
    }
}

/** Checks one installed tool in WSL: the file is there (readable jar or executable) and its probe passes. */
internal class ToolProbe(
    transport: RemoteTransportPort,
    private val toolRun: ToolRunPort = RemoteToolRunAdapter(transport),
) {
    /** Whether the file of [binary] is there and the probe command of [toolId] exits as accepted. */
    suspend fun probe(toolId: String, binary: ToolBinary): ToolProbeResult {
        val existsCmd = if (binary.isJar) TestCommand(readable = binary.path) else TestCommand(executable = binary.path)
        if (run(existsCmd) != 0) return ToolProbeResult(exists = false, verified = false)
        val args = ToolCapabilities.probeArgumentsFor(toolId)
        val exitCode = if (binary.isJar) {
            run(JavaCommand(jar = binary.path, appArgs = args))
        } else {
            probeBinary(binary.path, args)
        }
        return ToolProbeResult(exists = true, verified = ToolCapabilities.isAcceptedExitCode(toolId, exitCode))
    }

    /** Runs [command] in WSL for setup and returns its exit code. */
    private suspend fun run(command: PureToolCommand<*>): Int = toolRun.executeRaw(
        command,
        CommandRunOptions(
            workingDirectory = "/",
            purpose = RunPurpose.SETUP,
        ),
    ).exitCode

    /** Runs an installed native binary's read-only catalog probe under its own path. */
    private suspend fun probeBinary(binaryPath: String, probeArgs: List<String>): Int = toolRun.executeRaw(
        object : PureToolOperation<Int> {
            override val toolName: String get() = binaryPath
            override val risk: ToolRisk = ToolRisk.READ_ONLY

            override fun getArguments(): List<String> = probeArgs

            override fun parseResult(result: CommandExecutionResult): Int = result.exitCode
        },
        CommandRunOptions(
            workingDirectory = "/",
            purpose = RunPurpose.SETUP,
        ),
    ).exitCode
}
