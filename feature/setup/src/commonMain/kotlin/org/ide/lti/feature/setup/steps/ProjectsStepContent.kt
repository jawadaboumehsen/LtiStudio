/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.setup.steps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.ide.lti.core.designsystem.component.actions.GlassIconButton
import org.ide.lti.core.designsystem.component.actions.GlassPrimaryButton
import org.ide.lti.core.designsystem.component.actions.GlassSecondaryButton
import org.ide.lti.core.designsystem.component.actions.GlassTextButton
import org.ide.lti.core.designsystem.component.display.GlassCard
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.GlassEmptyState
import org.ide.lti.core.designsystem.component.display.GlassEmptyStateOrientation
import org.ide.lti.core.designsystem.component.display.GlassHorizontalDivider
import org.ide.lti.core.designsystem.component.display.rememberCopyToClipboard
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerAction
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.inputs.TextFieldLeadingSlot
import org.ide.lti.core.designsystem.component.inputs.TextFieldTrailingSlot
import org.ide.lti.core.designsystem.component.layout.GlassRole
import org.ide.lti.core.designsystem.component.layout.glassContainer
import org.ide.lti.core.designsystem.component.layout.glassSurface
import org.ide.lti.core.designsystem.component.navigation.GlassDropdownMenu
import org.ide.lti.core.designsystem.component.navigation.GlassDropdownMenuDivider
import org.ide.lti.core.designsystem.component.navigation.GlassDropdownMenuItem
import org.ide.lti.core.designsystem.component.progress.GlassLoadingStatus
import org.ide.lti.core.designsystem.component.progress.GlassProgressBar
import org.ide.lti.core.designsystem.component.progress.GlassSkeletonList
import org.ide.lti.core.designsystem.component.progress.GlassSpinner
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.component.tooltip.GlassTooltipArea
import org.ide.lti.core.designsystem.icon.AppIcons
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.SetupTokens
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.designsystem.theme.codeFontFamily
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.feature.setup.PendingWorkspaceRequest
import org.ide.lti.feature.setup.ProjectsHeaderStatusPresentation
import org.ide.lti.feature.setup.SetupPresentationMapper
import org.ide.lti.feature.setup.SetupUiActions
import org.ide.lti.feature.setup.SetupUiState
import org.ide.lti.feature.setup.WorkspaceAction

/**
 * Workspaces destination content for Setup (US1 - Workspaces, P1 MVP).
 *
 * Implements Apple-inspired clean developer experience:
 * - Title + New/Open toolbar with shortcut hints (Ctrl+N, Ctrl+O).
 * - Labeled search field with clear action and shortcut hint (Ctrl+F).
 * - Virtualized recents list with target device badge, relative timestamps, selection, and context menu.
 * - Distinct empty state and no-match state.
 * - Strict design-system token discipline using SetupTokens (zero raw dp/Color/alpha literals).
 * - No global target switch, fake clone, or staging actions (FR-001, FR-002, FR-003, FR-011).
 */
@Composable
fun ProjectsStepContent(
    state: SetupUiState,
    actions: SetupUiActions,
    modifier: Modifier = Modifier,
    onNavigateToEnvironment: () -> Unit = {},
    searchFocusRequester: FocusRequester = remember { FocusRequester() },
    focusSearchOnMount: Boolean = false,
    lazyListState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    var area by rememberSaveable { mutableStateOf(WorkspaceWorkflowKind.ROM_MODDING) }
    val visibleProjects = remember(state.filteredProjects, area) {
        state.filteredProjects.filter { it.workflowKind == area }
    }
    val areaCount = state.recentProjects.count { it.workflowKind == area }
    val createInArea = if (area == WorkspaceWorkflowKind.ROM_PORTING) {
        actions.onCreatePortingWorkspace
    } else {
        actions.onCreateModdingWorkspace
    }
    val copyToClipboard = rememberCopyToClipboard()
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        // Decided once, deterministically, on mount: honor a caller's pending Ctrl+F
        // search-focus intent (set right before switching to this destination) instead
        // of racing it against this composable's own default root-focus grab.
        if (focusSearchOnMount) {
            searchFocusRequester.requestFocus()
        } else {
            rootFocusRequester.requestFocus()
        }
    }

    Column(
        modifier = modifier
            .widthIn(max = SetupTokens.ContentMaxWidth)
            .fillMaxWidth()
            .fillMaxHeight()
            .focusRequester(rootFocusRequester)
            .focusable()
            .onKeyEvent { event -> handleWorkspaceKeyEvent(event, actions, searchFocusRequester, createInArea) }
            .padding(
                start = Spacing.ScreenHorizontal,
                end = Spacing.ScreenHorizontal,
                top = Spacing.ScreenVertical,
                bottom = Spacing.ScreenVertical,
            ),
        verticalArrangement = Arrangement.spacedBy(Spacing.SectionGap),
    ) {
        // 1. Title + New/Open Toolbar Row, with the live environment check summarized in one line so
        // browsing projects never hides that verification is still running or needs attention.
        val headerStatus = SetupPresentationMapper.mapProjectsHeaderStatus(state.toolchainSetupState)
        WorkspaceHeaderSection(
            onOpenProfiles = actions.onOpenProfiles,
            onOpenFolder = actions.onOpenFolder,
            headerStatus = headerStatus,
            onNavigateToEnvironment = onNavigateToEnvironment,
        )

        WorkspaceAreaCards(
            area = area,
            onSelect = { area = it },
            onCreateModding = actions.onCreateModdingWorkspace,
            onCreatePorting = actions.onCreatePortingWorkspace,
        )

        GlassHorizontalDivider()

        state.workspaceError?.let { error ->
            GlassBanner(
                severity = GlassBannerSeverity.ERROR,
                title = workspaceErrorTitle(error.action),
                description = error.reason + (error.workspacePath?.let { " ($it)" } ?: ""),
                primaryAction = error.retryAction?.let { retry ->
                    GlassBannerAction(
                        label = "Retry",
                        onClick = retry,
                    )
                },
                onDismiss = actions.onDismissWorkspaceError,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        WorkspacePendingRequestBanner(
            pendingRequest = state.pendingWorkspaceRequest,
            onCancel = actions.onCancelPendingWorkspaceRequest,
        )

        if (state.openingWorkspace) {
            GlassLoadingStatus("Opening workspace…")
            GlassProgressBar(
                progress = null,
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.ExtraSmall),
            )
        }

        // 2. Recent Workspaces Header & Labeled Search
        WorkspaceSearchSection(
            searchQuery = state.searchQuery,
            onSearchQueryChange = actions.onSearchQueryChange,
            totalCount = areaCount,
            shownCount = visibleProjects.size,
            searchFocusRequester = searchFocusRequester,
        )

        // 3. Virtualized Recents List / Distinct Empty State
        if (state.projectsLoading && state.recentProjects.isEmpty()) {
            WorkspaceListLoadingSkeleton()
        } else if (visibleProjects.isEmpty()) {
            WorkspaceEmptyStateSection(searchQuery = state.searchQuery)
        } else {
            if (state.projectsLoading) {
                GlassProgressBar(progress = null, modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.Small))
            }
            val pendingRecentId = (state.pendingWorkspaceRequest as? PendingWorkspaceRequest.OpenRecent)
                ?.project?.workspaceId
            GlassVerticalScrollBox(
                listState = lazyListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassContainer(scrollState = lazyListState),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Small),
                ) {
                    items(
                        items = visibleProjects,
                        key = { it.workspaceId },
                        contentType = { "workspace_row" },
                    ) { project ->
                        WorkspaceRowItem(
                            project = project,
                            isSelected = state.selectedWorkspaceId == project.workspaceId,
                            isPendingOpen = pendingRecentId == project.workspaceId,
                            onSelect = { actions.onSelectWorkspace(project.workspaceId) },
                            onOpen = { actions.onRecentProjectClick(project) },
                            onRemove = { actions.onRemoveRecentProject(project.workspaceId) },
                            onCopyPath = {
                                copyToClipboard(project.path)
                            },
                            onCancelPendingOpen = actions.onCancelPendingWorkspaceRequest,
                        )
                    }
                }
            }
        }
    }
}

private fun handleWorkspaceKeyEvent(
    event: KeyEvent,
    actions: SetupUiActions,
    searchFocusRequester: FocusRequester,
    onCreateWorkspace: () -> Unit,
): Boolean {
    if (event.type == KeyEventType.KeyDown && event.isCtrlPressed) {
        return when (event.key) {
            Key.N -> {
                onCreateWorkspace()
                true
            }

            Key.O -> {
                actions.onOpenFolder()
                true
            }

            Key.F -> {
                searchFocusRequester.requestFocus()
                true
            }

            else -> false
        }
    }
    return false
}

@Composable
private fun WorkspacePendingRequestBanner(pendingRequest: PendingWorkspaceRequest?, onCancel: () -> Unit) {
    val pendingPath = (pendingRequest as? PendingWorkspaceRequest.OpenPath)?.path ?: return
    GlassLoadingStatus("Opening directory after checks…")
    GlassBanner(
        severity = GlassBannerSeverity.INFO,
        title = "Opening Directory",
        description = "Opening $pendingPath once environment verification completes.",
        primaryAction = GlassBannerAction(
            label = "Cancel",
            onClick = onCancel,
        ),
        onDismiss = onCancel,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WorkspaceListLoadingSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSpinner(modifier = Modifier.size(IconSize.Small))
            Text(
                "Loading recent workspaces…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = FontSize.BodySmall,
            )
        }
        GlassProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
        GlassSkeletonList(count = 3, hasIcon = true, hasSubtitle = true, hasTrailingBadge = true)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WorkspaceRowItem(
    project: RecentProject,
    isSelected: Boolean,
    isPendingOpen: Boolean = false,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onCopyPath: () -> Unit,
    onCancelPendingOpen: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var isMenuExpanded by remember { mutableStateOf(false) }

    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }

    val glassRole = if (isSelected) GlassRole.FloatingControl else GlassRole.Shell

    Box(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface(
                role = glassRole,
                shape = GlassShapes.HazeCard,
                drawBorder = true,
                borderColor = borderColor,
                borderWidth = if (isSelected) StrokeWidth.Focused else StrokeWidth.Standard,
            )
            .onPointerEvent(PointerEventType.Press) { event ->
                if (event.button == PointerButton.Secondary) {
                    isMenuExpanded = true
                }
            }
            .clickable(onClick = {
                onSelect()
                onOpen()
            })
            .padding(horizontal = Spacing.Medium, vertical = Spacing.SmallMedium),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                Box(
                    modifier = Modifier
                        .size(ComponentSize.SidePanelRailButtonSize)
                        .clip(GlassShapes.Medium)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = AlphaTokens.Glow)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = AppIcons.FolderPainterResource(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(IconSize.Medium),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(Spacing.ExtraExtraSmall),
                ) {
                    Text(
                        text = project.name,
                        fontSize = SetupTokens.TextSection,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = project.path,
                        fontSize = SetupTokens.TextMetadata,
                        fontFamily = codeFontFamily(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                GlassChip(
                    label = project.workflowKind.displayName,
                    selected = project.workflowKind == org.ide.lti.core.model.profile.WorkspaceWorkflowKind.ROM_PORTING,
                )
                project.targetDisplayName?.takeIf { it.isNotBlank() }?.let { targetName ->
                    GlassChip(
                        label = targetName,
                        selected = false,
                    )
                }
                project.readinessSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                    GlassChip(
                        label = summary,
                        selected = false,
                    )
                }
                if (project.targetBinding == null) {
                    GlassChip(
                        label = "Needs target",
                        selected = false,
                    )
                }
                if (isPendingOpen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                    ) {
                        GlassLoadingStatus("Opening after checks…")
                        GlassTextButton(
                            onClick = onCancelPendingOpen,
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                GlassChip(
                    label = formatRelativeTime(project.lastOpened),
                    selected = false,
                )

                WorkspaceRowActionMenu(
                    isMenuExpanded = isMenuExpanded,
                    onMenuExpandedChange = { isMenuExpanded = it },
                    onOpen = onOpen,
                    onCopyPath = onCopyPath,
                    onRemove = onRemove,
                )

                GlassTooltipArea(tooltipText = "Remove from Recents") {
                    GlassIconButton(
                        icon = AppIcons.Close,
                        onClick = onRemove,
                        size = ComponentSize.PanelHeaderAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkspaceRowActionMenu(
    isMenuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onCopyPath: () -> Unit,
    onRemove: () -> Unit,
) {
    Box {
        GlassTooltipArea(tooltipText = "More actions") {
            GlassIconButton(
                icon = AppIcons.MoreVert,
                onClick = { onMenuExpandedChange(true) },
                size = ComponentSize.PanelHeaderAction,
            )
        }

        GlassDropdownMenu(
            expanded = isMenuExpanded,
            onDismissRequest = { onMenuExpandedChange(false) },
            showSelectionGutter = false,
        ) {
            GlassDropdownMenuItem(
                text = "Open Workspace",
                leadingIcon = {
                    Icon(
                        painter = AppIcons.FolderOpenPainterResource(),
                        contentDescription = null,
                        modifier = Modifier.size(IconSize.Small),
                    )
                },
                onClick = {
                    onMenuExpandedChange(false)
                    onOpen()
                },
            )
            GlassDropdownMenuItem(
                text = "Copy Path",
                leadingIcon = {
                    Icon(
                        painter = AppIcons.CopyPainterResource(),
                        contentDescription = null,
                        modifier = Modifier.size(IconSize.Small),
                    )
                },
                onClick = {
                    onMenuExpandedChange(false)
                    onCopyPath()
                },
            )
            GlassDropdownMenuDivider()
            GlassDropdownMenuItem(
                text = "Remove from Recents",
                leadingIcon = {
                    Icon(
                        painter = AppIcons.DeletePainterResource(),
                        contentDescription = null,
                        modifier = Modifier.size(IconSize.Small),
                    )
                },
                destructive = true,
                onClick = {
                    onMenuExpandedChange(false)
                    onRemove()
                },
            )
        }
    }
}

private fun workspaceErrorTitle(action: WorkspaceAction): String = when (action) {
    WorkspaceAction.OPEN -> "Failed to open workspace"
    WorkspaceAction.CREATE -> "Failed to create workspace"
    WorkspaceAction.REMOVE -> "Failed to remove workspace"
    WorkspaceAction.BROWSE -> "Failed to browse workspaces"
}

private fun formatRelativeTime(instant: Instant): String {
    val now = Clock.System.now()
    val duration = now - instant
    return when {
        duration.inWholeMinutes < 1 -> "Just now"
        duration.inWholeMinutes < 60 -> "${duration.inWholeMinutes}m ago"
        duration.inWholeHours < 24 -> "${duration.inWholeHours}h ago"
        duration.inWholeDays < 7 -> "${duration.inWholeDays}d ago"
        else -> "${duration.inWholeDays / 7}w ago"
    }
}

@Composable
private fun WorkspaceHeaderSection(
    onOpenProfiles: () -> Unit,
    onOpenFolder: () -> Unit,
    modifier: Modifier = Modifier,
    headerStatus: ProjectsHeaderStatusPresentation? = null,
    onNavigateToEnvironment: () -> Unit = {},
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.padding(end = Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
        ) {
            Text(
                text = "Workspaces",
                fontSize = SetupTokens.TextTitle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Choose a workflow to see its workspaces",
                fontSize = SetupTokens.TextBody,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (headerStatus?.statusText != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                ) {
                    Text(
                        text = headerStatus.statusText,
                        fontSize = SetupTokens.TextMetadata,
                        color = if (headerStatus.isNeedsSetup) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (headerStatus.actionLabel != null) {
                        GlassPrimaryButton(
                            onClick = onNavigateToEnvironment,
                        ) {
                            Text(
                                text = headerStatus.actionLabel,
                                fontSize = SetupTokens.TextMetadata,
                            )
                        }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSecondaryButton(onClick = onOpenFolder) {
                Text("Open Workspace", fontSize = SetupTokens.TextBody)
            }

            GlassSecondaryButton(onClick = onOpenProfiles) {
                Text("Profiles", fontSize = SetupTokens.TextBody)
            }
        }
    }
}

@Composable
private fun WorkspaceAreaCards(
    area: WorkspaceWorkflowKind,
    onSelect: (WorkspaceWorkflowKind) -> Unit,
    onCreateModding: () -> Unit,
    onCreatePorting: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        maxItemsInEachRow = 2,
    ) {
        WorkspaceAreaCard(
            title = "ROM Modding",
            description = "Customize stock firmware for its original device.",
            createLabel = "Mod a ROM",
            selected = area == WorkspaceWorkflowKind.ROM_MODDING,
            onSelect = { onSelect(WorkspaceWorkflowKind.ROM_MODDING) },
            onCreate = {
                onSelect(WorkspaceWorkflowKind.ROM_MODDING)
                onCreateModding()
            },
            modifier = Modifier.widthIn(min = GlassDimens.OverviewTargetCardWidth).weight(1f),
        )
        WorkspaceAreaCard(
            title = "ROM Porting",
            description = "Adapt donor firmware for a different target device.",
            createLabel = "Port a ROM",
            selected = area == WorkspaceWorkflowKind.ROM_PORTING,
            onSelect = { onSelect(WorkspaceWorkflowKind.ROM_PORTING) },
            onCreate = {
                onSelect(WorkspaceWorkflowKind.ROM_PORTING)
                onCreatePorting()
            },
            modifier = Modifier.widthIn(min = GlassDimens.OverviewTargetCardWidth).weight(1f),
        )
    }
}

@Composable
private fun WorkspaceAreaCard(
    title: String,
    description: String,
    createLabel: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier.selectable(selected = selected, onClick = onSelect),
        contentPadding = Spacing.Medium,
        tint = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = AlphaTokens.Glow)
        } else {
            MaterialTheme.colorScheme.surface
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (selected) {
                    GlassPrimaryButton(onClick = onCreate) { Text(createLabel) }
                } else {
                    GlassSecondaryButton(onClick = onCreate) { Text(createLabel) }
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WorkspaceSearchSection(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    totalCount: Int,
    shownCount: Int,
    searchFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.padding(vertical = Spacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            Text(
                text = "Recent Workspaces",
                fontSize = SetupTokens.TextSection,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GlassChip(
                label = if (searchQuery.isBlank()) "$totalCount" else "$shownCount of $totalCount",
                selected = false,
            )
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = ComponentSize.CommandPaletteMaxWidth)
                    .fillMaxWidth(),
            ) {
                GlassTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = "Search workspaces... (Ctrl+F)",
                    leading = TextFieldLeadingSlot.Icon(AppIcons.Search),
                    trailing = if (searchQuery.isNotBlank()) {
                        TextFieldTrailingSlot.Clear(onClear = { onSearchQueryChange("") })
                    } else {
                        TextFieldTrailingSlot.None
                    },
                    focusRequester = searchFocusRequester,
                )
            }
        }
    }
}

@Composable
private fun WorkspaceEmptyStateSection(searchQuery: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.Large),
        contentAlignment = Alignment.Center,
    ) {
        if (searchQuery.isNotBlank()) {
            GlassEmptyState(
                icon = AppIcons.Folder,
                title = "No Matching Workspaces",
                description = "No workspace matches '$searchQuery'. Try refining your search query.",
                orientation = GlassEmptyStateOrientation.Vertical,
            )
        } else {
            GlassEmptyState(
                icon = AppIcons.Folder,
                title = "No Recent Workspaces",
                description = "Get started by creating a new workspace or opening an existing directory.",
                orientation = GlassEmptyStateOrientation.Vertical,
            )
        }
    }
}
