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

import io.ltirom.tooling.client.LocalWslToolRepository
import io.ltirom.tooling.client.wsl.WslCliExecutor
import io.ltirom.tooling.client.wsl.WslEnvironmentDetector
import io.ltirom.tooling.operations.HostPrerequisites
import org.ide.lti.core.domain.ports.HostPrerequisitePort
import org.ide.lti.core.model.setup.DistroStatus
import org.ide.lti.core.model.setup.PrerequisiteReport
import org.ide.lti.core.model.setup.RequirementStatus
import org.ide.lti.core.model.setup.SetupEnvironment
import org.ide.lti.core.model.setup.SystemRequirement

/**
 * Checks [RequirementCatalog] over `wsl.exe` in one round trip via [HostPrerequisites.probe],
 * without the build service.
 *
 * A requirement with no reported line (the script died, wsl.exe failed) is
 * [RequirementStatus.CheckFailed], never assumed present.
 */
class WslHostPrerequisiteProbe(
    private val detector: WslEnvironmentDetector = WslEnvironmentDetector(),
    cli: WslCliExecutor = WslCliExecutor(),
    private val requirements: List<SystemRequirement> = RequirementCatalog.REQUIREMENTS,
    private val localTools: LocalWslToolRepository = LocalWslToolRepository(cli),
) : HostPrerequisitePort {
    override suspend fun detect(): List<DistroStatus> = detector.detectAll()

    /**
     * Strictly requires the WSL default distro to be usable Ubuntu LTS.
     */
    override suspend fun selectEnvironment(statuses: List<DistroStatus>): SetupEnvironment? {
        val defaultDistro = detector.getDefaultDistro() ?: return null
        val usable = statuses.filterIsInstance<DistroStatus.Usable>()
        return usable.firstOrNull { it.environment.distro == defaultDistro }?.environment
    }

    override suspend fun probe(environment: SetupEnvironment): PrerequisiteReport {
        val op = HostPrerequisites.probe(requirements, compressedLists = false)
        val result =
            localTools.executeRaw(
                environment.distro,
                op,
                timeoutSeconds = PROBE_TIMEOUT_SECONDS,
            )
        val output = op.parseResult(result)
        val failureReason = result.stderr.ifBlank { "exit code ${result.exitCode}" }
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
