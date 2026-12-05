/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.configuration

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.actions.GlassPrimaryButton
import org.ide.lti.core.designsystem.component.actions.GlassTextButton
import org.ide.lti.core.designsystem.component.display.GlassCard
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.GlassHorizontalDivider
import org.ide.lti.core.designsystem.component.display.GlassVerticalDivider
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.feedback.GlassDialog
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.layout.GlassTopBar
import org.ide.lti.core.designsystem.component.layout.TopBarNavigation
import org.ide.lti.core.designsystem.component.navigation.GlassTabBar
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SupportedBuildSpec
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ProfilesLibraryScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfilesLibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProfilesLibraryScreenContent(
        state = state,
        onBackClick = onBackClick,
        onSelectTab = viewModel::selectTab,
        onSelectModding = viewModel::selectModdingProfile,
        onSelectPorting = viewModel::selectPortingProfile,
        onUpdateModding = viewModel::updateEditingModding,
        onUpdatePorting = viewModel::updateEditingPorting,
        onCreateModding = viewModel::createNewModdingProfile,
        onCreateDraftPorting = viewModel::createDraftPortingProfile,
        onDuplicate = viewModel::duplicateSelected,
        onSaveRevision = viewModel::saveSelectedAsNewRevision,
        onExportJson = viewModel::exportSelectedJson,
        onImportJson = viewModel::importProfileJson,
        onDismissExport = viewModel::dismissExportPreview,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilesLibraryScreenContent(
    state: ProfilesLibraryUiState,
    onBackClick: () -> Unit,
    onSelectTab: (ProfilesLibraryTab) -> Unit,
    onSelectModding: (String) -> Unit,
    onSelectPorting: (String) -> Unit,
    onUpdateModding: (RomModdingProfile) -> Unit,
    onUpdatePorting: (RomPortingProfile) -> Unit,
    onCreateModding: () -> Unit,
    onCreateDraftPorting: () -> Unit,
    onDuplicate: () -> Unit,
    onSaveRevision: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: (String) -> Unit,
    onDismissExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showImportDialog by remember { mutableStateOf(false) }

    ProfileImportExportDialogs(
        showImportDialog = showImportDialog,
        exportedJsonPreview = state.exportedJsonPreview,
        onDismissImport = { showImportDialog = false },
        onImportJson = { jsonText ->
            onImportJson(jsonText)
            showImportDialog = false
        },
        onDismissExport = onDismissExport,
    )

    Column(modifier = modifier.fillMaxSize()) {
        GlassTopBar(
            navigation = TopBarNavigation.Back(onBackClick),
            centerContent = {
                Text(
                    text = "ROM Profiles Library",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            drawOwnChrome = true,
        )

        GlassTabBar(
            tabs = ProfilesLibraryTab.entries.map { it.title },
            selectedIndex = state.activeTab.ordinal,
            onTabSelected = { idx -> onSelectTab(ProfilesLibraryTab.entries[idx]) },
            modifier = Modifier.fillMaxWidth(),
        )

        GlassHorizontalDivider(specular = true)

        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier
                    .width(ComponentSize.ConfigurationSidebarWidth)
                    .fillMaxHeight()
                    .padding(Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                    verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                ) {
                    if (state.activeTab == ProfilesLibraryTab.ROM_MODDING) {
                        GlassButton(variant = GlassButtonVariant.Primary, onClick = onCreateModding) {
                            Text("New Modding")
                        }
                    } else {
                        GlassButton(variant = GlassButtonVariant.Primary, onClick = onCreateDraftPorting) {
                            Text("New Draft Port")
                        }
                    }
                    GlassButton(variant = GlassButtonVariant.Secondary, onClick = onDuplicate) {
                        Text("Duplicate")
                    }
                    GlassButton(variant = GlassButtonVariant.Standard, onClick = { showImportDialog = true }) {
                        Text("Import")
                    }
                    GlassButton(variant = GlassButtonVariant.Standard, onClick = onExportJson) {
                        Text("Export")
                    }
                }
                GlassHorizontalDivider()
                val scroll = rememberScrollState()
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                ) {
                    if (state.activeTab == ProfilesLibraryTab.ROM_MODDING) {
                        state.moddingProfiles.forEach { profile ->
                            val draftSuffix = if (profile.isDraft) " • Draft" else ""
                            ProfileListRow(
                                title = profile.name,
                                subtitle = "${profile.targetModel} • rev ${profile.revision}$draftSuffix",
                                selected = profile.id == state.selectedModdingId,
                                onClick = { onSelectModding(profile.id) },
                            )
                        }
                    } else {
                        state.portingProfiles.forEach { profile ->
                            val draftSuffix = if (profile.isDraft) " • Draft" else ""
                            ProfileListRow(
                                title = profile.name,
                                subtitle = "${profile.targetCodename} <- ${profile.donorModel} • " +
                                    "rev ${profile.revision}$draftSuffix",
                                selected = profile.id == state.selectedPortingId,
                                onClick = { onSelectPorting(profile.id) },
                            )
                        }
                    }
                }
            }

            GlassVerticalDivider(specular = true)

            val detailScroll = rememberScrollState()
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                state.statusMessage?.let { msg ->
                    GlassBanner(
                        severity = GlassBannerSeverity.INFO,
                        title = msg,
                        modifier = Modifier.padding(Spacing.Small),
                    )
                }
                state.errorMessage?.let { err ->
                    GlassBanner(
                        severity = GlassBannerSeverity.ERROR,
                        title = err,
                        modifier = Modifier.padding(Spacing.Small),
                    )
                }
                GlassVerticalScrollBox(
                    scrollState = detailScroll,
                    modifier = Modifier.weight(1f).padding(Spacing.Medium),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(detailScroll),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
                    ) {
                        if (state.activeTab == ProfilesLibraryTab.ROM_MODDING) {
                            state.editingModding?.let { profile ->
                                ModdingProfileInspector(profile = profile, onUpdate = onUpdateModding)
                            }
                        } else {
                            state.editingPorting?.let { profile ->
                                PortingProfileInspector(profile = profile, onUpdate = onUpdatePorting)
                            }
                        }
                    }
                }
                GlassHorizontalDivider(specular = true)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.Medium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    GlassPrimaryButton(onClick = onSaveRevision) {
                        Text("Save New Revision")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileImportExportDialogs(
    showImportDialog: Boolean,
    exportedJsonPreview: String?,
    onDismissImport: () -> Unit,
    onImportJson: (String) -> Unit,
    onDismissExport: () -> Unit,
) {
    var importText by remember { mutableStateOf("") }
    if (showImportDialog) {
        GlassDialog(
            onDismissRequest = onDismissImport,
            title = "Import Declarative Profile JSON",
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    Text(
                        text = "Paste an exported profile bundle (configuration and build references only).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GlassTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        placeholder = "{\"schemaVersion\":1,...}",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                GlassPrimaryButton(
                    onClick = {
                        onImportJson(importText)
                        importText = ""
                    },
                ) { Text("Import") }
            },
            dismissButton = {
                GlassTextButton(onClick = onDismissImport) { Text("Cancel") }
            },
        )
    }

    exportedJsonPreview?.let { exported ->
        GlassDialog(
            onDismissRequest = onDismissExport,
            title = "Exported Declarative Profile JSON",
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    Text(
                        text = "Signing keys, credentials, and local firmware paths are omitted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GlassTextField(
                        value = exported,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                GlassPrimaryButton(onClick = onDismissExport) { Text("Done") }
            },
        )
    }
}

@Composable
private fun ProfileListRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GlassShapes.Small)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = AlphaTokens.Hover)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = AlphaTokens.Faint)
                },
            )
            .glassOutlineBorder(
                width = StrokeWidth.Hairline,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = AlphaTokens.Faint)
                },
                shape = GlassShapes.Small,
            )
            .clickable(onClick = onClick)
            .padding(Spacing.SmallMedium),
        verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModdingProfileInspector(profile: RomModdingProfile, onUpdate: (RomModdingProfile) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Device & Firmware",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            GlassTextField(
                value = profile.name,
                onValueChange = { onUpdate(profile.copy(name = it)) },
                placeholder = "Profile name",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                GlassTextField(
                    value = profile.targetModel,
                    onValueChange = { onUpdate(profile.copy(targetModel = it)) },
                    placeholder = "Target model",
                    modifier = Modifier.weight(1f),
                )
                GlassTextField(
                    value = profile.codename,
                    onValueChange = { onUpdate(profile.copy(codename = it)) },
                    placeholder = "Codename",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                GlassTextField(
                    value = profile.socPlatform,
                    onValueChange = { onUpdate(profile.copy(socPlatform = it)) },
                    placeholder = "SoC / Platform",
                    modifier = Modifier.weight(1f),
                )
                GlassTextField(
                    value = profile.debloatPresetName,
                    onValueChange = { onUpdate(profile.copy(debloatPresetName = it)) },
                    placeholder = "Debloat preset",
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "Regions: ${profile.allowedRegions.joinToString()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Supported Builds:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            profile.supportedBuilds.forEach { b ->
                val display = b.buildDisplay.ifBlank { b.buildId }
                Text(
                    text = "• ${b.model} / ${b.regionOrCsc} • Android ${b.androidVersion} (API ${b.apiLevel}) • " +
                        display,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Filesystem, Layout & Output",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                listOf("erofs", "ext4").forEach { fs ->
                    GlassChip(
                        label = "FS: $fs",
                        selected = profile.filesystem == fs,
                        onClick = { onUpdate(profile.copy(filesystem = fs)) },
                    )
                }
                GlassChip(
                    label = if (profile.hasStandaloneSystemExt) "system_ext: standalone" else "system_ext: folded",
                    selected = profile.hasStandaloneSystemExt,
                    onClick = { onUpdate(profile.copy(hasStandaloneSystemExt = !profile.hasStandaloneSystemExt)) },
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                org.ide.lti.core.model.workspace.PackageType.entries.forEach { pkgType ->
                    GlassChip(
                        label = "Output: ${pkgType.name}",
                        selected = profile.output.packageType == pkgType,
                        onClick = { onUpdate(profile.copy(output = profile.output.copy(packageType = pkgType))) },
                    )
                }
            }
            Text(
                text = "Partitions: ${profile.targetPartitions.joinToString()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Tested Evidence (${profile.testedEvidence.size} records)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun PortingProfileInspector(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    PortingTargetDonorCard(profile = profile, onUpdate = onUpdate)
    PortingRulesAndAdaptationsCard(profile = profile, onUpdate = onUpdate)
    PortingEvidenceCard(profile = profile)
}

@Composable
private fun PortingTargetDonorCard(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Target & Donor Pairing",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            GlassTextField(
                value = profile.name,
                onValueChange = { onUpdate(profile.copy(name = it)) },
                placeholder = "Porting profile name",
                modifier = Modifier.fillMaxWidth(),
            )
            PortingTargetFieldsRow(profile = profile, onUpdate = onUpdate)
            PortingDonorFieldsRow(profile = profile, onUpdate = onUpdate)
            PortingSkuFieldsRow(profile = profile, onUpdate = onUpdate)
            PortingSupportedBuildsList(title = "Supported Target Builds:", builds = profile.supportedTargetBuilds)
            PortingSupportedBuildsList(title = "Supported Donor Builds:", builds = profile.supportedDonorBuilds)
        }
    }
}

@Composable
private fun PortingTargetFieldsRow(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        GlassTextField(
            value = profile.targetModel,
            onValueChange = { onUpdate(profile.copy(targetModel = it)) },
            placeholder = "Target model",
            modifier = Modifier.weight(1f),
        )
        GlassTextField(
            value = profile.targetCodename,
            onValueChange = { onUpdate(profile.copy(targetCodename = it)) },
            placeholder = "Target codename",
            modifier = Modifier.weight(1f).testTag("PortingTargetCodenameField"),
        )
        GlassTextField(
            value = profile.targetPlatform,
            onValueChange = { onUpdate(profile.copy(targetPlatform = it)) },
            placeholder = "Target platform",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PortingDonorFieldsRow(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        GlassTextField(
            value = profile.donorModel,
            onValueChange = { onUpdate(profile.copy(donorModel = it)) },
            placeholder = "Donor model",
            modifier = Modifier.weight(1f),
        )
        GlassTextField(
            value = profile.donorDeviceName,
            onValueChange = { onUpdate(profile.copy(donorDeviceName = it)) },
            placeholder = "Donor device / codename",
            modifier = Modifier.weight(1f),
        )
        GlassTextField(
            value = profile.donorFirmwareFamily,
            onValueChange = { onUpdate(profile.copy(donorFirmwareFamily = it)) },
            placeholder = "Donor family",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PortingSkuFieldsRow(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        GlassTextField(
            value = profile.expectedVendorSkus.joinToString(", "),
            onValueChange = { raw ->
                val parsed = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                onUpdate(profile.copy(expectedVendorSkus = parsed))
            },
            placeholder = "Expected Vendor SKUs",
            modifier = Modifier.weight(1f),
        )
        GlassTextField(
            value = profile.expectedOdmSkus.joinToString(", "),
            onValueChange = { raw ->
                val parsed = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                onUpdate(profile.copy(expectedOdmSkus = parsed))
            },
            placeholder = "Expected ODM SKUs",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PortingSupportedBuildsList(title: String, builds: List<SupportedBuildSpec>) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
    )
    builds.forEach { b ->
        Text(
            text = "• ${b.model} / ${b.regionOrCsc} • API ${b.apiLevel} • ${b.buildDisplay}",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortingRulesAndAdaptationsCard(profile: RomPortingProfile, onUpdate: (RomPortingProfile) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Partition Rules & Ordered Adaptations",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                org.ide.lti.core.model.profile.SystemExtLayoutRule.entries.forEach { layout ->
                    GlassChip(
                        label = "system_ext: ${layout.name}",
                        selected = profile.systemExtLayout == layout,
                        onClick = { onUpdate(profile.copy(systemExtLayout = layout)) },
                    )
                }
            }
            profile.partitionRules.forEach { rule ->
                Text(
                    text = "• ${rule.partition} (${rule.origin.name}) -> ${rule.mountPath} " +
                        "[${rule.metadataSource.name}]",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            profile.adaptations.sortedBy { it.orderIndex }.forEach { step ->
                val stateLabel = when {
                    step.required -> "Mandatory"
                    step.enabled -> "On"
                    else -> "Off"
                }
                GlassChip(
                    label = "${step.orderIndex}. [${step.layer.name}] ${step.name} ($stateLabel)",
                    selected = step.enabled,
                    enabled = !step.required,
                    onClick = {
                        val updatedSteps = profile.adaptations.map { s ->
                            if (s.id == step.id && !s.required) {
                                s.copy(enabled = !s.enabled)
                            } else {
                                s
                            }
                        }
                        onUpdate(profile.copy(adaptations = updatedSteps))
                    },
                )
            }
        }
    }
}

@Composable
private fun PortingEvidenceCard(profile: RomPortingProfile) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.Medium) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(
                text = "Verified Combinations & Evidence",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (profile.verifiedCombinations.isEmpty()) {
                Text(
                    text = "No verified combinations recorded yet · Boot unverified",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                profile.verifiedCombinations.forEach { ev ->
                    val donor = ev.donorBuildDisplay ?: "Donor"
                    Text(
                        text = "• ${ev.targetBuildDisplay} <- $donor " +
                            "(${ev.vendorSku}/${ev.odmSku}): ${ev.formattedBadge()}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
