/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.usecase.workspace

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.Clock
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.ports.DestinationExistsException
import org.ide.lti.core.domain.ports.EnvironmentNotReadyException
import org.ide.lti.core.domain.ports.EnvironmentReadinessPort
import org.ide.lti.core.domain.ports.KeySource
import org.ide.lti.core.domain.ports.ProvisioningEvent
import org.ide.lti.core.domain.ports.ProvisioningSpec
import org.ide.lti.core.domain.ports.WorkspaceProvisioningPort
import org.ide.lti.core.domain.repository.snapshot.SnapshotRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.domain.usecase.profile.toSystemExtMode
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.setup.EnvironmentReadinessState
import org.ide.lti.core.model.target.TargetBinding
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.target.TargetFirmware
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.workspace.AcquisitionMode
import org.ide.lti.core.model.workspace.AcquisitionSettings
import org.ide.lti.core.model.workspace.AssemblySettings
import org.ide.lti.core.model.workspace.BuildSettings
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.CustomizationSettings
import org.ide.lti.core.model.workspace.DebloatSettings
import org.ide.lti.core.model.workspace.ExtractionSettings
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceManifest
import org.ide.lti.core.model.workspace.WorkspaceType
import java.util.UUID

data class CreateWorkspaceParams(
    val name: String,
    val target: TargetDevice,
    /** Overrides the service-reported `~/LtiRomWorkDir`; normally left null. */
    val baseLinuxWorkDir: String? = null,
    val destinationLinuxPath: String? = null,
    val keySource: KeySource = KeySource.GENERATE,
    val workflowKind: WorkspaceWorkflowKind = WorkspaceWorkflowKind.ROM_MODDING,
    val profileRef: ProfileRevisionRef? = null,
    val moddingProfile: RomModdingProfile? = null,
    val portingProfile: RomPortingProfile? = null,
    val initialArchivePath: String? = null,
    val donorArchivePath: String? = null,
    val selectedVendorSku: String? = null,
    val selectedOdmSku: String? = null,
)

/**
 * Domain Use Case to atomically create and provision a self-contained workspace directory in WSL.
 *
 * Enforces:
 * - Environment must be in READY state (FR-001).
 * - Destination must be unique without collision (FR-007).
 * - All-or-nothing atomicity: failure or cancellation registers nothing (FR-006).
 */
class CreateWorkspaceUseCase(
    private val readinessPort: EnvironmentReadinessPort,
    private val provisioningPort: WorkspaceProvisioningPort,
    private val workspaceRepository: WorkspaceRepository,
    private val snapshotRepository: SnapshotRepository,
    private val appVersion: String = "1.0.0",
) {
    operator fun invoke(params: CreateWorkspaceParams): Flow<ProvisioningEvent> = flow {
        require(params.name.isNotBlank()) { "Workspace name cannot be blank" }

        val prepared = prepareCreationSpec(params)

        provisioningPort.provision(prepared.spec).collect { event ->
            when (event) {
                is ProvisioningEvent.Step -> emit(event)
                is ProvisioningEvent.Output -> emit(event)
                is ProvisioningEvent.Failed -> emit(event)
                is ProvisioningEvent.Completed -> {
                    val registered = runCatching {
                        register(
                            params = params,
                            destination = prepared.destination,
                            target = params.target,
                            workspaceId = prepared.workspaceId,
                            snapshot = prepared.snapshot,
                        )
                    }.onFailure { if (it is CancellationException) throw it }
                    registered.exceptionOrNull()?.let {
                        emit(
                            ProvisioningEvent.Failed(
                                "register",
                                "The workspace was created in ${prepared.destination} but could not be added to " +
                                    "the app (${it.message}). One in the WorkDir's workspaces folder is added " +
                                    "from its folder when the workspace list opens again.",
                            ),
                        )
                    } ?: emit(event)
                }
            }
        }
    }

    private data class PreparedSpec(
        val destination: String,
        val workspaceId: String,
        val snapshot: ConfigurationSnapshot,
        val spec: ProvisioningSpec,
    )

    private suspend fun kotlinx.coroutines.flow.FlowCollector<ProvisioningEvent>.resolveReadyWorkDir(
        params: CreateWorkspaceParams,
    ): String {
        val readiness = readinessPort.refresh()
        if (readiness.state != EnvironmentReadinessState.READY) {
            val msg = readiness.failingCheck ?: "Environment not ready: ${readiness.state}"
            emit(ProvisioningEvent.Failed("readiness", msg))
            throw EnvironmentNotReadyException(msg)
        }
        val workDir = params.baseLinuxWorkDir ?: readiness.workDirLinuxPath
        if (workDir.isNullOrBlank()) {
            val msg = "Execution service did not report its work directory"
            emit(ProvisioningEvent.Failed("readiness", msg))
            throw EnvironmentNotReadyException(msg)
        }
        return workDir
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<ProvisioningEvent>.prepareCreationSpec(
        params: CreateWorkspaceParams,
    ): PreparedSpec {
        val workDir = resolveReadyWorkDir(params)

        val slug = params.name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            .ifEmpty { "workspace-" + UUID.randomUUID().toString().take(SLUG_ID_CHARS) }
        val destination = params.destinationLinuxPath
            ?: "${workDir.trimEnd('/')}/workspaces/$slug"

        val existingWorkspaces = workspaceRepository.getWorkspaces().first()
        val duplicate = existingWorkspaces.any {
            it.name.equals(params.name, ignoreCase = true) || it.linuxPath == destination
        }
        if (duplicate) {
            val msg = "Destination or workspace name already exists: $destination"
            emit(ProvisioningEvent.Failed("check_destination", msg))
            throw DestinationExistsException(msg)
        }

        val target = params.target
        val resolvedRef = resolvedProfileRef(params)
        val profileRevision = resolvedRef?.revision ?: target.revision
        val workspaceId = UUID.randomUUID().toString()
        val snapshotId = UUID.randomUUID().toString()
        val snapshot = initialSnapshot(params, target, workspaceId, snapshotId)

        val manifest = WorkspaceManifest(
            id = workspaceId,
            layoutVersion = 1,
            targetBinding = TargetBinding(workspaceId, profileRevision),
            createdAt = Clock.System.now().toString(),
            appVersion = appVersion,
            workflowKind = params.workflowKind,
            profileRef = resolvedRef,
        )

        val spec = ProvisioningSpec(
            destinationLinuxPath = destination,
            target = target,
            snapshot = snapshot,
            manifest = manifest,
            keySource = params.keySource,
            workDirLinuxPath = workDir.trimEnd('/'),
        )
        return PreparedSpec(destination, workspaceId, snapshot, spec)
    }

    /** Profile defaults: recommended firmware, layout, debloat/mods, and output policy. */
    private fun initialSnapshot(
        params: CreateWorkspaceParams,
        target: TargetDevice,
        workspaceId: String,
        snapshotId: String,
    ): ConfigurationSnapshot {
        val region = target.availableRegions.firstOrNull() ?: TargetRegion.GLOBAL
        val firmwareList = target.availableFirmwares[region].orEmpty()
        val firmware = firmwareList.firstOrNull { it.isRecommended }
            ?: firmwareList.firstOrNull()
            ?: TargetFirmware(
                version = "1.0.0",
                buildId = "${target.codename}:15/AQ3A.240812.002/20260101.000000",
                isOfficial = false,
            )
        val archiveRef = params.initialArchivePath?.takeIf { it.isNotBlank() }
        val mod = params.moddingProfile
        val port = params.portingProfile

        return ConfigurationSnapshot.create(
            id = snapshotId,
            workspaceId = workspaceId,
            profileRevision = target.revision,
            acquisition = AcquisitionSettings(
                mode = if (archiveRef != null) AcquisitionMode.IMPORT_ARCHIVE else AcquisitionMode.DOWNLOAD,
                region = region,
                firmware = firmware,
                archiveRef = archiveRef,
            ),
            extraction = initialExtraction(mod, port),
            assembly = initialAssembly(mod, port),
            debloat = initialDebloat(mod, port),
            customization = initialCustomization(mod, port),
            build = initialBuild(mod, port),
            createdAt = Clock.System.now(),
        )
    }

    private fun initialExtraction(mod: RomModdingProfile?, port: RomPortingProfile?): ExtractionSettings = when {
        mod != null -> ExtractionSettings(
            dynamicPartitions = mod.targetPartitions,
            bootPartitions = mod.bootPartitions,
            reuseVerifiedExtraction = true,
        )

        port != null -> ExtractionSettings(
            dynamicPartitions = port.partitionRules
                .filter { it.origin != PartitionOrigin.EXCLUDED }
                .map { it.partition },
            bootPartitions = port.kernelPartitions,
            reuseVerifiedExtraction = true,
        )

        else -> ExtractionSettings()
    }

    private fun initialAssembly(mod: RomModdingProfile?, port: RomPortingProfile?): AssemblySettings = when {
        mod != null -> AssemblySettings(
            includedPartitions = mod.targetPartitions,
            systemExtMode = if (mod.hasStandaloneSystemExt) "standalone" else "fold",
            buildType = "user",
            romVersion = "1.0.0",
            propertyOverrides = mod.propertyEdits,
        )

        port != null -> AssemblySettings(
            includedPartitions = port.partitionRules
                .filter { it.origin != PartitionOrigin.EXCLUDED }
                .map { it.partition },
            systemExtMode = port.systemExtLayout.toSystemExtMode(),
            buildType = "user",
            romVersion = "1.0.0",
            propertyOverrides = port.optionalPropertyEdits,
        )

        else -> AssemblySettings(
            buildType = "user",
            romVersion = "1.0.0",
        )
    }

    private fun initialDebloat(mod: RomModdingProfile?, port: RomPortingProfile?): DebloatSettings = when {
        mod != null -> DebloatSettings(
            enabled = mod.debloatRemoveSelectors.isNotEmpty(),
            removeSelectors = mod.debloatRemoveSelectors,
            keepSelectors = mod.debloatKeepSelectors,
        )

        port != null -> DebloatSettings(
            enabled = port.optionalDebloatSelectors.isNotEmpty(),
            removeSelectors = port.optionalDebloatSelectors,
        )

        else -> DebloatSettings()
    }

    private fun initialCustomization(mod: RomModdingProfile?, port: RomPortingProfile?): CustomizationSettings = when {
        mod != null -> CustomizationSettings(enabledPackages = mod.enabledModuleIds)
        port != null -> CustomizationSettings(enabledPackages = port.optionalModuleIds)
        else -> CustomizationSettings()
    }

    private fun initialBuild(mod: RomModdingProfile?, port: RomPortingProfile?): BuildSettings = when {
        mod != null -> BuildSettings(
            filesystem = mod.output.filesystem,
            compression = mod.output.compression,
            packageType = mod.output.packageType,
            filenameTemplate = mod.output.filenameTemplate,
        )

        port != null -> BuildSettings(
            filesystem = port.output.filesystem,
            compression = port.output.compression,
            packageType = port.output.packageType,
            filenameTemplate = port.output.filenameTemplate,
        )

        else -> BuildSettings()
    }

    /** Persists snapshot + workspace + recent project only once provisioning has completed (FR-006). */
    private suspend fun register(
        params: CreateWorkspaceParams,
        destination: String,
        target: TargetDevice,
        workspaceId: String,
        snapshot: ConfigurationSnapshot,
    ) {
        val resolvedRef = resolvedProfileRef(params)
        val binding = TargetBinding(workspaceId, resolvedRef?.revision ?: target.revision)
        val now = Clock.System.now()
        val initialPortingState = if (params.workflowKind == WorkspaceWorkflowKind.ROM_PORTING) {
            PortingWorkspaceState(
                donorArchivePath = params.donorArchivePath,
                selectedVendorSku = params.selectedVendorSku
                    ?: params.portingProfile?.expectedVendorSkus?.firstOrNull().orEmpty(),
                selectedOdmSku = params.selectedOdmSku
                    ?: params.portingProfile?.expectedOdmSkus?.firstOrNull().orEmpty(),
            )
        } else {
            null
        }
        val readiness = when (params.workflowKind) {
            WorkspaceWorkflowKind.ROM_PORTING ->
                if (params.donorArchivePath.isNullOrBlank()) "Donor input needed" else "Ready to inspect"
            WorkspaceWorkflowKind.ROM_MODDING ->
                if (params.initialArchivePath.isNullOrBlank()) "Select firmware" else "Ready to extract"
        }
        snapshotRepository.saveSnapshot(snapshot)
        workspaceRepository.saveWorkspace(
            Workspace(
                id = workspaceId,
                name = params.name,
                path = destination,
                linuxPath = destination,
                type = WorkspaceType.REMOTE_WSL,
                targetBinding = binding,
                layoutVersion = 1,
                effectiveSnapshotId = snapshot.id,
                lastOpened = now,
                workflowKind = params.workflowKind,
                profileRef = resolvedRef,
                readinessSummary = readiness,
                portingState = initialPortingState,
            ),
        )
        // The workspace is registered now; its recents entry is a convenience whose failure never reports the
        // creation as failed (a retry would then find the workspace already there).
        runCatchingCancellable {
            workspaceRepository.addRecentProject(
                RecentProject(
                    workspaceId = workspaceId,
                    name = params.name,
                    path = destination,
                    lastOpened = now,
                    type = WorkspaceType.REMOTE_WSL,
                    targetBinding = binding,
                    targetDisplayName = target.name,
                    workflowKind = params.workflowKind,
                    profileRef = resolvedRef,
                    readinessSummary = readiness,
                ),
            )
        }.onFailure { if (it is CancellationException) throw it }
    }

    private fun resolvedProfileRef(params: CreateWorkspaceParams): ProfileRevisionRef? = params.profileRef
        ?: params.portingProfile?.toRevisionRef()
        ?: params.moddingProfile?.toRevisionRef()

    suspend fun cancel(id: String = "") {
        provisioningPort.cancel(id)
    }
}

private const val SLUG_ID_CHARS = 8
