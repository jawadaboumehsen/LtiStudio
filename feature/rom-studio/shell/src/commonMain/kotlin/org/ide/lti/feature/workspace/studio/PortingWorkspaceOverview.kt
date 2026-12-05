/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import org.ide.lti.core.designsystem.component.actions.GlassPrimaryButton
import org.ide.lti.core.designsystem.component.actions.GlassSecondaryButton
import org.ide.lti.core.designsystem.component.display.GlassCard
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.progress.GlassLoadingStatus
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.domain.porting.PortingWorkspaceCoordinator
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.Workspace
import org.koin.compose.getKoin

@Composable
internal fun PortingWorkspaceOverview(
    workspace: Workspace?,
    onOpenStage: (StageId) -> Unit,
    profileUpdateBanner: (@Composable () -> Unit)? = null,
) {
    if (workspace == null) {
        GlassLoadingStatus("Loading port workspace…", Modifier.padding(Spacing.Large))
        return
    }
    val coordinator = getKoin().getOrNull<PortingWorkspaceCoordinator>()
    val settings = getKoin().getOrNull<WorkspaceSettingsStore>()
    val targetSource by produceState<String?>(
        initialValue = null,
        workspace.id,
        workspace.effectiveSnapshotId,
    ) {
        value = settings?.current(workspace.id)?.acquisition?.archiveRef
    }
    val port = workspace.portingState ?: PortingWorkspaceState()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.ExtraLarge),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        Text(
            "ROM Porting overview",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            workspace.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        workspace.profileRef?.let { profile ->
            Text(
                "${profile.profileName} · Revision ${profile.revision}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        profileUpdateBanner?.invoke()
        PortFirmwareInputs(workspace, port, targetSource, coordinator, onOpenStage)
        PortOverviewStatus(port, onOpenStage)
    }
}

@Composable
private fun PortFirmwareInputs(
    workspace: Workspace,
    port: PortingWorkspaceState,
    targetSource: String?,
    coordinator: PortingWorkspaceCoordinator?,
    onOpenStage: (StageId) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var donorPath by remember(workspace.id, port.donorArchivePath) {
        mutableStateOf(port.donorArchivePath.orEmpty())
    }
    var saving by remember(workspace.id) { mutableStateOf(false) }
    var saveError by remember(workspace.id) { mutableStateOf<String?>(null) }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        maxItemsInEachRow = 2,
    ) {
        GlassCard(
            modifier = Modifier.widthIn(min = GlassDimens.OverviewTargetCardWidth).weight(1f),
            contentPadding = Spacing.Medium,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Text("Target stock firmware", style = MaterialTheme.typography.titleMedium)
                Text(
                    port.latestReport?.target?.buildDisplay?.takeIf { it.isNotBlank() }
                        ?: workspace.targetBinding?.profileId?.takeUnless { it == workspace.id }
                        ?: "Stock firmware for the device receiving the port",
                )
                Text(targetSource ?: port.targetExtractedPath ?: "Choose the local target archive in Acquire.")
                GlassSecondaryButton(onClick = { onOpenStage(StageId.FIRMWARE_ACQUISITION) }) {
                    Text(if (targetSource.isNullOrBlank()) "Select target firmware" else "Review target firmware")
                }
            }
        }
        GlassCard(
            modifier = Modifier.widthIn(min = GlassDimens.OverviewTargetCardWidth).weight(1f),
            contentPadding = Spacing.Medium,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Text("Donor firmware", style = MaterialTheme.typography.titleMedium)
                Text(
                    port.latestReport?.donor?.buildDisplay?.takeIf { it.isNotBlank() }
                        ?: "Select the local firmware archive that supplies the framework.",
                )
                GlassTextField(
                    value = donorPath,
                    onValueChange = { donorPath = it },
                    label = "Donor firmware archive path",
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassPrimaryButton(
                    enabled = coordinator != null && !saving && donorPath.isNotBlank() &&
                        donorPath.trim() != port.donorArchivePath,
                    onClick = {
                        val input = donorPath.trim()
                        scope.launch {
                            saving = true
                            saveError = null
                            try {
                                saveError = coordinator?.updateInputsAndInvalidate(
                                    workspaceId = workspace.id,
                                    donorArchivePath = input,
                                )?.exceptionOrNull()?.message
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) { Text(if (saving) "Saving…" else "Save donor path") }
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun PortOverviewStatus(port: PortingWorkspaceState, onOpenStage: (StageId) -> Unit) {
    val report = port.latestReport
    val blockers = report?.findings.orEmpty().filter { it.severity == PortFindingSeverity.BLOCKING }
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text("Port readiness", style = MaterialTheme.typography.titleMedium)
            Text(port.statusBadge(), style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    report == null -> "Compatibility analysis has not run."
                    blockers.isNotEmpty() -> "${blockers.size} compatibility blocker(s)"
                    port.approvedPartitionPlan.isEmpty() -> "Review and approve the partition plan."
                    else -> "Partition plan approved. Assembled port validation is still required."
                },
            )
            blockers.forEach { finding ->
                GlassBanner(
                    severity = GlassBannerSeverity.ERROR,
                    title = finding.title,
                    description = "${finding.whatWeFound}\n${finding.whatYouCanFix}",
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                GlassPrimaryButton(onClick = { onOpenStage(StageId.PORT_COMPARE_COMPATIBILITY) }) {
                    Text("Open Compatibility Analyzer")
                }
                if (report != null) {
                    GlassSecondaryButton(onClick = { onOpenStage(StageId.PORT_REVIEW_PARTITION_PLAN) }) {
                        Text("Review partition plan")
                    }
                }
            }
        }
    }
}
