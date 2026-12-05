/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio.porting

import org.ide.lti.core.domain.porting.FirmwareTreeInspectorPort
import org.ide.lti.core.domain.porting.PortAnalyzeRequest
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.domain.porting.PortAssemblyExecutorPort
import org.ide.lti.core.domain.porting.PortAssemblyReceipt
import org.ide.lti.core.domain.porting.PortAssemblyRequest
import org.ide.lti.core.domain.porting.RecordDeviceQualificationRequest
import org.ide.lti.core.domain.porting.RecordDeviceQualificationUseCase
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.workspace.WorkspaceManager
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.DeviceCheckResult
import org.ide.lti.core.model.profile.PartitionPlanRow
import org.ide.lti.core.model.profile.PortAnalysisReport
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.VintfVerdict
import org.ide.lti.core.model.workspace.Workspace
import java.util.UUID

internal suspend fun runNativeAssembly(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    assemblyExecutor: PortAssemblyExecutorPort,
    workspaceId: String,
    fallbackWorkspace: Workspace?,
    profile: RomPortingProfile,
    fallbackPortState: PortingWorkspaceState,
): Result<PortAssemblyReceipt> {
    val ws = workspaceRepository?.getWorkspace(workspaceId) ?: fallbackWorkspace
    val currentPort = ws?.portingState ?: fallbackPortState
    val validationError = validateAssemblyPreconditions(ws, profile, currentPort)
    val result = if (validationError != null) {
        Result.failure(IllegalStateException(validationError))
    } else {
        val workspace = checkNotNull(ws)
        val baseRoot = (workspace.linuxPath ?: workspace.path).trimEnd('/')
        assemblyExecutor.assembleAndAdapt(
            PortAssemblyRequest(
                profile = profile,
                partitionPlan = currentPort.approvedPartitionPlan,
                targetExtractedDir = currentPort.targetExtractedPath ?: "$baseRoot/firmware/extracted",
                donorExtractedDir = currentPort.donorExtractedPath ?: "$baseRoot/donor/extracted",
                workDir = "$baseRoot/work",
                selectedVendorSku = currentPort.selectedVendorSku
                    .ifBlank { profile.expectedVendorSkus.firstOrNull().orEmpty() },
                selectedOdmSku = currentPort.selectedOdmSku
                    .ifBlank { profile.expectedOdmSkus.firstOrNull().orEmpty() },
                disabledAdaptationIds = currentPort.disabledAdaptationIds,
                wslDistro = workspace.environmentId?.distro,
            ),
        )
    }
    return result.onSuccess { receipt ->
        persistAssemblyReceipt(
            workspaceRepository = workspaceRepository,
            workspaceManager = workspaceManager,
            workspace = ws,
            currentPort = currentPort,
            receipt = receipt,
        )
    }
}

private fun validateAssemblyPreconditions(
    ws: Workspace?,
    profile: RomPortingProfile,
    currentPort: PortingWorkspaceState,
): String? {
    val baseRoot = ws?.let { (it.linuxPath ?: it.path).trimEnd('/').takeIf { p -> p.isNotBlank() } }
    val report = currentPort.latestReport
    val plan = currentPort.approvedPartitionPlan
    return when {
        ws == null -> "Workspace is unavailable."
        baseRoot == null -> "Workspace path is missing."
        !isApprovedPlanCurrent(report, plan, profile, currentPort) ->
            "Resolve compatibility blockers and approve the current partition plan."
        else -> null
    }
}

private fun isApprovedPlanCurrent(
    report: PortAnalysisReport?,
    plan: List<PartitionPlanRow>,
    profile: RomPortingProfile,
    port: PortingWorkspaceState,
): Boolean {
    val profileMatches = report != null &&
        report.packagingAllowed &&
        plan.isNotEmpty() &&
        plan == report.partitionPlan
    val skuMatches = report != null &&
        report.profileId == profile.id &&
        report.profileRevision == profile.revision &&
        report.selectedVendorSku == port.selectedVendorSku &&
        report.selectedOdmSku == port.selectedOdmSku
    return profileMatches && skuMatches
}

private suspend fun persistAssemblyReceipt(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager?,
    workspace: Workspace?,
    currentPort: PortingWorkspaceState,
    receipt: PortAssemblyReceipt,
) {
    if (workspaceRepository == null || workspace == null) return
    val nextPort = currentPort.copy(
        assembledTreeDigest = receipt.assembledTreeDigest,
        packageVerified = false,
        bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
        verifiedTargetFilesPath = null,
        verifiedPackagePath = null,
    )
    val updatedWs = workspace.copy(
        portingState = nextPort,
        readinessSummary = "Assembled (${receipt.affectedPartitions.joinToString()}) · Ready for Validate",
    )
    workspaceRepository.saveWorkspace(updatedWs)
    workspaceManager?.syncIfCurrent(updatedWs)
}

internal fun formatAssemblyReceiptSummary(receipt: PortAssemblyReceipt): String =
    "Assembled ${receipt.copiedPartitions.size} partition(s), foldedSystemExt=${receipt.foldedSystemExt}, " +
        "sidecars=${receipt.mergedSidecarLines} lines, symlinks=${receipt.preservedSymlinks.size}, " +
        "adaptations=${receipt.appliedAdaptations.size}."

internal suspend fun toggleOptionalAdaptation(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    workspaceId: String,
    stepId: String,
) {
    val ws = workspaceRepository?.getWorkspace(workspaceId) ?: return
    val cur = ws.portingState ?: PortingWorkspaceState()
    val nextDisabled = if (stepId in cur.disabledAdaptationIds) {
        cur.disabledAdaptationIds - stepId
    } else {
        cur.disabledAdaptationIds + stepId
    }
    val updatedWs = ws.copy(
        portingState = cur.copy(
            disabledAdaptationIds = nextDisabled,
            assembledTreeDigest = null,
            packageVerified = false,
            bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
        ),
    )
    workspaceRepository.saveWorkspace(updatedWs)
    workspaceManager?.syncIfCurrent(updatedWs)
}

internal suspend fun revalidatePortReport(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    treeInspector: FirmwareTreeInspectorPort,
    portAnalyzer: PortAnalyzer,
    settingsStore: WorkspaceSettingsStore?,
    workspaceId: String,
    profile: RomPortingProfile,
): String? {
    val ws = workspaceRepository?.getWorkspace(workspaceId) ?: return null
    val pState = ws.portingState ?: PortingWorkspaceState()
    val vSku = pState.selectedVendorSku.ifBlank { profile.expectedVendorSkus.firstOrNull().orEmpty() }
    val oSku = pState.selectedOdmSku.ifBlank { profile.expectedOdmSkus.firstOrNull().orEmpty() }
    val targetMeta = treeInspector.inspect(
        role = PortInputRole.TARGET,
        archivePath = settingsStore?.current(workspaceId)?.acquisition?.archiveRef,
        extractedPath = pState.targetExtractedPath ?: "${ws.linuxPath ?: ws.path}/firmware/extracted",
        wslDistro = ws.environmentId?.distro,
    )
    val donorMeta = treeInspector.inspect(
        role = PortInputRole.DONOR,
        archivePath = pState.donorArchivePath,
        extractedPath = pState.donorExtractedPath ?: "${ws.linuxPath ?: ws.path}/donor/extracted",
        wslDistro = ws.environmentId?.distro,
    )
    val report = portAnalyzer.analyze(
        PortAnalyzeRequest(
            profile = profile,
            target = targetMeta,
            donor = donorMeta,
            selectedVendorSku = vSku,
            selectedOdmSku = oSku,
        ),
    )
    val updatedWs = ws.copy(
        portingState = pState.copy(
            selectedVendorSku = vSku,
            selectedOdmSku = oSku,
            latestReport = report,
            approvedPartitionPlan = pState.approvedPartitionPlan.takeIf {
                pState.latestReport?.inputFingerprint == report.inputFingerprint && it == report.partitionPlan
            }.orEmpty(),
        ),
    )
    workspaceRepository.saveWorkspace(updatedWs)
    workspaceManager?.syncIfCurrent(updatedWs)
    return "Firmware comparison (VINTF evidence: ${report.vintfVerdict.inputEvidenceLabel()}): " +
        "${report.blockingCount} blocking, ${report.warningCount} warning(s)."
}

internal suspend fun submitDeviceQualification(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    profileRepository: RomProfileRepository?,
    recordUseCase: RecordDeviceQualificationUseCase?,
    workspaceId: String,
    profile: RomPortingProfile,
    portState: PortingWorkspaceState,
    checkStates: Map<DeviceCheckCategory, Boolean>,
): String {
    val checks = DeviceCheckCategory.entries.mapNotNull { cat ->
        checkStates[cat]?.let { passed -> DeviceCheckResult(category = cat, passed = passed) }
    }
    if (checks.size != DeviceCheckCategory.entries.size) {
        return "Record a result for every device check."
    }
    val targetSpec = profile.supportedTargetBuilds.firstOrNull()
    val donorSpec = profile.supportedDonorBuilds.firstOrNull()
    val targetBuildId = portState.latestReport?.target?.buildId?.ifBlank { null }
        ?: targetSpec?.buildId.orEmpty()
    val targetDisplay = portState.latestReport?.target?.buildDisplay?.ifBlank { null }
        ?: targetSpec?.buildDisplay.orEmpty()
    val donorBuildId = portState.latestReport?.donor?.buildId?.ifBlank { null }
        ?: donorSpec?.buildId
    val vSku = portState.selectedVendorSku.ifBlank { profile.expectedVendorSkus.firstOrNull().orEmpty() }
    val oSku = portState.selectedOdmSku.ifBlank { profile.expectedOdmSkus.firstOrNull().orEmpty() }

    return if (recordUseCase != null) {
        recordUseCase.invoke(
            RecordDeviceQualificationRequest(
                workspaceId = workspaceId,
                targetBuildId = targetBuildId,
                targetBuildDisplay = targetDisplay,
                donorBuildId = donorBuildId,
                vendorSku = vSku,
                odmSku = oSku,
                checks = checks,
            ),
        ).fold(
            onSuccess = { ev ->
                "Saved device evidence (${ev.formattedBadge()}) for ${ev.vendorSku}/${ev.odmSku}."
            },
            onFailure = { err ->
                err.message ?: "Failed to save device qualification."
            },
        )
    } else {
        val allPassed = checks.all { it.passed }
        val status = if (allPassed) {
            BootQualificationStatus.DEVICE_QUALIFIED
        } else {
            BootQualificationStatus.DEVICE_FAILED
        }
        val evidence = VerifiedCombinationEvidence(
            id = "dev-${UUID.randomUUID().toString().take(8)}",
            targetBuildId = targetBuildId,
            targetBuildDisplay = targetDisplay,
            donorBuildId = donorBuildId,
            donorBuildDisplay = donorSpec?.buildDisplay,
            vendorSku = vSku,
            odmSku = oSku,
            packageVerified = portState.packageVerified,
            bootQualification = status,
            checks = checks,
        )
        profileRepository?.recordVerifiedCombination(profile.id, ProfileKind.PORTING, evidence)
        workspaceRepository?.getWorkspace(workspaceId)?.let { ws ->
            val updatedWs = ws.copy(
                portingState = (ws.portingState ?: PortingWorkspaceState()).copy(
                    bootQualification = status,
                    recordedEvidence = ws.portingState?.recordedEvidence.orEmpty() + evidence,
                ),
            )
            workspaceRepository.saveWorkspace(updatedWs)
            workspaceManager?.syncIfCurrent(updatedWs)
        }
        "Recorded device qualification (${evidence.formattedBadge()}) for " +
            "${evidence.vendorSku}/${evidence.odmSku}."
    }
}

internal fun VintfVerdict.inputEvidenceLabel(): String =
    if (this == VintfVerdict.COMPATIBLE) "Input evidence found · Assembled VINTF not run" else label
