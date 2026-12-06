/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.GlassHorizontalDivider
import org.ide.lti.core.designsystem.component.feedback.GlassDialog
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.inputs.TextFieldLeadingSlot
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.component.progress.GlassLoadingStatus
import org.ide.lti.core.designsystem.component.progress.GlassProgressBar
import org.ide.lti.core.designsystem.component.progress.GlassSkeletonList
import org.ide.lti.core.designsystem.component.progress.GlassSpinner
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.generated.resources.Res
import org.ide.lti.core.designsystem.generated.resources.ideToolwindowsRepositories
import org.ide.lti.core.designsystem.icon.AppIcons
import org.ide.lti.core.designsystem.icon.AppIconsRomStages
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.BrandColors
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.PluginThemeColors
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.domain.plugin.IndexEntry
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.InstallState
import org.ide.lti.core.domain.plugin.InstalledRecord
import org.ide.lti.core.domain.plugin.TrustDecision
import org.ide.lti.core.domain.plugin.newestPerPlugin
import org.ide.lti.feature.plugins.components.PluginFooterBar
import org.ide.lti.feature.plugins.components.pluginCardSurface
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun PluginMarketplaceTab(
    source: IndexSource?,
    savedSources: List<IndexSource> = emptyList(),
    showAllSources: Boolean = false,
    urlInput: String,
    entries: List<IndexEntry>,
    installed: List<InstalledRecord>,
    fetchResult: IndexFetchResult?,
    isLoading: Boolean,
    installState: InstallState?,
    searchQuery: String,
    onSearchChange: (String) -> Unit = {},
    onUrlInputChange: (String) -> Unit,
    onConfigureSource: (String, String) -> Unit,
    onSelectSource: (IndexSource?) -> Unit = {},
    onRemoveSource: (String) -> Unit = {},
    onRestoreOfficialSource: () -> Unit = {},
    onRefresh: () -> Unit,
    onNavigateToImport: () -> Unit,
    onInstall: (IndexEntry, TrustDecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingInstallEntry by remember { mutableStateOf<IndexEntry?>(null) }
    var showConfigureModal by remember { mutableStateOf(false) }

    val filtered = entries.filter {
        searchQuery.isBlank() ||
            it.displayName.contains(searchQuery, ignoreCase = true) ||
            it.publisher.contains(searchQuery, ignoreCase = true) ||
            it.id.contains(searchQuery, ignoreCase = true) ||
            it.targetSummary.contains(searchQuery, ignoreCase = true) ||
            it.targets.any { t -> t.contains(searchQuery, ignoreCase = true) } ||
            it.sourceUrl.contains(searchQuery, ignoreCase = true)
    }

    var selectedEntryKey by remember { mutableStateOf<String?>(null) }

    val selectedEntry = resolveMarketplaceSelection(filtered, selectedEntryKey)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.Large, vertical = Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            MarketplaceHeader(
                source = source,
                savedSources = savedSources,
                showAllSources = showAllSources,
                fetchResult = fetchResult,
                isLoading = isLoading,
                onRefresh = onRefresh,
                onOpenConfigure = { showConfigureModal = true },
                searchQuery = searchQuery,
                onSearchChange = onSearchChange,
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                MarketplaceMasterTable(
                    filtered = filtered,
                    selectedEntry = selectedEntry,
                    searchQuery = searchQuery,
                    fetchResult = fetchResult,
                    installed = installed,
                    onSelectEntry = { selectedEntryKey = entrySelectionKey(it) },
                    onNavigateToImport = onNavigateToImport,
                    isLoading = isLoading,
                    modifier = Modifier.weight(1f),
                )

                MarketplaceInspectorPanel(
                    entry = selectedEntry,
                    status = selectedEntry?.let { installStatus(it, installed) },
                    fetchResult = fetchResult,
                    showRepository = showAllSources && savedSources.size > 1,
                    filteredEmpty = filtered.isEmpty(),
                    searchQuery = searchQuery,
                    installState = installState,
                    onInstallClick = { pendingInstallEntry = selectedEntry },
                    modifier = Modifier.width(ComponentSize.PluginInspectorWidth),
                )
            }
        }

        PluginFooterBar(
            message = "Connect to refresh trust and revocation information.",
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                ) {
                    GlassButton(
                        onClick = { showConfigureModal = true },
                        variant = GlassButtonVariant.Standard,
                        shape = GlassShapes.HazeMediumSmall,
                        minHeight = ComponentSize.PluginActionBtnCompactHeight,
                        contentPadding = PaddingValues(
                            horizontal = Spacing.Medium,
                            vertical = Spacing.ExtraSmall,
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                        ) {
                            Icon(
                                painter = AppIcons.SettingsPainterResource(),
                                contentDescription = "Configure sources",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(IconSize.Small),
                            )
                            Text("Configure sources")
                        }
                    }
                    GlassButton(
                        onClick = onNavigateToImport,
                        variant = GlassButtonVariant.Primary,
                        shape = GlassShapes.HazeMediumSmall,
                        minHeight = ComponentSize.PluginActionBtnCompactHeight,
                        contentPadding = PaddingValues(
                            horizontal = Spacing.Medium,
                            vertical = Spacing.ExtraSmall,
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                        ) {
                            Icon(
                                painter = AppIcons.FolderPainterResource(),
                                contentDescription = "Import local package",
                                tint = BrandColors.OnLogoBadge,
                                modifier = Modifier.size(IconSize.Small),
                            )
                            Text("Import local package")
                        }
                    }
                }
            },
        )
    }

    if (showConfigureModal) {
        MarketplaceRepositoriesDialog(
            activeSource = source,
            savedSources = savedSources,
            showAllSources = showAllSources,
            initialUrl = urlInput,
            onUrlChange = onUrlInputChange,
            onSelectSource = onSelectSource,
            onAddOrUpdateSource = onConfigureSource,
            onRemoveSource = onRemoveSource,
            onRestoreOfficialSource = onRestoreOfficialSource,
            onDismiss = { showConfigureModal = false },
        )
    }

    pendingInstallEntry?.let { entry ->
        val missingDeps = remember(entry, installed, entries) {
            unresolvedMarketplaceDependencies(entry, installed, entries)
        }
        MarketplaceTrustDialog(
            entry = entry,
            missingDependencies = missingDeps,
            onDismiss = { pendingInstallEntry = null },
            onConfirmTrust = { decision ->
                onInstall(entry, decision)
                pendingInstallEntry = null
            },
        )
    }
}

@Composable
private fun MarketplaceHeader(
    source: IndexSource?,
    savedSources: List<IndexSource>,
    showAllSources: Boolean,
    fetchResult: IndexFetchResult?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onOpenConfigure: () -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraExtraSmall)) {
            Text(
                text = "Marketplace",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Find and install operation packages for your project.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                Row(
                    modifier = Modifier
                        .clip(GlassShapes.Small)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .glassOutlineBorder(
                            width = StrokeWidth.Hairline,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = AlphaTokens.Faint),
                            shape = GlassShapes.Small,
                        )
                        .clickable(role = Role.Button, onClick = onOpenConfigure)
                        .padding(horizontal = Spacing.SmallMedium, vertical = Spacing.Compact),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Compact),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ideToolwindowsRepositories),
                        contentDescription = "Repository",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(IconSize.Small),
                    )
                    val sourceTitle = if (showAllSources) {
                        "All repositories (${savedSources.size})"
                    } else {
                        source?.label ?: "No catalog configured"
                    }
                    Text(
                        text = "$sourceTitle ▾",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val cacheAgeText = when (fetchResult) {
                    is IndexFetchResult.Cached -> {
                        val elapsedMs = System.currentTimeMillis() - fetchResult.observedAtEpochMs
                        val ageSec = (elapsedMs / 1000).coerceAtLeast(0)
                        if (ageSec < 60) "Cached ${ageSec}s ago" else "Cached ${ageSec / 60}m ago"
                    }

                    is IndexFetchResult.Fetched -> "Updated now"

                    is IndexFetchResult.Failed -> describeIndexFailure(fetchResult.reason)

                    null -> "Not loaded"
                }
                Text(
                    text = cacheAgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onRefresh),
                )

                if (fetchResult is IndexFetchResult.Cached) {
                    GlassChip(label = "Offline")
                }
                if (isLoading) {
                    GlassLoadingStatus("Fetching packages…")
                }
            }

            GlassTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = "Search packages...",
                leading = TextFieldLeadingSlot.Icon(AppIcons.Search),
                modifier = Modifier.width(ComponentSize.PluginInspectorWidth),
            )
        }
    }
}

@Composable
private fun MarketplaceMasterTable(
    filtered: List<IndexEntry>,
    selectedEntry: IndexEntry?,
    searchQuery: String,
    fetchResult: IndexFetchResult?,
    installed: List<InstalledRecord>,
    onSelectEntry: (IndexEntry) -> Unit,
    onNavigateToImport: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .pluginCardSurface(),
    ) {
        if (isLoading && filtered.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassSpinner(modifier = Modifier.size(IconSize.Small))
                    Text(
                        text = "Loading marketplace packages…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GlassProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                GlassSkeletonList(
                    count = 6,
                    hasIcon = true,
                    hasSubtitle = true,
                    hasTrailingBadge = true,
                    titleFractions = listOf(0.35f, 0.48f, 0.28f, 0.52f, 0.40f, 0.32f),
                    subtitleFractions = listOf(0.75f, 0.60f, 0.85f, 0.50f, 0.70f, 0.65f),
                )
            }
        } else if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(Spacing.Large),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
                ) {
                    val emptyText = when {
                        searchQuery.isNotBlank() -> "No packages match '$searchQuery'."
                        fetchResult is IndexFetchResult.Failed ->
                            "Could not load packages: ${describeIndexFailure(fetchResult.reason)}."

                        else -> "No packages available in this source index."
                    }
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GlassButton(
                        onClick = onNavigateToImport,
                        variant = GlassButtonVariant.Standard,
                        shape = GlassShapes.HazeMediumSmall,
                        minHeight = ComponentSize.PluginActionBtnCompactHeight,
                    ) {
                        Text("Import local package (.ltimod)")
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                MarketplaceTableHeader()
                if (isLoading) {
                    GlassProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                }

                val listState = rememberLazyListState()
                GlassVerticalScrollBox(
                    listState = listState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = filtered,
                            key = { idx, e -> "${entrySelectionKey(e)}:$idx" },
                            contentType = { _, _ -> "marketplace_plugin_row" },
                        ) { _, entry ->
                            val isSelected = selectedEntry != null &&
                                entrySelectionKey(entry) == entrySelectionKey(selectedEntry)
                            MarketplaceTableRow(
                                entry = entry,
                                status = installStatus(entry, installed),
                                isSelected = isSelected,
                                onClick = { onSelectEntry(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketplaceTableHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(PluginThemeColors.HeaderBackground)
            .padding(horizontal = Spacing.Medium, vertical = Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Package",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Publisher",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(ComponentSize.ButtonMinWidth * 2),
        )
        Text(
            text = "Version",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(ComponentSize.ButtonMinWidth * 2),
        )
        Spacer(modifier = Modifier.width(ComponentSize.PluginActionBtnCompactWidth + Spacing.Medium))
    }
}

@Composable
private fun getMarketplaceRowIcon(id: String): Painter = when {
    id.contains("hook", ignoreCase = true) || id.contains("framework", ignoreCase = true) ->
        AppIconsRomStages.assemble()

    id.contains("resource", ignoreCase = true) || id.contains("overlay", ignoreCase = true) ->
        AppIconsRomStages.patches()

    else -> AppIcons.FilePainterResource()
}

@Composable
private fun MarketplaceTableRow(
    entry: IndexEntry,
    status: MarketplaceStatus?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowBg = if (isSelected) PluginThemeColors.SelectedRowBackground else Color.Transparent
    val contentTint = if (isSelected) BrandColors.OnLogoBadge else MaterialTheme.colorScheme.onSurfaceVariant
    val titleColor = if (isSelected) BrandColors.OnLogoBadge else MaterialTheme.colorScheme.onSurface
    val subtitleColor = if (isSelected) {
        BrandColors.OnLogoBadge.copy(alpha = AlphaTokens.Hover)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val borderModifier = if (isSelected) {
        Modifier.glassOutlineBorder(
            width = StrokeWidth.Hairline,
            color = PluginThemeColors.SelectedRowBorder,
            shape = GlassShapes.Small,
        )
    } else {
        val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = AlphaTokens.Faint)
        Modifier.drawWithCache {
            val start = Offset(0f, size.height)
            val end = Offset(size.width, size.height)
            val strokeWidth = StrokeWidth.Hairline.toPx()
            onDrawBehind {
                drawLine(
                    color = dividerColor,
                    start = start,
                    end = end,
                    strokeWidth = strokeWidth,
                )
            }
        }
    }

    val rowIcon = getMarketplaceRowIcon(entry.id)
    val versionText = entry.version + status?.let { " · ${it.label}" }.orEmpty()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ComponentSize.PluginTableRowHeight)
            .clip(GlassShapes.Small)
            .then(borderModifier)
            .background(rowBg)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = Spacing.Medium, vertical = Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            Icon(
                painter = rowIcon,
                contentDescription = "Package",
                tint = contentTint,
                modifier = Modifier.size(IconSize.Large),
            )
            Column {
                Text(
                    text = entry.displayName.ifBlank { formatPluginDisplayName(entry.id) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.targetSummary.ifBlank { "No package summary provided." },
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text = entry.publisher,
            style = MaterialTheme.typography.bodySmall,
            color = contentTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ComponentSize.ButtonMinWidth * 2),
        )

        Text(
            text = versionText,
            style = MaterialTheme.typography.bodySmall,
            color = contentTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ComponentSize.ButtonMinWidth * 2),
        )

        GlassButton(
            onClick = onClick,
            variant = GlassButtonVariant.Standard,
            shape = GlassShapes.HazeMediumSmall,
            minWidth = ComponentSize.PluginActionBtnCompactWidth,
            minHeight = ComponentSize.PluginActionBtnCompactHeight,
            contentPadding = PaddingValues(
                horizontal = Spacing.SmallMedium,
                vertical = Spacing.ExtraSmall,
            ),
        ) {
            Text(
                text = "View details",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
        }
    }
}

@Composable
private fun MarketplaceInspectorHeader(entry: IndexEntry) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        Box(
            modifier = Modifier
                .size(ComponentSize.LogoBadgeSize)
                .clip(GlassShapes.MediumSmall)
                .background(PluginThemeColors.SelectedRowBackground)
                .glassOutlineBorder(
                    width = StrokeWidth.Hairline,
                    color = PluginThemeColors.SelectedRowBorder,
                    shape = GlassShapes.HazeMediumSmall,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = AppIcons.FilePainterResource(),
                contentDescription = "Package",
                tint = BrandColors.OnLogoBadge,
                modifier = Modifier.size(IconSize.Large),
            )
        }

        Column {
            Text(
                text = entry.displayName.ifBlank { formatPluginDisplayName(entry.id) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.publisher,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MarketplaceUnverifiedWarningCard() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GlassShapes.MediumSmall)
            .background(PluginThemeColors.WarningBackground)
            .glassOutlineBorder(
                width = StrokeWidth.Hairline,
                color = PluginThemeColors.WarningBorder,
                shape = GlassShapes.HazeMediumSmall,
            )
            .padding(Spacing.Medium),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painter = AppIcons.InfoPainterResource(),
                contentDescription = "Verification warning",
                tint = PluginThemeColors.WarningText,
                modifier = Modifier
                    .size(IconSize.Small)
                    .padding(top = Spacing.ExtraExtraSmall),
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraExtraSmall)) {
                Text(
                    text = "Requires source verification before install.",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = PluginThemeColors.WarningText,
                )
                Text(
                    text = "This package has not been verified in the current offline state. " +
                        "Connect to refresh trust and revocation information.",
                    style = MaterialTheme.typography.labelSmall,
                    color = PluginThemeColors.WarningBody,
                )
            }
        }
    }
}

@Composable
private fun MarketplaceInspectorPanel(
    entry: IndexEntry?,
    status: MarketplaceStatus?,
    fetchResult: IndexFetchResult?,
    showRepository: Boolean,
    filteredEmpty: Boolean,
    searchQuery: String,
    installState: InstallState?,
    onInstallClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isInstalling = installState is InstallState.Downloading || installState is InstallState.Quarantined
    val sourceVerified = marketplaceSourceIsVerified(fetchResult)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .pluginCardSurface(),
    ) {
        if (entry == null) {
            MarketplaceEmptyInspectorPlaceholder(filteredEmpty = filteredEmpty, searchQuery = searchQuery)
        } else {
            MarketplaceInspectorDetails(
                entry = entry,
                status = status,
                sourceVerified = sourceVerified,
                showRepository = showRepository,
                isInstalling = isInstalling,
                onInstallClick = onInstallClick,
            )
        }
    }
}

@Composable
private fun MarketplaceEmptyInspectorPlaceholder(filteredEmpty: Boolean, searchQuery: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(Spacing.Large),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (filteredEmpty && searchQuery.isNotBlank()) {
                "No packages match '$searchQuery'."
            } else {
                "Select a package to inspect details."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MarketplaceInspectorDetails(
    entry: IndexEntry,
    status: MarketplaceStatus?,
    sourceVerified: Boolean,
    showRepository: Boolean,
    isInstalling: Boolean,
    onInstallClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Spacing.Large),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        MarketplaceInspectorHeader(entry = entry)

        Text(
            text = entry.targetSummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        GlassHorizontalDivider(specular = true)

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            MarketplacePropertyRow(
                label = "Version",
                value = entry.version + status?.let { " · ${it.label}" }.orEmpty(),
            )
            GlassHorizontalDivider(specular = true)
            MarketplacePropertyRow(
                label = "SDK compatibility",
                value = entry.sdkApiRange.ifBlank { "Not declared" },
            )
            GlassHorizontalDivider(specular = true)
            MarketplacePropertyRow(
                label = if (entry.fileSha256 != null) "File SHA-256" else "Content digest",
                value = (entry.fileSha256 ?: entry.contentDigest).ifBlank { "Not declared" },
            )
            GlassHorizontalDivider(specular = true)
            MarketplacePropertyRow(
                label = "Signature identity",
                value = entry.signatureIdentity ?: "Unsigned",
            )
            GlassHorizontalDivider(specular = true)
            MarketplacePropertyRow(
                label = "Revocation status",
                value = if (entry.revoked) "Revoked" else "Not marked revoked",
            )
            if (entry.dependencies.isNotEmpty()) {
                GlassHorizontalDivider(specular = true)
                MarketplacePropertyRow(
                    label = "Dependencies",
                    value = entry.dependencies.joinToString(),
                )
            }
            if (showRepository && entry.sourceUrl.isNotBlank()) {
                GlassHorizontalDivider(specular = true)
                MarketplacePropertyRow(
                    label = "Repository",
                    value = sourceLabel("", entry.sourceUrl),
                )
            }
        }

        if (!sourceVerified) {
            MarketplaceUnverifiedWarningCard()
        }

        if (sourceVerified) {
            Spacer(modifier = Modifier.weight(1f))

            GlassButton(
                onClick = onInstallClick,
                enabled = status?.installedThis != true,
                loading = isInstalling,
                variant = GlassButtonVariant.Primary,
                shape = GlassShapes.HazeMediumSmall,
                minHeight = ComponentSize.PluginActionBtnHeight,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        isInstalling -> "Installing..."
                        status?.installedThis == true -> status.label
                        status?.update == true -> "Update to ${entry.version}"
                        else -> "Install package"
                    },
                )
            }
        }
    }
}

@Composable
private fun MarketplacePropertyRow(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.ExtraExtraSmall),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MarketplaceTrustDialog(
    entry: IndexEntry,
    missingDependencies: List<IndexEntry>,
    onDismiss: () -> Unit,
    onConfirmTrust: (TrustDecision) -> Unit,
) {
    GlassDialog(
        title = "Install Package: ${entry.displayName.ifBlank { entry.id }}",
        onDismissRequest = onDismiss,
        confirmButton = {
            GlassButton(
                onClick = { onConfirmTrust(TrustDecision.TRUSTED_UNVERIFIED) },
                variant = GlassButtonVariant.Primary,
            ) {
                Text("Confirm and Install")
            }
        },
        dismissButton = {
            GlassButton(onClick = onDismiss, variant = GlassButtonVariant.Standard) {
                Text("Cancel")
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            Text(
                text = "Publisher: ${entry.publisher}\nVersion: ${entry.version}\nTarget: ${entry.targetSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (missingDependencies.isNotEmpty()) {
                Text(
                    text = "Required packages also installed from this repository:\n" +
                        missingDependencies.joinToString("\n") { dep ->
                            "• ${dep.displayName.ifBlank { dep.id }} (${dep.version})"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "The publisher is not verified. Install only packages from sources you trust: a package " +
                    "can change your build output and the device it is flashed to.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** An entry against what is installed: this very version, or an update from the [label]'s older one. */
internal data class MarketplaceStatus(val label: String, val installedThis: Boolean, val update: Boolean)

/** Null when no version of the entry's plugin is installed. */
internal fun installStatus(entry: IndexEntry, installed: List<InstalledRecord>): MarketplaceStatus? {
    val versions = installed.filter {
        it.identity.publisher == entry.publisher && it.identity.id == entry.id && !it.archived
    }.map { it.identity.version }
    val newestInstalled = versions.takeIf { it.isNotEmpty() }?.let { newestPerPlugin(it, { "" }) { v -> v }.single() }
    val entryIsNewer = newestInstalled != null &&
        newestPerPlugin(listOf(newestInstalled, entry.version), { "" }) { it }.single() == entry.version
    return when {
        newestInstalled == null -> null
        entry.version in versions -> MarketplaceStatus("Installed", installedThis = true, update = false)
        entryIsNewer -> MarketplaceStatus("Update from $newestInstalled", installedThis = false, update = true)
        else -> MarketplaceStatus("$newestInstalled installed", installedThis = true, update = false)
    }
}
