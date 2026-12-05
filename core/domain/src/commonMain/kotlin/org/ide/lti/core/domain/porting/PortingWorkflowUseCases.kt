/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.porting

import kotlinx.datetime.Clock
import org.ide.lti.core.common.utils.sha256
import org.ide.lti.core.domain.pipeline.PipelineStageSequence
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.DeviceCheckResult
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PartitionPlanRow
import org.ide.lti.core.model.profile.PortAnalysisReport
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.Workspace

data class PortBuildGateResult(val allowed: Boolean, val blockingReasons: List<String> = emptyList())

data class PortPackageVerificationInput(
    val workspaceId: String,
    val targetFilesPath: String,
    val packagePath: String,
    val partitionBytes: Map<String, Long>,
    val presentPartitionsInPackage: Set<String>,
    val packageTargetModel: String,
    val hasTargetAssertions: Boolean,
    val hasSigningMetadata: Boolean,
)

data class PortPackageVerificationResult(
    val badge: String,
    val targetFilesPath: String,
    val packagePath: String,
    val workspace: Workspace,
)

data class RecordDeviceQualificationRequest(
    val workspaceId: String,
    val targetBuildId: String,
    val targetBuildDisplay: String,
    val donorBuildId: String? = null,
    val vendorSku: String,
    val odmSku: String,
    val checks: List<DeviceCheckResult>,
    val testerNote: String = "",
)

/**
 * Coordinates porting workspace input/SKU edits and forces downstream invalidation
 * whenever donor/target archives, extracted trees, SKUs, or optional adaptations change (T5).
 */
class PortingWorkspaceCoordinator(
    private val workspaceRepository: WorkspaceRepository,
    private val workspaceManager: org.ide.lti.core.domain.workspace.WorkspaceManager? = null,
) {
    suspend fun updateInputsAndInvalidate(
        workspaceId: String,
        targetExtractedPath: String? = null,
        donorArchivePath: String? = null,
        donorExtractedPath: String? = null,
        selectedVendorSku: String? = null,
        selectedOdmSku: String? = null,
        disabledAdaptationIds: Set<String>? = null,
    ): Result<Workspace> = runCatching {
        val ws = requireNotNull(workspaceRepository.getWorkspace(workspaceId)) {
            "Workspace not found: $workspaceId"
        }
        val current = ws.portingState ?: PortingWorkspaceState()
        val updatedState = applyInvalidationIfChanged(
            current = current,
            targetExtractedPath = targetExtractedPath ?: current.targetExtractedPath,
            donorArchivePath = donorArchivePath ?: current.donorArchivePath,
            donorExtractedPath = donorExtractedPath ?: current.donorExtractedPath,
            selectedVendorSku = selectedVendorSku?.trim() ?: current.selectedVendorSku,
            selectedOdmSku = selectedOdmSku?.trim() ?: current.selectedOdmSku,
            disabledAdaptationIds = disabledAdaptationIds ?: current.disabledAdaptationIds,
        )
        val changed = updatedState != current
        val updated = ws.copy(
            portingState = updatedState,
            readinessSummary = if (changed) {
                "Port inputs changed · re-run validation before build"
            } else {
                ws.readinessSummary
            },
        )
        workspaceRepository.saveWorkspace(updated)
        workspaceManager?.syncIfCurrent(updated)
        updated
    }

    private fun applyInvalidationIfChanged(
        current: PortingWorkspaceState,
        targetExtractedPath: String?,
        donorArchivePath: String?,
        donorExtractedPath: String?,
        selectedVendorSku: String,
        selectedOdmSku: String,
        disabledAdaptationIds: Set<String>,
    ): PortingWorkspaceState {
        val analysisInputsChanged = targetExtractedPath != current.targetExtractedPath ||
            donorArchivePath != current.donorArchivePath ||
            donorExtractedPath != current.donorExtractedPath ||
            selectedVendorSku != current.selectedVendorSku ||
            selectedOdmSku != current.selectedOdmSku
        val adaptationsChanged = disabledAdaptationIds != current.disabledAdaptationIds
        val staleAssembly = analysisInputsChanged || adaptationsChanged

        return current.copy(
            targetExtractedPath = targetExtractedPath,
            donorArchivePath = donorArchivePath,
            donorExtractedPath = donorExtractedPath,
            selectedVendorSku = selectedVendorSku,
            selectedOdmSku = selectedOdmSku,
            disabledAdaptationIds = disabledAdaptationIds,
            latestReport = if (analysisInputsChanged) null else current.latestReport,
            approvedPartitionPlan = if (analysisInputsChanged) emptyList() else current.approvedPartitionPlan,
            assembledTreeDigest = if (staleAssembly) null else current.assembledTreeDigest,
            packageVerified = if (staleAssembly) false else current.packageVerified,
            bootQualification = if (staleAssembly) {
                BootQualificationStatus.BOOT_UNVERIFIED
            } else {
                current.bootQualification
            },
            verifiedTargetFilesPath = if (staleAssembly) null else current.verifiedTargetFilesPath,
            verifiedPackagePath = if (staleAssembly) null else current.verifiedPackagePath,
        )
    }
}

/**
 * Enforces T5 pre-build and pre-packaging gates on ROM Porting workspaces:
 * - Refuses building/packaging when compatibility analysis has not run or is stale
 *   relative to pinned profile revision, selected SKUs, or input paths
 * - Refuses when unresolved partition rules or blocking findings exist
 * - Refuses packaging (`BUILD_FLASHABLE_ZIP`+) until an assembled port tree digest exists
 */
class PortingBuildGateUseCase(private val profileRepository: RomProfileRepository) {
    suspend fun verifyBeforeBuild(workspace: Workspace, throughStage: StageId?): PortBuildGateResult {
        if (workspace.workflowKind != WorkspaceWorkflowKind.ROM_PORTING) {
            return PortBuildGateResult(allowed = true)
        }
        val profileId = workspace.profileRef?.profileId
        val profile = profileId?.let { profileRepository.getPortingProfile(it) }
        return evaluate(workspace, profile, throughStage)
    }

    fun evaluate(workspace: Workspace, profile: RomPortingProfile?, throughStage: StageId?): PortBuildGateResult {
        val order = PipelineStageSequence.PORTING_ORDER
        val compareIdx = order.indexOf(StageId.PORT_COMPARE_COMPATIBILITY)
        val targetIdx = throughStage?.let { order.indexOf(it) } ?: order.lastIndex
        val preAnalysisStage = throughStage != null && targetIdx in 0..compareIdx

        val reasons = when {
            workspace.workflowKind != WorkspaceWorkflowKind.ROM_PORTING -> emptyList()
            preAnalysisStage -> emptyList()
            profile == null -> listOf("Workspace is missing a resolvable ROM Porting Profile.")
            else -> collectGateReasons(workspace, profile, order, throughStage, targetIdx)
        }
        return PortBuildGateResult(allowed = reasons.isEmpty(), blockingReasons = reasons)
    }

    private fun collectGateReasons(
        workspace: Workspace,
        profile: RomPortingProfile,
        order: List<StageId>,
        throughStage: StageId?,
        targetIdx: Int,
    ): List<String> {
        val port = workspace.portingState ?: PortingWorkspaceState()
        val report = port.latestReport
            ?: return listOf("Compatibility analysis has not run or was invalidated after input/profile changes.")

        val reasons = mutableListOf<String>()
        checkReportStaleness(workspace, profile, port, report, reasons)
        checkStalePaths(port, report, reasons)
        checkBlockingAndPlan(port, report, order, throughStage, targetIdx, reasons)
        return reasons
    }

    private fun checkReportStaleness(
        workspace: Workspace,
        profile: RomPortingProfile,
        port: PortingWorkspaceState,
        report: PortAnalysisReport,
        reasons: MutableList<String>,
    ) {
        val pinnedRevision = workspace.profileRef?.revision ?: profile.revision
        if (report.profileId != profile.id || report.profileRevision != pinnedRevision) {
            reasons += "Compatibility report is stale (analyzed profile rev ${report.profileRevision}, " +
                "workspace pinned rev $pinnedRevision). Re-run Port Analyzer."
        }
        if (report.selectedVendorSku != port.selectedVendorSku || report.selectedOdmSku != port.selectedOdmSku) {
            reasons += "Compatibility report is stale (SKU changed to '${port.selectedVendorSku}' / " +
                "'${port.selectedOdmSku}'). Re-run Port Analyzer."
        }
    }

    private fun checkBlockingAndPlan(
        port: PortingWorkspaceState,
        report: PortAnalysisReport,
        order: List<StageId>,
        throughStage: StageId?,
        targetIdx: Int,
        reasons: MutableList<String>,
    ) {
        if (!report.packagingAllowed || report.blockingCount > 0) {
            val firstBlocker = report.findings.firstOrNull()?.let { "${it.title}: ${it.whatYouCanFix}" }
                ?: "${report.blockingCount} blocking compatibility issue(s) remain"
            reasons += firstBlocker
        }
        val effectivePlan = port.approvedPartitionPlan
        val unresolved = effectivePlan.filter { !it.resolved && it.origin != PartitionOrigin.EXCLUDED }
        if (effectivePlan.isEmpty() || unresolved.isNotEmpty()) {
            val names = unresolved.joinToString { it.partition }.ifBlank { "empty plan" }
            reasons += "Partition plan has unresolved rule(s) ($names). Approve all partition rules before building."
        }
        val packageIdx = order.indexOf(StageId.BUILD_FLASHABLE_ZIP)
        val requiresAssembly = throughStage == null || (packageIdx >= 0 && targetIdx >= packageIdx)
        if (requiresAssembly && port.assembledTreeDigest.isNullOrBlank()) {
            reasons += "Assembled port tree digest missing or invalidated; " +
                "run Port Assembly & Adaptations before packaging."
        }
    }

    private fun checkStalePaths(
        port: PortingWorkspaceState,
        report: PortAnalysisReport,
        reasons: MutableList<String>,
    ) {
        if (!port.donorArchivePath.isNullOrBlank() &&
            report.donor.archivePath.isNotBlank() &&
            port.donorArchivePath != report.donor.archivePath
        ) {
            reasons += "Donor archive changed since last analysis. Re-run Port Analyzer."
        }
        if (!port.donorExtractedPath.isNullOrBlank() &&
            report.donor.extractedPath.isNotBlank() &&
            port.donorExtractedPath != report.donor.extractedPath
        ) {
            reasons += "Donor extracted tree changed since last analysis. Re-run Port Analyzer."
        }
        if (!port.targetExtractedPath.isNullOrBlank() &&
            report.target.extractedPath.isNotBlank() &&
            port.targetExtractedPath != report.target.extractedPath
        ) {
            reasons += "Target extracted tree changed since last analysis. Re-run Port Analyzer."
        }
    }
}

/**
 * Verifies generated target-files & flashable ZIP metadata against target budgets
 * and asserts (T5). Always keeps a newly verified package marked
 * `Package verified · Boot unverified` until explicit device qualification is recorded.
 */
class VerifyPortPackageUseCase(
    private val workspaceRepository: WorkspaceRepository,
    private val profileRepository: RomProfileRepository,
    private val buildGate: PortingBuildGateUseCase,
    private val workspaceManager: org.ide.lti.core.domain.workspace.WorkspaceManager? = null,
) {
    suspend operator fun invoke(input: PortPackageVerificationInput): Result<PortPackageVerificationResult> =
        runCatching {
            val ws = requireNotNull(workspaceRepository.getWorkspace(input.workspaceId)) {
                "Workspace not found: ${input.workspaceId}"
            }
            require(ws.workflowKind == WorkspaceWorkflowKind.ROM_PORTING) {
                "VerifyPortPackageUseCase only applies to ROM Porting workspaces."
            }
            val profileId = requireNotNull(ws.profileRef?.profileId) {
                "Workspace ${ws.name} has no pinned porting profile."
            }
            val profile = requireNotNull(profileRepository.getPortingProfile(profileId)) {
                "Porting profile not found: $profileId"
            }

            val gate = buildGate.evaluate(ws, profile, throughStage = StageId.BUILD_FLASHABLE_ZIP)
            require(gate.allowed) {
                "Package verification refused: ${gate.blockingReasons.firstOrNull() ?: "Validation incomplete"}"
            }
            verifyPackageMetadataAndBudgets(ws, profile, input)
        }

    private suspend fun verifyPackageMetadataAndBudgets(
        ws: Workspace,
        profile: RomPortingProfile,
        input: PortPackageVerificationInput,
    ): PortPackageVerificationResult {
        require(input.targetFilesPath.isNotBlank() && input.packagePath.isNotBlank()) {
            "Both target-files export path and flashable package path are required."
        }
        require(input.hasTargetAssertions && input.packageTargetModel.equals(profile.targetModel, ignoreCase = true)) {
            "Package assert mismatch: expected target '${profile.targetModel}', found '${input.packageTargetModel}'."
        }
        if (profile.validation.checkInstallerCompatibility) {
            require(input.hasSigningMetadata) {
                "Signing metadata missing: profile requires verified installer signing metadata."
            }
        }

        val port = ws.portingState ?: PortingWorkspaceState()
        val effectivePlan = port.approvedPartitionPlan.ifEmpty {
            port.latestReport?.partitionPlan.orEmpty()
        }
        val requiredPartitions = requiredOutputPartitions(effectivePlan)
        val missingFromPkg = requiredPartitions.filterNot { it in input.presentPartitionsInPackage }
        require(missingFromPkg.isEmpty()) {
            "Package is missing required output partition(s): ${missingFromPkg.joinToString()}"
        }

        if (profile.validation.enforcePartitionBudget) {
            enforceOutputBudgets(profile, effectivePlan, requiredPartitions, input.partitionBytes)
        }

        // CRITICAL: A freshly verified package is always "Package verified · Boot unverified"
        // until on-device check evidence is explicitly recorded.
        val nextPort = port.copy(
            packageVerified = true,
            bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
            verifiedTargetFilesPath = input.targetFilesPath,
            verifiedPackagePath = input.packagePath,
        )
        val badge = nextPort.statusBadge()
        val updatedWs = ws.copy(
            portingState = nextPort,
            readinessSummary = badge,
        )
        workspaceRepository.saveWorkspace(updatedWs)
        workspaceManager?.syncIfCurrent(updatedWs)

        return PortPackageVerificationResult(
            badge = badge,
            targetFilesPath = input.targetFilesPath,
            packagePath = input.packagePath,
            workspace = updatedWs,
        )
    }

    private fun requiredOutputPartitions(effectivePlan: List<PartitionPlanRow>): List<String> = effectivePlan
        .filter { row ->
            row.origin != PartitionOrigin.EXCLUDED &&
                row.origin != PartitionOrigin.GENERATED &&
                (row.estimatedBytes > 0L || row.partition in CORE_OUTPUT_PARTITIONS)
        }
        .map { it.partition }

    private fun enforceOutputBudgets(
        profile: RomPortingProfile,
        effectivePlan: List<PartitionPlanRow>,
        requiredPartitions: List<String>,
        partitionBytes: Map<String, Long>,
    ) {
        effectivePlan.forEach { row ->
            val actualBytes = partitionBytes[row.partition] ?: 0L
            val budget = row.budgetBytes
            if (budget != null && budget > 0L && actualBytes > budget) {
                error("Partition '${row.partition}' ($actualBytes B) exceeds budget ($budget B).")
            }
        }
        val dynamicBytes = requiredPartitions.sumOf { partitionBytes[it] ?: 0L }
        val superBudget = profile.superGroupSizeBytes?.takeIf { it > 0L }
            ?: profile.superPartitionBytes.takeIf { it > 0L }
        if (superBudget != null && dynamicBytes > superBudget) {
            error("Total dynamic image bytes ($dynamicBytes B) exceed super limit ($superBudget B).")
        }
    }

    private companion object {
        val CORE_OUTPUT_PARTITIONS = setOf("system", "vendor", "product", "odm")
    }
}

/**
 * Records explicit on-device verification checks (`Boot`, `Calls & Data`, `Wi-Fi`, `Camera`,
 * `Audio`, `Sensors`) keyed by `(targetBuildId, targetBuildDisplay, donorBuildId, vendorSku, odmSku)`
 * cleanly separate from package build verification (T6).
 */
class RecordDeviceQualificationUseCase(
    private val workspaceRepository: WorkspaceRepository,
    private val profileRepository: RomProfileRepository,
    private val workspaceManager: org.ide.lti.core.domain.workspace.WorkspaceManager? = null,
) {
    suspend operator fun invoke(request: RecordDeviceQualificationRequest): Result<VerifiedCombinationEvidence> =
        runCatching {
            val ws = requireNotNull(workspaceRepository.getWorkspace(request.workspaceId)) {
                "Workspace not found: ${request.workspaceId}"
            }
            val profileId = requireNotNull(ws.profileRef?.profileId) {
                "Workspace ${ws.name} has no pinned porting profile."
            }
            val profile = requireNotNull(profileRepository.getPortingProfile(profileId)) {
                "Porting profile not found: $profileId"
            }

            val targetBuildId = request.targetBuildId.trim()
            val targetDisplay = request.targetBuildDisplay.trim()
            val donorBuildId = request.donorBuildId?.trim()?.ifBlank { null }
            val vendorSku = request.vendorSku.trim()
            val odmSku = request.odmSku.trim()
            require(targetBuildId.isNotBlank() && vendorSku.isNotBlank() && odmSku.isNotBlank()) {
                "Target build ID, vendor SKU, and ODM SKU are required to record device qualification."
            }

            val currentPort = ws.portingState ?: PortingWorkspaceState()
            val qualification = computeQualificationStatus(request.checks)
            val existingMatch = findMatchingCombination(
                entries = profile.verifiedCombinations,
                targetBuildId = targetBuildId,
                targetBuildDisplay = targetDisplay,
                donorBuildId = donorBuildId,
                vendorSku = vendorSku,
                odmSku = odmSku,
            )
            val deterministicId = existingMatch?.id ?: combinationEvidenceId(
                targetBuildId = targetBuildId,
                targetBuildDisplay = targetDisplay,
                donorBuildId = donorBuildId,
                vendorSku = vendorSku,
                odmSku = odmSku,
            )
            val donorDisplay = profile.supportedDonorBuilds
                .firstOrNull { donorBuildId != null && it.buildId == donorBuildId }
                ?.buildDisplay
                ?: existingMatch?.donorBuildDisplay
                ?: donorBuildId

            val evidence = VerifiedCombinationEvidence(
                id = deterministicId,
                targetBuildId = targetBuildId,
                targetBuildDisplay = targetDisplay.ifBlank { targetBuildId },
                donorBuildId = donorBuildId,
                donorBuildDisplay = donorDisplay,
                vendorSku = vendorSku,
                odmSku = odmSku,
                // Package verification and device check outcomes stay cleanly separate.
                packageVerified = currentPort.packageVerified,
                bootQualification = qualification,
                checks = request.checks,
                recordedAt = Clock.System.now(),
                notes = request.testerNote.ifBlank { existingMatch?.notes.orEmpty() },
            )

            profileRepository.recordVerifiedCombination(profile.id, ProfileKind.PORTING, evidence)

            val nextEvidenceList = currentPort.recordedEvidence
                .filterNot { it.id == evidence.id || sameCombination(it, evidence) } + evidence
            val nextPort = currentPort.copy(
                bootQualification = qualification,
                recordedEvidence = nextEvidenceList,
            )
            val updatedWs = ws.copy(
                portingState = nextPort,
                readinessSummary = nextPort.statusBadge(),
            )
            workspaceRepository.saveWorkspace(updatedWs)
            workspaceManager?.syncIfCurrent(updatedWs)
            evidence
        }

    companion object {
        fun computeQualificationStatus(checks: List<DeviceCheckResult>): BootQualificationStatus = when {
            checks.isEmpty() -> BootQualificationStatus.BOOT_UNVERIFIED
            checks.any { !it.passed } -> BootQualificationStatus.DEVICE_FAILED
            checks.any { it.category == DeviceCheckCategory.BOOT && it.passed } &&
                checks.all { it.passed } -> BootQualificationStatus.DEVICE_QUALIFIED
            else -> BootQualificationStatus.BOOT_UNVERIFIED
        }

        fun combinationEvidenceId(
            targetBuildId: String,
            targetBuildDisplay: String,
            donorBuildId: String?,
            vendorSku: String,
            odmSku: String,
        ): String = "ev-${
            sha256(
                "$targetBuildId|$targetBuildDisplay|${donorBuildId.orEmpty()}|$vendorSku|$odmSku",
            ).take(12)
        }"

        fun sameCombination(a: VerifiedCombinationEvidence, b: VerifiedCombinationEvidence): Boolean =
            a.targetBuildId == b.targetBuildId &&
                a.targetBuildDisplay == b.targetBuildDisplay &&
                a.donorBuildId == b.donorBuildId &&
                a.vendorSku == b.vendorSku &&
                a.odmSku == b.odmSku

        fun findMatchingCombination(
            entries: List<VerifiedCombinationEvidence>,
            targetBuildId: String,
            targetBuildDisplay: String,
            donorBuildId: String?,
            vendorSku: String,
            odmSku: String,
        ): VerifiedCombinationEvidence? = entries.firstOrNull { entry ->
            entry.targetBuildId == targetBuildId &&
                entry.targetBuildDisplay == targetBuildDisplay &&
                entry.donorBuildId == donorBuildId &&
                entry.vendorSku == vendorSku &&
                entry.odmSku == odmSku
        }
    }
}
