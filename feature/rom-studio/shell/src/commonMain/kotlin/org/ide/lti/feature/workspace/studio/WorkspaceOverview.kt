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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import org.ide.lti.core.designsystem.component.layout.glassContainer
import org.ide.lti.core.designsystem.component.progress.GlassLoadingPlaceholder
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.feature.workspace.studio.components.OverviewBreadcrumbHeader
import org.ide.lti.feature.workspace.studio.components.OverviewCallToAction
import org.ide.lti.feature.workspace.studio.components.ReadinessChecklistSection
import org.ide.lti.feature.workspace.studio.components.RecentActivitySection
import org.ide.lti.feature.workspace.studio.components.TargetProfileCard

/**
 * Workspace Overview pane shown when no stage editor is active.
 *
 * Implements the normative Blue Glass Mockup 09 layout:
 * 1. Content Header with title, target summary context, and actions.
 * 2. Build readiness and target details, side by side when the content has room.
 * 3. Primary CTA row (Configure firmware + status).
 * 4. Recent activity card.
 */
@Composable
fun WorkspaceOverview(
    state: WorkspaceOverviewUiState,
    modifier: Modifier = Modifier,
    onAction: (WorkspaceActionUi) -> Unit = {},
    onReload: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    profileUpdateBanner: (@Composable () -> Unit)? = null,
    /** Live build plan and checks, before the workspace checklist. */
    preflight: (@Composable () -> Unit)? = null,
) {
    val scrollState = rememberScrollState()

    GlassVerticalScrollBox(
        scrollState = scrollState,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("WorkspaceOverview"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = GlassDimens.OverviewMaxContentWidth)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(
                        start = Spacing.ExtraLarge,
                        top = Spacing.Medium,
                        end = Spacing.ExtraLarge,
                        bottom = Spacing.ExtraExtraLarge * 2,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.Large),
            ) {
                // 1. Content Header: Title, target context pill, and action buttons
                val summary = state.targetSummary
                OverviewBreadcrumbHeader(
                    title = state.workspaceTitle,
                    subtitle = state.subtitle,
                    onReload = onReload,
                    onAction = onAction,
                    targetLine = listOf(summary.deviceId, summary.channel)
                        .filterIsInstance<DisplayValue.Available>().joinToString(" / ") { it.text },
                    targetDetail = (summary.revision as? DisplayValue.Available)?.text
                        ?.let { "Device ${it.replace("rev ", "revision ")}" }.orEmpty(),
                )

                if (state.loadState == ContentLoadState.Loading) {
                    GlassLoadingPlaceholder("Loading workspace overview…")
                    return@Column
                }

                profileUpdateBanner?.invoke()

                preflight?.invoke()

                Layout(
                    modifier = Modifier.fillMaxWidth().glassContainer(),
                    content = {
                        Box(modifier = Modifier.layoutId(OVERVIEW_CHECKLIST_ID)) {
                            ReadinessChecklistSection(
                                items = state.readinessItems,
                                reviewCount = state.reviewCount,
                                onAction = onAction,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Box(modifier = Modifier.layoutId(OVERVIEW_TARGET_ID)) {
                            TargetProfileCard(
                                summary = state.targetSummary,
                                onEditProfile = onEditProfile,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                ) { measurables, constraints ->
                    val gapPx = Spacing.Medium.roundToPx()
                    val targetCardWidthPx = GlassDimens.OverviewTargetCardWidth.roundToPx()
                    val textScale = fontScale.coerceAtLeast(1f)
                    val sideBySide = constraints.hasBoundedWidth &&
                        constraints.maxWidth.toDp() >= GlassDimens.OverviewTwoColumnMinWidth * textScale
                    val checklistMeasurable = measurables.first { it.layoutId == OVERVIEW_CHECKLIST_ID }
                    val profileMeasurable = measurables.first { it.layoutId == OVERVIEW_TARGET_ID }

                    if (sideBySide) {
                        val rightWidth = targetCardWidthPx.coerceAtMost(constraints.maxWidth)
                        val leftWidth = (constraints.maxWidth - rightWidth - gapPx).coerceAtLeast(0)
                        val leftPlaceable = checklistMeasurable.measure(
                            constraints.copy(minWidth = leftWidth, maxWidth = leftWidth, minHeight = 0),
                        )
                        val rightPlaceable = profileMeasurable.measure(
                            constraints.copy(minWidth = rightWidth, maxWidth = rightWidth, minHeight = 0),
                        )
                        val totalHeight = maxOf(leftPlaceable.height, rightPlaceable.height)
                            .coerceIn(constraints.minHeight, constraints.maxHeight)
                        layout(constraints.maxWidth, totalHeight) {
                            leftPlaceable.placeRelative(0, 0)
                            rightPlaceable.placeRelative(leftWidth + gapPx, 0)
                        }
                    } else {
                        val stackedConstraints = constraints.copy(
                            minWidth = constraints.maxWidth,
                            maxWidth = constraints.maxWidth,
                            minHeight = 0,
                        )
                        val topPlaceable = checklistMeasurable.measure(stackedConstraints)
                        val bottomPlaceable = profileMeasurable.measure(stackedConstraints)
                        val totalHeight = (topPlaceable.height + gapPx + bottomPlaceable.height)
                            .coerceIn(constraints.minHeight, constraints.maxHeight)
                        layout(constraints.maxWidth, totalHeight) {
                            topPlaceable.placeRelative(0, 0)
                            bottomPlaceable.placeRelative(0, topPlaceable.height + gapPx)
                        }
                    }
                }

                // 3. Prominent CTA bar
                OverviewCallToAction(
                    buildState = state.buildState,
                    nextAction = state.nextAction,
                    onAction = onAction,
                )

                // 4. Recent activity feed
                RecentActivitySection(
                    activities = state.recentActivity,
                    onOpenHistory = onOpenHistory,
                    onAction = onAction,
                )

                Spacer(modifier = Modifier.height(Spacing.Large))
            }
        }
    }
}

private const val OVERVIEW_CHECKLIST_ID = "overview_checklist"
private const val OVERVIEW_TARGET_ID = "overview_target"
