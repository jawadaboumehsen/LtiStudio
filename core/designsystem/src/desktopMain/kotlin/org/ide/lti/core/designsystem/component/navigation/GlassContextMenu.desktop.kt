/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.navigation

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

private class GlassRichContextMenuItem(
    label: String,
    val isEnabled: Boolean,
    val destructive: Boolean,
    val isDividerBefore: Boolean,
    onClick: () -> Unit,
) : ContextMenuItem(label, onClick)

internal fun computeContextMenuPopupPosition(
    anchorBounds: IntRect,
    pointerRect: Rect,
    windowSize: IntSize,
    popupSize: IntSize,
): IntOffset {
    val maxX = (windowSize.width - popupSize.width).coerceAtLeast(0)
    val maxY = (windowSize.height - popupSize.height).coerceAtLeast(0)
    val desiredX = anchorBounds.left + pointerRect.right.roundToInt()
    val desiredY = anchorBounds.top + pointerRect.bottom.roundToInt()

    val x = if (desiredX + popupSize.width <= windowSize.width) {
        desiredX.coerceAtLeast(0)
    } else {
        (anchorBounds.left + pointerRect.left.roundToInt() - popupSize.width).coerceIn(0, maxX)
    }
    val y = if (desiredY + popupSize.height <= windowSize.height) {
        desiredY.coerceAtLeast(0)
    } else {
        (anchorBounds.top + pointerRect.top.roundToInt() - popupSize.height).coerceIn(0, maxY)
    }
    return IntOffset(x, y)
}

private class ContextMenuPopupPositionProvider(private val pointerRect: Rect) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = computeContextMenuPopupPosition(
        anchorBounds = anchorBounds,
        pointerRect = pointerRect,
        windowSize = windowSize,
        popupSize = popupContentSize,
    )
}

/** Liquid Glass desktop [ContextMenuRepresentation] matching [GlassDropdownMenu] styling. */
object GlassContextMenuRepresentation : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val status = state.status as? ContextMenuState.Status.Open ?: return
        val resolved = remember(status, items) { items() }
        if (resolved.isEmpty()) return

        val positionProvider = remember(status.rect) { ContextMenuPopupPositionProvider(status.rect) }
        Popup(
            popupPositionProvider = positionProvider,
            onDismissRequest = { state.status = ContextMenuState.Status.Closed },
            properties = PopupProperties(focusable = true),
        ) {
            GlassDropdownMenuPanel(showSelectionGutter = false) {
                resolved.forEachIndexed { index, item ->
                    val rich = item as? GlassRichContextMenuItem
                    if (rich?.isDividerBefore == true && index > 0) {
                        GlassDropdownMenuDivider()
                    }
                    GlassDropdownMenuItem(
                        text = item.label,
                        enabled = rich?.isEnabled ?: true,
                        destructive = rich?.destructive ?: false,
                        onClick = {
                            state.status = ContextMenuState.Status.Closed
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
actual fun ProvideGlassContextMenuRepresentation(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContextMenuRepresentation provides GlassContextMenuRepresentation) {
        content()
    }
}

@Composable
actual fun GlassContextMenuArea(
    items: () -> List<GlassContextMenuAction>,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val state = remember { ContextMenuState() }
    Box(modifier = modifier, propagateMinConstraints = true) {
        ContextMenuArea(
            items = {
                items().map { action ->
                    GlassRichContextMenuItem(
                        label = action.label,
                        isEnabled = action.enabled,
                        destructive = action.destructive,
                        isDividerBefore = action.isDividerBefore,
                        onClick = action.onClick,
                    )
                }
            },
            state = state,
            enabled = enabled,
        ) {
            content()
        }
    }
}
