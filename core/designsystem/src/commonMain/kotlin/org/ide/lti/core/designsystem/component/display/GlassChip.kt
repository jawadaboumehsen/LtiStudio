/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.display

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import dev.chrisbanes.haze.glass.hazeGlass
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.HazeShape
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.designsystem.theme.sceneHazeInput

/**
 * Standardized Liquid Glass Chip component - built on Haze's real `Modifier.hazeGlass`, same
 * `hovered { }` interaction pattern as [org.ide.lti.core.designsystem.component.actions.GlassButton].
 *
 * @param label The text label of the chip.
 * @param modifier Optional modifier.
 * @param selected Whether this chip is selected (for filter/choice chips).
 * @param onClick Action callback when clicked.
 * @param onSelectedChange Toggle callback for selectable filter chips.
 * @param leadingIcon Optional leading icon slot.
 * @param trailingIcon Optional trailing icon slot.
 * @param enabled Whether interaction is enabled.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GlassChip(
    label: String,
    modifier: Modifier = Modifier,
    shape: HazeShape = GlassShapes.HazeCapsule,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    var isHovered by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    val effectsEnabled = GlassTheme.effectsEnabled
    val targetBackground = chipBackgroundColor(selected, isHovered, colors, effectsEnabled)
    val targetBorder = chipBorderColor(selected, isHovered, colors, effectsEnabled)

    val backgroundColorState = animateColorAsState(targetBackground, label = "GlassChip_Background")
    val borderColorState = animateColorAsState(targetBorder, label = "GlassChip_Border")

    val effectiveClick = resolveChipClick(enabled, selected, onClick, onSelectedChange)

    val theme = GlassTheme.appTheme
    val chipModifier = if (effectsEnabled) {
        Modifier.hazeGlass(
            input = sceneHazeInput(GlassTheme.hazeState),
            style = remember(theme, shape) {
                org.ide.lti.core.designsystem.theme.GlassMaterialStyles.baseStyle(
                    theme = theme,
                ).then {
                    this.shape(shape)
                    hovered { lightingIntensity(0.35f) }
                    pressed { scale(0.96f) }
                }
            },
        )
    } else {
        Modifier.drawOutlineBehind(shape = shape) { backgroundColorState.value }
    }

    Box(
        modifier = modifier
            .then(chipModifier)
            // On glass the fill is the material's; a selected chip still needs its own tint to read as selected.
            .then(
                if (effectsEnabled && selected) {
                    Modifier.drawOutlineBehind(shape = shape) { backgroundColorState.value }
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .glassOutlineBorder(colorProvider = { borderColorState.value }, width = StrokeWidth.Hairline, shape = shape)
            .onPointerEvent(PointerEventType.Enter) { if (enabled) isHovered = true }
            .onPointerEvent(PointerEventType.Exit) { if (enabled) isHovered = false }
            .then(
                if (effectiveClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = if (onSelectedChange != null) Role.Checkbox else Role.Button,
                        onClick = effectiveClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Spacing.SmallMedium, vertical = Spacing.Compact),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Compact),
        ) {
            leadingIcon?.invoke()
            ChipLabelText(label = label, selected = selected, isHovered = isHovered, colors = colors)
            trailingIcon?.invoke()
        }
    }
}

private fun Modifier.drawOutlineBehind(shape: Shape, colorProvider: () -> Color): Modifier = this.drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind {
        val color = colorProvider()
        if (color.alpha > 0f) drawOutline(outline = outline, color = color)
    }
}

@Composable
private fun ChipLabelText(label: String, selected: Boolean, isHovered: Boolean, colors: ColorScheme) {
    val textColor by animateColorAsState(chipTextColor(selected, isHovered, colors), label = "GlassChip_Text")
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = FontSize.Chip),
        color = textColor,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Resolves the background color for a glass chip.
 */
private fun chipBackgroundColor(
    selected: Boolean,
    isHovered: Boolean,
    colors: ColorScheme,
    effectsEnabled: Boolean,
): Color = when {
    !effectsEnabled -> when {
        selected && isHovered -> colors.primaryContainer
        selected -> colors.primaryContainer
        isHovered -> colors.surfaceContainerHigh
        else -> colors.surfaceContainer
    }
    selected && isHovered -> colors.primary.copy(alpha = AlphaTokens.Elevated)
    selected -> colors.primary.copy(alpha = AlphaTokens.Hover)
    isHovered -> colors.surfaceContainerHigh.copy(alpha = AlphaTokens.Elevated)
    else -> colors.surfaceContainer.copy(alpha = AlphaTokens.Elevated)
}

/**
 * Resolves the border outline color for a glass chip.
 */
private fun chipBorderColor(
    selected: Boolean,
    isHovered: Boolean,
    colors: ColorScheme,
    effectsEnabled: Boolean,
): Color = when {
    !effectsEnabled -> when {
        selected || isHovered -> colors.primary
        else -> colors.outlineVariant
    }
    selected || isHovered -> colors.primary.copy(alpha = AlphaTokens.Prominent)
    else -> colors.primary.copy(alpha = AlphaTokens.Hover)
}

/**
 * Resolves the label text color for a glass chip.
 */
private fun chipTextColor(selected: Boolean, isHovered: Boolean, colors: ColorScheme): Color = when {
    selected -> colors.onPrimaryContainer
    isHovered -> colors.onSurface
    else -> colors.onSurfaceVariant
}

/**
 * Resolves the effective click callback for a glass chip.
 */
private fun resolveChipClick(
    enabled: Boolean,
    selected: Boolean,
    onClick: (() -> Unit)?,
    onSelectedChange: ((Boolean) -> Unit)?,
): (() -> Unit)? = when {
    !enabled -> null
    onSelectedChange != null -> ({ onSelectedChange(!selected) })
    else -> onClick
}
