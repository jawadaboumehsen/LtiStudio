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
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.operations.HostPrerequisites
import org.ide.lti.core.model.setup.PrerequisiteReport
import org.ide.lti.core.model.setup.RequirementStatus
import org.ide.lti.core.model.setup.SetupEnvironment
import org.ide.lti.core.model.setup.SystemRequirement

/**
 * Checks system package prerequisites through the running build service [ToolRunPort],
 * ensuring all command execution runs on the remote server instead of local wsl.exe.
 */
class RemotePrerequisiteProbe(
    transport: RemoteTransportPort,
    private val requirements: List<SystemRequirement> = RequirementCatalog.REQUIREMENTS,
    private val toolRun: ToolRunPort = RemoteToolRunAdapter(transport),
) {
    suspend fun probe(environment: SetupEnvironment): PrerequisiteReport {
        val op = HostPrerequisites.probe(requirements, compressedLists = true)
        val execRes = toolRun.executeRaw(
            op,
            CommandRunOptions(
                workingDirectory = environment.home,
                timeoutMs = PROBE_TIMEOUT_SECONDS * 1_000L,
                purpose = RunPurpose.SETUP,
            ),
        )

        if (execRes.exitCode != 0) {
            val failureReason = execRes.stderr.ifBlank { execRes.stdout.ifBlank { "exit code ${execRes.exitCode}" } }
            error("Remote prerequisite probe failed with exit code ${execRes.exitCode}: $failureReason")
        }

        val lines = execRes.stdout.lines().map { it.trim() }
        if (lines.none { it.startsWith("PACKAGES_FRESH=") }) {
            error("Remote probe output did not contain expected markers: ${execRes.stdout.ifBlank { execRes.stderr }}")
        }
        val output = op.parseResult(execRes)
        val failureReason = execRes.stderr.ifBlank { "exit code ${execRes.exitCode}" }

        val results =
            requirements.associateTo(linkedMapOf()) { req ->
                req.id to
                    when (output.isPresent(req)) {
                        null -> RequirementStatus.CheckFailed(failureReason)
                        true -> RequirementStatus.Present
                        false ->
                            if (output.isUnavailable(req.aptPackages)) {
                                RequirementStatus.Unavailable(release = environment.osVersionId)
                            } else {
                                RequirementStatus.Missing
                            }
                    }
            }

        val missingPackages =
            requirements.filter { results[it.id] == RequirementStatus.Missing }
                .flatMap { it.aptPackages }
                .distinct().sorted()

        return PrerequisiteReport(
            environment = environment,
            results = results,
            missingPackages = missingPackages,
            installCommand = missingPackages.takeIf { it.isNotEmpty() }?.let(AptCommandBuilder::install),
            javaHome = null,
            packageListsFresh = output.packageListsFresh,
            checkedAt = System.currentTimeMillis(),
        )
    }

    private companion object {
        const val PROBE_TIMEOUT_SECONDS = 90L
    }
}
