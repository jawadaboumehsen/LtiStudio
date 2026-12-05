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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.GlassCard
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.GlassHorizontalDivider
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.domain.porting.FirmwareTreeInspectorPort
import org.ide.lti.core.domain.porting.PortAnalyzeRequest
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.domain.porting.PortAssemblyExecutorPort
import org.ide.lti.core.domain.porting.PortAssemblyReceipt
import org.ide.lti.core.domain.porting.RecordDeviceQualificationUseCase
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.workspace.WorkspaceManager
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.profile.AdaptationStep
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PartitionPlanRow
import org.ide.lti.core.model.profile.PortAnalysisReport
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.VintfVerdict
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.feature.rom.studio.api.CanonicalStageDescriptors
import org.ide.lti.feature.rom.studio.api.StageDescriptor
import org.ide.lti.feature.rom.studio.api.StageEditor
import org.ide.lti.feature.rom.studio.api.StageEditorContext

@Composable
private fun rememberPortContext(
    workspaceId: String,
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager?,
    profileRepository: RomProfileRepository?,
): Pair<Workspace?, RomPortingProfile?> {
    var workspace by remember(workspaceId) { mutableStateOf<Workspace?>(null) }
    var profile by remember(workspaceId) { mutableStateOf<RomPortingProfile?>(null) }

    val repository = workspaceRepository ?: workspaceManager?.repository
    LaunchedEffect(workspaceId, repository) {
        workspace = repository?.getWorkspace(workspaceId)
        repository?.getWorkspaces()?.collect { workspaces ->
            workspace = workspaces.firstOrNull { it.id == workspaceId }
        }
    }
    val profileRef = workspace?.profileRef
    LaunchedEffect(profileRef, profileRepository) {
        val profileId = profileRef?.profileId ?: DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID
        profile = profileRepository?.getPortingProfile(profileId) ?: DefaultProfileCatalog.P3S_TO_ESSI_PORTING
    }
    return workspace to profile
}

@Composable
private fun PortEditorShell(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    GlassVerticalScrollBox(scrollState = scroll, modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(Spacing.Large),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassHorizontalDivider()
            content()
        }
    }
}

class PortCompareStageEditor(
    private val workspaceRepository: WorkspaceRepository? = null,
    private val workspaceManager: WorkspaceManager? = null,
    private val profileRepository: RomProfileRepository? = null,
    private val treeInspector: FirmwareTreeInspectorPort? = null,
    private val portAnalyzer: PortAnalyzer? = null,
    private val settingsStore: WorkspaceSettingsStore? = null,
) : StageEditor {
    override val stageId: StageId = StageId.PORT_COMPARE_COMPATIBILITY
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.PORT_COMPARE

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val (workspace, profile) = rememberPortContext(
            workspaceId = context.workspaceId,
            workspaceRepository = workspaceRepository,
            workspaceManager = workspaceManager,
            profileRepository = profileRepository,
        )
        val scope = rememberCoroutineScope()
        val portState = workspace?.portingState ?: PortingWorkspaceState()
        var vendorSku by remember(portState.selectedVendorSku) {
            mutableStateOf(portState.selectedVendorSku.ifBlank { profile?.expectedVendorSkus?.firstOrNull().orEmpty() })
        }
        var odmSku by remember(portState.selectedOdmSku) {
            mutableStateOf(portState.selectedOdmSku.ifBlank { profile?.expectedOdmSkus?.firstOrNull().orEmpty() })
        }
        var statusNote by remember { mutableStateOf<String?>(null) }

        val canRunAnalyzer = treeInspector != null && portAnalyzer != null && profile != null
        val subtitleText = "Read-only inspection of target & donor ABI, system_ext layout, " +
            "VINTF SKU evidence, kernel/dlkm, and super budget."

        PortEditorShell(
            title = "Compare Compatibility",
            subtitle = subtitleText,
            modifier = modifier,
        ) {
            profile?.let { activeProfile ->
                CompareProfileSummaryCard(
                    profile = activeProfile,
                    pinnedRevision = workspace?.profileRef?.revision ?: activeProfile.revision,
                    portState = portState,
                )
            }

            SkuSelectionCard(
                vendorSku = vendorSku,
                odmSku = odmSku,
                onVendorChange = { vendorSku = it },
                onOdmChange = { odmSku = it },
                canRunAnalyzer = canRunAnalyzer,
                statusNote = statusNote,
                onSaveSkus = {
                    scope.launch {
                        statusNote = saveSkusAndReset(
                            workspaceRepository = workspaceRepository,
                            workspaceManager = workspaceManager,
                            workspaceId = context.workspaceId,
                            vendorSku = vendorSku,
                            odmSku = odmSku,
                        )
                        context.onSaveRequested()
                    }
                },
                onRunAnalyzer = {
                    if (profile != null && treeInspector != null && portAnalyzer != null) {
                        scope.launch {
                            statusNote = executeCompatibilityAnalysis(
                                workspaceRepository = workspaceRepository,
                                workspaceManager = workspaceManager,
                                treeInspector = treeInspector,
                                portAnalyzer = portAnalyzer,
                                settingsStore = settingsStore,
                                workspaceId = context.workspaceId,
                                profile = profile,
                                vendorSku = vendorSku,
                                odmSku = odmSku,
                            )
                        }
                    }
                },
            )

            CompareFindingsList(report = portState.latestReport)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompareProfileSummaryCard(
    profile: RomPortingProfile,
    pinnedRevision: Int,
    portState: PortingWorkspaceState,
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Profile Recipe: ${profile.name} (rev $pinnedRevision)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            val pairingText = "Target: ${profile.targetModel} (${profile.targetCodename}, " +
                "${profile.targetPlatform}, board API ${profile.targetBoardApiLevel}) • " +
                "Donor: ${profile.donorModel} (${profile.donorFirmwareFamily}, SDK ${profile.donorSdkVersion})"
            Text(
                text = pairingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val vintfLabel = (portState.latestReport?.vintfVerdict ?: VintfVerdict.NOT_RUN).inputEvidenceLabel()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                GlassChip(label = "Layout: ${profile.systemExtLayout.name}", selected = true, onClick = {})
                GlassChip(label = "VINTF: $vintfLabel", selected = false, onClick = {})
                GlassChip(label = portState.statusBadge(), selected = false, onClick = {})
            }
        }
    }
}

@Composable
private fun SkuSelectionCard(
    vendorSku: String,
    odmSku: String,
    onVendorChange: (String) -> Unit,
    onOdmChange: (String) -> Unit,
    canRunAnalyzer: Boolean,
    statusNote: String?,
    onSaveSkus: () -> Unit,
    onRunAnalyzer: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Selected Vendor & ODM SKUs",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            GlassTextField(
                value = vendorSku,
                onValueChange = onVendorChange,
                placeholder = "Vendor SKU (e.g. p3s)",
                modifier = Modifier.fillMaxWidth(),
            )
            GlassTextField(
                value = odmSku,
                onValueChange = onOdmChange,
                placeholder = "ODM / CSC SKU (e.g. AUT)",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                GlassButton(variant = GlassButtonVariant.Primary, onClick = onSaveSkus) {
                    Text("Save SKUs")
                }
                if (canRunAnalyzer) {
                    GlassButton(variant = GlassButtonVariant.Secondary, onClick = onRunAnalyzer) {
                        Text("Run Compatibility Analyzer")
                    }
                }
            }
            statusNote?.let { note ->
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun CompareFindingsList(report: PortAnalysisReport?) {
    if (report == null) {
        GlassBanner(
            severity = GlassBannerSeverity.INFO,
            title = "Compatibility Analysis Pending",
            description = "Run the Port Analyzer in this stage or via preflight once both target " +
                "and donor archives/trees are selected.",
        )
    } else {
        report.findings.forEach { finding ->
            val sev = when (finding.severity) {
                PortFindingSeverity.BLOCKING -> GlassBannerSeverity.ERROR
                PortFindingSeverity.WARNING -> GlassBannerSeverity.WARNING
                PortFindingSeverity.INFO -> GlassBannerSeverity.INFO
            }
            val desc = "Inspected: ${finding.whatWeInspected}\n" +
                "Found: ${finding.whatWeFound}\nFix: ${finding.whatYouCanFix}"
            GlassBanner(
                severity = sev,
                title = "${finding.title} (${finding.category.name})",
                description = desc,
            )
        }
    }
}

class PortPartitionPlanStageEditor(
    private val workspaceRepository: WorkspaceRepository? = null,
    private val workspaceManager: WorkspaceManager? = null,
    private val profileRepository: RomProfileRepository? = null,
) : StageEditor {
    override val stageId: StageId = StageId.PORT_REVIEW_PARTITION_PLAN
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.PORT_PARTITION_PLAN

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val (workspace, profile) = rememberPortContext(
            workspaceId = context.workspaceId,
            workspaceRepository = workspaceRepository,
            workspaceManager = workspaceManager,
            profileRepository = profileRepository,
        )
        val scope = rememberCoroutineScope()
        val plan = resolvePartitionPlanRows(workspace, profile)
        var approvedMessage by remember { mutableStateOf<String?>(null) }

        val subtitle = "Every output partition requires a resolved rule showing origin, " +
            "mount path, transformation, metadata source, and budget."
        PortEditorShell(
            title = "Review Partition Plan",
            subtitle = subtitle,
            modifier = modifier,
        ) {
            plan.forEach { row ->
                PartitionPlanRowCard(row = row)
            }
            GlassButton(
                variant = GlassButtonVariant.Primary,
                onClick = {
                    scope.launch {
                        val ws = workspaceRepository?.getWorkspace(context.workspaceId)
                        val report = ws?.portingState?.latestReport
                        if (ws != null && report?.packagingAllowed == true && report.partitionPlan == plan) {
                            val nextPort = (ws.portingState ?: PortingWorkspaceState()).copy(
                                approvedPartitionPlan = plan,
                            )
                            val updatedWs = ws.copy(portingState = nextPort)
                            workspaceRepository.saveWorkspace(updatedWs)
                            workspaceManager?.syncIfCurrent(updatedWs)
                            approvedMessage = "Approved ${plan.size} partition rules."
                        } else {
                            approvedMessage = "Run compatibility analysis and resolve its blockers before approving."
                        }
                        context.onSaveRequested()
                    }
                },
            ) {
                Text("Approve Partition Plan")
            }
            approvedMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun PartitionPlanRowCard(row: PartitionPlanRow) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.partition} (${row.mountPath})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                GlassChip(
                    label = if (row.resolved) "${row.origin.name} · Resolved" else "Unresolved",
                    selected = row.resolved,
                    onClick = {},
                )
            }
            Text(
                text = "Transform: ${row.transformation} • FS: ${row.filesystem} • " +
                    "Metadata: ${row.metadataSource.name}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.issueSummary?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

class PortAdaptStageEditor(
    private val workspaceRepository: WorkspaceRepository? = null,
    private val workspaceManager: WorkspaceManager? = null,
    private val profileRepository: RomProfileRepository? = null,
    private val assemblyExecutor: PortAssemblyExecutorPort? = null,
) : StageEditor {
    override val stageId: StageId = StageId.PORT_ADAPT
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.PORT_ADAPT

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val (workspace, profile) = rememberPortContext(
            workspaceId = context.workspaceId,
            workspaceRepository = workspaceRepository,
            workspaceManager = workspaceManager,
            profileRepository = profileRepository,
        )
        val scope = rememberCoroutineScope()
        val portState = workspace?.portingState ?: PortingWorkspaceState()
        val steps = profile?.adaptations.orEmpty()
            .sortedWith(compareBy({ it.layer.ordinal }, { it.orderIndex }))
        var lastReceipt by remember { mutableStateOf<PortAssemblyReceipt?>(null) }
        var adaptStatus by remember { mutableStateOf<String?>(null) }
        var adaptError by remember { mutableStateOf<String?>(null) }
        var isRunning by remember { mutableStateOf(false) }

        val subtitle = "Hardware-family and target adaptations execute natively " +
            "in profile order before optional customizations."
        PortEditorShell(
            title = "Ordered Adaptations",
            subtitle = subtitle,
            modifier = modifier,
        ) {
            portState.assembledTreeDigest?.takeIf { it.isNotBlank() }?.let { digest ->
                GlassBanner(
                    severity = GlassBannerSeverity.INFO,
                    title = "Assembled Work Tree Digest: ${digest.take(16)}",
                    description = "Downstream package badge: ${portState.statusBadge()}",
                )
            }

            if (assemblyExecutor != null && profile != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    GlassButton(
                        variant = GlassButtonVariant.Primary,
                        enabled = !isRunning,
                        onClick = {
                            scope.launch {
                                isRunning = true
                                adaptError = null
                                val outcome = runNativeAssembly(
                                    workspaceRepository = workspaceRepository,
                                    workspaceManager = workspaceManager,
                                    assemblyExecutor = assemblyExecutor,
                                    workspaceId = context.workspaceId,
                                    fallbackWorkspace = workspace,
                                    profile = profile,
                                    fallbackPortState = portState,
                                )
                                outcome.fold(
                                    onSuccess = { receipt ->
                                        lastReceipt = receipt
                                        adaptStatus = formatAssemblyReceiptSummary(receipt)
                                    },
                                    onFailure = { err ->
                                        adaptError = err.message ?: "Port assembly failed and rolled back safely."
                                    },
                                )
                                isRunning = false
                            }
                        },
                    ) {
                        Text(if (isRunning) "Assembling..." else "Run Native Assembly & Adaptations")
                    }
                }
            }

            adaptStatus?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            adaptError?.let { err ->
                GlassBanner(severity = GlassBannerSeverity.ERROR, title = "Assembly Rolled Back", description = err)
            }
            lastReceipt?.let { receipt ->
                AssemblyReceiptCard(receipt = receipt)
            }

            steps.forEach { step ->
                AdaptationStepCard(
                    step = step,
                    disabledAdaptationIds = portState.disabledAdaptationIds,
                    onToggleOptional = {
                        scope.launch {
                            toggleOptionalAdaptation(
                                workspaceRepository = workspaceRepository,
                                workspaceManager = workspaceManager,
                                workspaceId = context.workspaceId,
                                stepId = step.id,
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AssemblyReceiptCard(receipt: PortAssemblyReceipt) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
            Text(
                text = "Receipt · ${receipt.appliedAdaptations.size} native steps",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            val affected = receipt.affectedPartitions.joinToString()
            Text(
                text = "Affected partitions: $affected • Digest: ${receipt.assembledTreeDigest.take(16)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdaptationStepCard(
    step: AdaptationStep,
    disabledAdaptationIds: Set<String>,
    onToggleOptional: () -> Unit,
) {
    val isStepEnabled = step.enabled && (step.required || step.id !in disabledAdaptationIds)
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${step.orderIndex}. ${step.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val chipLabel = when {
                    step.required -> "${step.layer.name} · Required"
                    isStepEnabled -> "Optional · Enabled"
                    else -> "Optional · Disabled"
                }
                GlassChip(
                    label = chipLabel,
                    selected = isStepEnabled,
                    onClick = { if (!step.required) onToggleOptional() },
                )
            }
            if (step.description.isNotBlank()) {
                Text(
                    text = step.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Affects: ${step.affectedComponents.joinToString()} • Handler: ${step.sourceRef}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

class PortValidateStageEditor(
    private val workspaceRepository: WorkspaceRepository? = null,
    private val workspaceManager: WorkspaceManager? = null,
    private val profileRepository: RomProfileRepository? = null,
    private val treeInspector: FirmwareTreeInspectorPort? = null,
    private val portAnalyzer: PortAnalyzer? = null,
    private val settingsStore: WorkspaceSettingsStore? = null,
    private val recordDeviceQualification: RecordDeviceQualificationUseCase? = null,
) : StageEditor {
    override val stageId: StageId = StageId.PORT_VALIDATE
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.PORT_VALIDATE

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val (workspace, profile) = rememberPortContext(
            workspaceId = context.workspaceId,
            workspaceRepository = workspaceRepository,
            workspaceManager = workspaceManager,
            profileRepository = profileRepository,
        )
        val scope = rememberCoroutineScope()
        val portState = workspace?.portingState ?: PortingWorkspaceState()
        var recordedBanner by remember { mutableStateOf<String?>(null) }
        var checkStates by remember(
            context.workspaceId,
            portState.verifiedPackagePath,
            portState.latestReport?.inputFingerprint,
        ) {
            mutableStateOf(emptyMap<DeviceCheckCategory, Boolean>())
        }

        val subtitle = "Package verification stays separate from on-device boot qualification " +
            "until device checks are explicitly logged."
        PortEditorShell(
            title = "Validate Port & Device Evidence",
            subtitle = subtitle,
            modifier = modifier,
        ) {
            ValidateStatusBanner(portState = portState)

            if (treeInspector != null && portAnalyzer != null && profile != null) {
                GlassButton(
                    variant = GlassButtonVariant.Secondary,
                    onClick = {
                        scope.launch {
                            recordedBanner = revalidatePortReport(
                                workspaceRepository = workspaceRepository,
                                workspaceManager = workspaceManager,
                                treeInspector = treeInspector,
                                portAnalyzer = portAnalyzer,
                                settingsStore = settingsStore,
                                workspaceId = context.workspaceId,
                                profile = profile,
                            )
                        }
                    },
                ) {
                    Text("Recheck target and donor firmware")
                }
            }

            profile?.let { activeProfile ->
                DeviceQualificationChecklistCard(
                    profile = activeProfile,
                    portState = portState,
                    checkStates = checkStates,
                    onToggleCategory = { category ->
                        checkStates = when (checkStates[category]) {
                            null -> checkStates + (category to true)
                            true -> checkStates + (category to false)
                            false -> checkStates - category
                        }
                    },
                    onRecord = {
                        scope.launch {
                            recordedBanner = submitDeviceQualification(
                                workspaceRepository = workspaceRepository,
                                workspaceManager = workspaceManager,
                                profileRepository = profileRepository,
                                recordUseCase = recordDeviceQualification,
                                workspaceId = context.workspaceId,
                                profile = activeProfile,
                                portState = portState,
                                checkStates = checkStates,
                            )
                        }
                    },
                )
            }

            profile?.verifiedCombinations.orEmpty().forEach { evidence ->
                VerifiedEvidenceCard(evidence = evidence)
            }
            recordedBanner?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ValidateStatusBanner(portState: PortingWorkspaceState) {
    val bannerSeverity = when (portState.bootQualification) {
        BootQualificationStatus.DEVICE_QUALIFIED -> GlassBannerSeverity.INFO
        BootQualificationStatus.DEVICE_FAILED -> GlassBannerSeverity.ERROR
        BootQualificationStatus.BOOT_UNVERIFIED -> GlassBannerSeverity.WARNING
    }
    val bannerDesc = buildString {
        append(
            "A verified flashable package stays marked Boot unverified until an on-device check " +
                "is recorded for the exact target build, donor build, vendor SKU, and ODM SKU.",
        )
        portState.assembledTreeDigest?.let { append("\nAssembled digest: ${it.take(16)}") }
        portState.verifiedPackagePath?.let { append("\nVerified package: $it") }
    }
    GlassBanner(
        severity = bannerSeverity,
        title = "Status: ${portState.statusBadge()}",
        description = bannerDesc,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceQualificationChecklistCard(
    profile: RomPortingProfile,
    portState: PortingWorkspaceState,
    checkStates: Map<DeviceCheckCategory, Boolean>,
    onToggleCategory: (DeviceCheckCategory) -> Unit,
    onRecord: () -> Unit,
) {
    val activeVendor = portState.selectedVendorSku.ifBlank { profile.expectedVendorSkus.firstOrNull().orEmpty() }
    val activeOdm = portState.selectedOdmSku.ifBlank { profile.expectedOdmSkus.firstOrNull().orEmpty() }
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Device Verification Checklist (T6)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Toggle each observed hardware category on the tested device, then save " +
                    "evidence for $activeVendor / $activeOdm.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                DeviceCheckCategory.entries.forEach { category ->
                    val passed = checkStates[category]
                    val stateLabel = when (passed) {
                        true -> "Pass"
                        false -> "Fail"
                        null -> "Not run"
                    }
                    GlassChip(
                        label = "${category.displayName}: $stateLabel",
                        selected = passed == true,
                        onClick = { onToggleCategory(category) },
                    )
                }
            }
            GlassButton(
                variant = GlassButtonVariant.Primary,
                enabled = portState.packageVerified && checkStates.size == DeviceCheckCategory.entries.size,
                onClick = onRecord,
            ) {
                Text("Record Device Qualification")
            }
        }
    }
}

@Composable
private fun VerifiedEvidenceCard(evidence: VerifiedCombinationEvidence) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
            Text(
                text = "${evidence.targetBuildDisplay} <- ${evidence.donorBuildDisplay ?: "Stock"}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "SKUs: vendor=${evidence.vendorSku}, odm=${evidence.odmSku} • ${evidence.formattedBadge()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (evidence.checks.isNotEmpty()) {
                val summary = evidence.checks.joinToString(" · ") { c ->
                    val status = if (c.passed) "PASS" else "FAIL"
                    "${c.category.displayName}=$status"
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private suspend fun saveSkusAndReset(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    workspaceId: String,
    vendorSku: String,
    odmSku: String,
): String? {
    val ws = workspaceRepository?.getWorkspace(workspaceId) ?: return null
    val nextPort = (ws.portingState ?: PortingWorkspaceState()).copy(
        selectedVendorSku = vendorSku.trim(),
        selectedOdmSku = odmSku.trim(),
        latestReport = null,
        approvedPartitionPlan = emptyList(),
        assembledTreeDigest = null,
        packageVerified = false,
        bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
        verifiedTargetFilesPath = null,
        verifiedPackagePath = null,
    )
    val updatedWs = ws.copy(portingState = nextPort)
    workspaceRepository.saveWorkspace(updatedWs)
    workspaceManager?.syncIfCurrent(updatedWs)
    return "Saved SKU selection ($vendorSku / $odmSku); downstream validation reset."
}

private suspend fun executeCompatibilityAnalysis(
    workspaceRepository: WorkspaceRepository?,
    workspaceManager: WorkspaceManager? = null,
    treeInspector: FirmwareTreeInspectorPort,
    portAnalyzer: PortAnalyzer,
    settingsStore: WorkspaceSettingsStore?,
    workspaceId: String,
    profile: RomPortingProfile,
    vendorSku: String,
    odmSku: String,
): String? {
    val ws = workspaceRepository?.getWorkspace(workspaceId) ?: return null
    val pState = ws.portingState ?: PortingWorkspaceState()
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
    val analyzed = portAnalyzer.analyze(
        PortAnalyzeRequest(
            profile = profile,
            target = targetMeta,
            donor = donorMeta,
            selectedVendorSku = vendorSku.trim(),
            selectedOdmSku = odmSku.trim(),
        ),
    )
    val updatedWs = ws.copy(
        portingState = pState.copy(
            selectedVendorSku = vendorSku.trim(),
            selectedOdmSku = odmSku.trim(),
            latestReport = analyzed,
            approvedPartitionPlan = emptyList(),
            assembledTreeDigest = null,
            packageVerified = false,
            bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
            verifiedTargetFilesPath = null,
            verifiedPackagePath = null,
        ),
        readinessSummary = if (analyzed.packagingAllowed) {
            "Input checks passed · Assembled port unverified"
        } else {
            "${analyzed.blockingCount} port blocker(s)"
        },
    )
    workspaceRepository.saveWorkspace(updatedWs)
    workspaceManager?.syncIfCurrent(updatedWs)
    return "Analyzed: VINTF=${analyzed.vintfVerdict.inputEvidenceLabel()}, " +
        "${analyzed.blockingCount} blocking, ${analyzed.warningCount} warning(s)."
}

private fun resolvePartitionPlanRows(workspace: Workspace?, profile: RomPortingProfile?): List<PartitionPlanRow> {
    val savedPlan = workspace?.portingState?.approvedPartitionPlan?.takeIf { it.isNotEmpty() }
        ?: workspace?.portingState?.latestReport?.partitionPlan
    if (savedPlan != null) return savedPlan
    return profile?.partitionRules?.map { rule ->
        val folded = rule.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM &&
            rule.partition in setOf("system", "system_ext")
        PartitionPlanRow(
            partition = rule.partition,
            origin = rule.origin,
            mountPath = rule.mountPath,
            filesystem = rule.filesystem,
            transformation = if (folded) "Fold system_ext -> /system/system_ext" else "Direct copy",
            metadataSource = rule.metadataSource,
            estimatedBytes = 0L,
            budgetBytes = rule.maxSizeBytes,
            resolved = rule.resolved && rule.origin != PartitionOrigin.GENERATED,
            issueSummary = rule.notes.takeIf { it.isNotBlank() },
        )
    }.orEmpty()
}
