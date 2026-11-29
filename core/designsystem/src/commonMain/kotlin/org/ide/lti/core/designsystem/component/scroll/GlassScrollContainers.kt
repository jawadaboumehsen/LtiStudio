/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.scroll

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import org.ide.lti.core.designsystem.theme.Spacing

/**
 * Overlays a native vertical scrollbar bound to [scrollState] on top of [content] without altering
 * content constraints or stretching wrapped containers.
 */
@Composable
fun GlassVerticalScrollBox(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    scrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = {
            GlassVerticalScrollbar(
                scrollState = scrollState,
                reverseLayout = reverseLayout,
                modifier = scrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
        horizontalScrollbar = null,
    )
}

/**
 * Overlays a native vertical scrollbar bound to [listState] on top of [content] without altering
 * content constraints or stretching wrapped containers.
 */
@Composable
fun GlassVerticalScrollBox(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    scrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = {
            GlassVerticalScrollbar(
                listState = listState,
                reverseLayout = reverseLayout,
                modifier = scrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
        horizontalScrollbar = null,
    )
}

/**
 * Overlays a native horizontal scrollbar bound to [scrollState] on top of [content] without altering
 * content constraints or stretching wrapped containers.
 */
@Composable
fun GlassHorizontalScrollBox(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    scrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = null,
        horizontalScrollbar = {
            GlassHorizontalScrollbar(
                scrollState = scrollState,
                reverseLayout = reverseLayout,
                modifier = scrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
    )
}

/**
 * Overlays a native horizontal scrollbar bound to [listState] on top of [content] without altering
 * content constraints or stretching wrapped containers.
 */
@Composable
fun GlassHorizontalScrollBox(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    scrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = null,
        horizontalScrollbar = {
            GlassHorizontalScrollbar(
                listState = listState,
                reverseLayout = reverseLayout,
                modifier = scrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
    )
}

/**
 * Overlays synchronized native vertical and horizontal scrollbars for dual-axis scrollable views
 * backed by a vertical [LazyListState] and horizontal [ScrollState].
 */
@Composable
fun GlassDualScrollBox(
    verticalListState: LazyListState,
    horizontalScrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseVerticalLayout: Boolean = false,
    reverseHorizontalLayout: Boolean = false,
    verticalScrollbarModifier: Modifier = Modifier,
    horizontalScrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = {
            GlassVerticalScrollbar(
                listState = verticalListState,
                reverseLayout = reverseVerticalLayout,
                modifier = verticalScrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
        horizontalScrollbar = {
            GlassHorizontalScrollbar(
                scrollState = horizontalScrollState,
                reverseLayout = reverseHorizontalLayout,
                modifier = horizontalScrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
    )
}

/**
 * Overlays synchronized native vertical and horizontal scrollbars for dual-axis scrollable views
 * backed by vertical and horizontal [ScrollState] instances.
 */
@Composable
fun GlassDualScrollBox(
    verticalScrollState: ScrollState,
    horizontalScrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseVerticalLayout: Boolean = false,
    reverseHorizontalLayout: Boolean = false,
    verticalScrollbarModifier: Modifier = Modifier,
    horizontalScrollbarModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassScrollOverlayLayout(
        modifier = modifier,
        content = content,
        verticalScrollbar = {
            GlassVerticalScrollbar(
                scrollState = verticalScrollState,
                reverseLayout = reverseVerticalLayout,
                modifier = verticalScrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
        horizontalScrollbar = {
            GlassHorizontalScrollbar(
                scrollState = horizontalScrollState,
                reverseLayout = reverseHorizontalLayout,
                modifier = horizontalScrollbarModifier.padding(
                    vertical = Spacing.ExtraExtraSmall,
                    horizontal = Spacing.ExtraExtraSmall,
                ),
            )
        },
    )
}

@Composable
private fun GlassScrollOverlayLayout(
    content: @Composable () -> Unit,
    verticalScrollbar: (@Composable () -> Unit)?,
    horizontalScrollbar: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val cornerGap = Spacing.Small
    val measurePolicy = remember(cornerGap) {
        GlassScrollOverlayMeasurePolicy(cornerGap = cornerGap)
    }
    Layout(
        contents = listOf(
            content,
            verticalScrollbar ?: {},
            horizontalScrollbar ?: {},
        ),
        modifier = modifier,
        measurePolicy = measurePolicy,
    )
}

private class GlassScrollOverlayMeasurePolicy(private val cornerGap: Dp) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val contentMeasurables = measurables[0]
        val verticalMeasurables = measurables[1]
        val horizontalMeasurables = measurables[2]

        val contentPlaceables = contentMeasurables.map { it.measure(constraints) }
        val contentWidth = (contentPlaceables.maxOfOrNull { it.width } ?: constraints.minWidth)
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val contentHeight = (contentPlaceables.maxOfOrNull { it.height } ?: constraints.minHeight)
            .coerceIn(constraints.minHeight, constraints.maxHeight)

        val hasCornerGap = verticalMeasurables.isNotEmpty() && horizontalMeasurables.isNotEmpty()
        val cornerGapPx = if (hasCornerGap) cornerGap.roundToPx() else 0

        val vHeight = (contentHeight - cornerGapPx).coerceAtLeast(0)
        val vConstraints = Constraints(
            minWidth = 0,
            maxWidth = contentWidth,
            minHeight = vHeight,
            maxHeight = vHeight,
        )
        val verticalPlaceables = verticalMeasurables.map { it.measure(vConstraints) }

        val hWidth = (contentWidth - cornerGapPx).coerceAtLeast(0)
        val hConstraints = Constraints(
            minWidth = hWidth,
            maxWidth = hWidth,
            minHeight = 0,
            maxHeight = contentHeight,
        )
        val horizontalPlaceables = horizontalMeasurables.map { it.measure(hConstraints) }

        val isRtl = layoutDirection == LayoutDirection.Rtl
        return layout(contentWidth, contentHeight) {
            contentPlaceables.forEach { it.placeRelative(0, 0) }
            verticalPlaceables.forEach { bar ->
                val x = if (isRtl) 0 else contentWidth - bar.width
                bar.place(x, 0)
            }
            horizontalPlaceables.forEach { bar ->
                val x = if (isRtl) cornerGapPx.coerceAtMost(contentWidth - bar.width) else 0
                bar.place(x, contentHeight - bar.height)
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<List<IntrinsicMeasurable>>,
        height: Int,
    ): Int = measurables.firstOrNull()?.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<List<IntrinsicMeasurable>>,
        width: Int,
    ): Int = measurables.firstOrNull()?.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<List<IntrinsicMeasurable>>,
        height: Int,
    ): Int = measurables.firstOrNull()?.maxOfOrNull { it.maxIntrinsicWidth(height) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<List<IntrinsicMeasurable>>,
        width: Int,
    ): Int = measurables.firstOrNull()?.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
}
