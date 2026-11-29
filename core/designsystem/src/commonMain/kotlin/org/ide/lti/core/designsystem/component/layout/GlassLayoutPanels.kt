/*
 * Copyright 2025 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import org.ide.lti.core.designsystem.component.primitives.GlassSurface
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.Spacing

/**
 * A docked content panel rendered as a seamless [GlassSurface].
 */
@Composable
internal fun GlassContentPanel(
    modifier: Modifier = Modifier,
    isFocused: Boolean = false,
    content: @Composable () -> Unit,
) {
    val currentBorderColor = if (isFocused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = AlphaTokens.Faint)
    }

    GlassSurface(
        modifier = modifier,
        shape = GlassShapes.HazePanel,
        borderColor = currentBorderColor,
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

@Composable
internal fun GlassLeftPanel(
    state: LtiLayoutState,
    weightState: State<Float>,
    appearance: GlassLayoutAppearance,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = state.showLeft,
        enter = expandHorizontally(
            expandFrom = Alignment.Start,
            animationSpec = LtiLayoutAnimations.PanelExpandSpring,
        ) + fadeIn(animationSpec = LtiLayoutAnimations.PanelFade),
        exit = shrinkHorizontally(
            shrinkTowards = Alignment.Start,
            animationSpec = LtiLayoutAnimations.PanelExpandSpring,
        ) + fadeOut(animationSpec = LtiLayoutAnimations.PanelFade),
    ) {
        val panelModifier = Modifier
            .panelWidthLayout(containerWidthProvider = { state.containerSize.width }, weightState = weightState)
            .fillMaxHeight()
            .padding(start = Spacing.Small, top = Spacing.Small, bottom = Spacing.Small)

        Row(modifier = Modifier.fillMaxHeight()) {
            GlassContentPanel(
                isFocused = state.focusedPanel == LayoutPanel.Left,
                modifier = panelModifier
                    .pointerInput(state) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            state.focusedPanel = LayoutPanel.Left
                        }
                    }
                    .semantics {
                        val stateDesc = if (state.showLeft) "visible" else "hidden"
                        contentDescription = "Left panel: $stateDesc"
                    },
                content = content,
            )

            GlassDragDivider(
                orientation = DividerOrientation.Vertical,
                appearance = appearance,
                onDragStart = { state.onLeftDragStart() },
                onDrag = { dragDelta ->
                    val containerWidth = state.containerSize.width.toFloat()
                    val weightDelta = dragDelta / containerWidth
                    state.onLeftDrag(weightDelta)
                },
                onDragEnd = { state.onLeftDragEnd() },
            )
        }
    }
}

@Composable
internal fun RowScope.GlassCenterColumn(
    state: LtiLayoutState,
    bottomWeightState: State<Float>,
    appearance: GlassLayoutAppearance,
    mainContent: @Composable () -> Unit,
    bottomPanel: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
    ) {
        val totalFixedHeight = LtiLayoutDefaults.TopBarHeight + LtiLayoutDefaults.StatusBarHeight

        val editorModifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = Spacing.ExtraSmall, vertical = Spacing.Small)

        GlassContentPanel(
            isFocused = state.focusedPanel == LayoutPanel.Center,
            modifier = editorModifier
                .pointerInput(state) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        state.focusedPanel = LayoutPanel.Center
                    }
                }
                .semantics {
                    contentDescription = "Main content panel"
                },
            content = mainContent,
        )

        AnimatedVisibility(
            visible = state.showBottom,
            enter = expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = LtiLayoutAnimations.PanelExpandSpring,
            ) + fadeIn(animationSpec = LtiLayoutAnimations.PanelFade),
            exit = shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = LtiLayoutAnimations.PanelExpandSpring,
            ) + fadeOut(animationSpec = LtiLayoutAnimations.PanelFade),
        ) {
            Column {
                GlassDragDivider(
                    orientation = DividerOrientation.Horizontal,
                    appearance = appearance,
                    onDragStart = { state.onBottomDragStart() },
                    onDrag = { dragDelta ->
                        val totalFixedHeightPx = with(density) { totalFixedHeight.toPx() }
                        val containerHeight = state.containerSize.height - totalFixedHeightPx
                        val weightDelta = -dragDelta / containerHeight
                        state.onBottomDrag(weightDelta)
                    },
                    onDragEnd = { state.onBottomDragEnd() },
                )

                val bottomModifier = Modifier
                    .panelHeightLayout(
                        containerHeightProvider = { state.containerSize.height },
                        fixedHeight = totalFixedHeight,
                        weightState = bottomWeightState,
                    )
                    .fillMaxWidth()
                    .padding(start = Spacing.ExtraSmall, end = Spacing.ExtraSmall, bottom = Spacing.Small)

                GlassContentPanel(
                    isFocused = state.focusedPanel == LayoutPanel.Bottom,
                    modifier = bottomModifier
                        .pointerInput(state) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                state.focusedPanel = LayoutPanel.Bottom
                            }
                        }
                        .semantics {
                            val stateDesc = if (state.showBottom) "visible" else "hidden"
                            contentDescription = "Bottom panel: $stateDesc"
                        },
                    content = bottomPanel,
                )
            }
        }
    }
}

@Composable
internal fun GlassRightPanel(
    state: LtiLayoutState,
    weightState: State<Float>,
    appearance: GlassLayoutAppearance,
    content: @Composable () -> Unit,
) {
    val rightPanelModifier = Modifier
        .panelWidthLayout(containerWidthProvider = { state.containerSize.width }, weightState = weightState)
        .fillMaxHeight()
        .padding(end = Spacing.Small, top = Spacing.Small, bottom = Spacing.Small)

    AnimatedVisibility(
        visible = state.showRight,
        enter = expandHorizontally(
            expandFrom = Alignment.End,
            animationSpec = LtiLayoutAnimations.PanelExpandSpring,
        ) + fadeIn(animationSpec = LtiLayoutAnimations.PanelFade),
        exit = shrinkHorizontally(
            shrinkTowards = Alignment.End,
            animationSpec = LtiLayoutAnimations.PanelExpandSpring,
        ) + fadeOut(animationSpec = LtiLayoutAnimations.PanelFade),
    ) {
        Row(modifier = Modifier.fillMaxHeight()) {
            GlassDragDivider(
                orientation = DividerOrientation.Vertical,
                appearance = appearance,
                onDragStart = { state.onRightDragStart() },
                onDrag = { dragDelta ->
                    val containerWidth = state.containerSize.width.toFloat()
                    val weightDelta = -dragDelta / containerWidth
                    state.onRightDrag(weightDelta)
                },
                onDragEnd = { state.onRightDragEnd() },
            )

            GlassContentPanel(
                isFocused = state.focusedPanel == LayoutPanel.Right,
                modifier = rightPanelModifier
                    .pointerInput(state) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            state.focusedPanel = LayoutPanel.Right
                        }
                    }
                    .semantics {
                        val stateDesc = if (state.showRight) "visible" else "hidden"
                        contentDescription = "Right panel: $stateDesc"
                    },
                content = content,
            )
        }
    }
}

private fun Modifier.panelWidthLayout(containerWidthProvider: () -> Int, weightState: State<Float>): Modifier =
    this.layout { measurable, constraints ->
        val availableWidthDp = containerWidthProvider().toDp()
        val targetWidthPx = (availableWidthDp * weightState.value)
            .coerceIn(LtiLayoutDefaults.MinPanelWidth, LtiLayoutDefaults.MaxPanelWidth)
            .roundToPx()
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeable = measurable.measure(
            constraints.copy(minWidth = targetWidthPx, maxWidth = targetWidthPx),
        )
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }

private fun Modifier.panelHeightLayout(
    containerHeightProvider: () -> Int,
    fixedHeight: Dp,
    weightState: State<Float>,
): Modifier = this.layout { measurable, constraints ->
    val availableHeightDp = (containerHeightProvider().toFloat() - fixedHeight.toPx()).toDp()
    val targetHeightPx = (availableHeightDp * weightState.value)
        .coerceIn(LtiLayoutDefaults.MinPanelHeight, LtiLayoutDefaults.MaxPanelHeight)
        .roundToPx()
        .coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(
        constraints.copy(minHeight = targetHeightPx, maxHeight = targetHeightPx),
    )
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}
