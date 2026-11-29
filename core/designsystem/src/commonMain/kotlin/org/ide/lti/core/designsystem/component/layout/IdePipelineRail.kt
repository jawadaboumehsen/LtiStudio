/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MatchingDeclarationName")

package org.ide.lti.core.designsystem.component.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.component.tooltip.GlassTooltipArea
import org.ide.lti.core.designsystem.component.tooltip.GlassTooltipPlacement
import org.ide.lti.core.designsystem.icon.AppIconsRomStages
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.BrandColors
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.GlassFontFamily
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.LineHeight
import org.ide.lti.core.designsystem.theme.Spacing

@Immutable
data class IdePipelineStageItem(
    val id: String,
    val label: String,
    val icon: String,
    val enabled: Boolean = true,
    val disabledReason: String? = null,
    val status: RailStageStatus = RailStageStatus.NONE,
)

/** What a stage's dot on the rail says: configured (no errors), has errors, or nothing to show. */
enum class RailStageStatus(val label: String?) {
    NONE(null),
    DONE("Configured"),
    ERROR("Has errors"),
}

/**
 * Persistent pipeline rail exposing ROM workflow stages.
 *
 * Uses labels in wide windows and hover tooltips in compact windows or when [iconsOnly] is set.
 */
@Composable
fun IdePipelineRail(
    stages: List<IdePipelineStageItem>,
    selectedStageId: String?,
    onSelectStage: (String) -> Unit,
    modifier: Modifier = Modifier,
    applySurface: Boolean? = null,
    header: (@Composable () -> Unit)? = null,
    iconsOnly: Boolean = false,
) {
    val inFrame = LocalInIdeAppFrame.current
    val shouldApplySurface = applySurface ?: !inFrame
    val surfaceModifier = if (shouldApplySurface) {
        Modifier.ideShellSurface(shape = GlassShapes.HazeFlat, drawBorder = false)
    } else {
        Modifier
    }

    val compactRail = iconsOnly || LocalCompactIdeFrame.current
    val railWidth = if (compactRail) {
        GlassDimens.CompactRailWidth
    } else {
        GlassDimens.PipelineRailWidth * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    }

    Column(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .then(surfaceModifier)
            .glassContainer()
            .padding(top = Spacing.Small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        if (header != null && !compactRail) {
            header()
        }
        stages.forEach { stage ->
            PipelineRailItem(
                stage = stage,
                isSelected = stage.id == selectedStageId,
                onSelectStage = onSelectStage,
                iconsOnly = compactRail,
            )
        }
    }
}

@Composable
private fun PipelineRailItem(
    stage: IdePipelineStageItem,
    isSelected: Boolean,
    onSelectStage: (String) -> Unit,
    iconsOnly: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val visuals = resolveRailItemVisuals(
        stage = stage,
        isSelected = isSelected,
        isPressed = isPressed,
        isHoveredOrFocused = isHovered || isFocused,
        isFocused = isFocused,
    )

    if (iconsOnly) {
        val tooltip = stage.label + listOfNotNull(stage.status.label, stage.disabledReason)
            .joinToString("; ").let { if (it.isEmpty()) "" else " ($it)" }
        GlassTooltipArea(
            tooltipText = tooltip,
            tooltipPlacement = GlassTooltipPlacement.End,
        ) {
            PipelineRailItemBox(
                stage = stage,
                isSelected = isSelected,
                onSelectStage = onSelectStage,
                iconsOnly = true,
                visuals = visuals,
                interactionSource = interactionSource,
            )
        }
    } else {
        PipelineRailItemBox(
            stage = stage,
            isSelected = isSelected,
            onSelectStage = onSelectStage,
            iconsOnly = false,
            visuals = visuals,
            interactionSource = interactionSource,
        )
    }
}

@Composable
private fun PipelineRailItemBox(
    stage: IdePipelineStageItem,
    isSelected: Boolean,
    onSelectStage: (String) -> Unit,
    iconsOnly: Boolean,
    visuals: RailItemVisuals,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val borderModifier = if (visuals.borderColor != null) {
        Modifier.glassOutlineBorder(
            width = GlassDimens.HairlineBorder,
            color = visuals.borderColor,
            shape = GlassShapes.Small,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = GlassDimens.PipelineStageItemHeight)
            .padding(
                horizontal = if (iconsOnly) Spacing.ExtraSmall else Spacing.Small,
                vertical = Spacing.Hairline,
            )
            .background(visuals.bg, shape = GlassShapes.Small)
            .clip(GlassShapes.Small)
            .then(borderModifier)
            .testTag("RailItem_${stage.id}")
            .semantics {
                role = Role.Tab
                selected = isSelected
                contentDescription = stage.label + (stage.disabledReason?.let { " ($it)" } ?: "")
                if (!stage.enabled) {
                    disabled()
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = stage.enabled,
                onClick = { onSelectStage(stage.id) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (iconsOnly) {
            RenderRailIcon(stageId = stage.id, contentColor = visuals.contentColor)
            StatusDot(stage.status, Modifier.align(Alignment.TopEnd).padding(Spacing.ExtraSmall))
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.Small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                RenderRailIcon(stageId = stage.id, contentColor = visuals.contentColor)
                Text(
                    text = stage.label,
                    color = visuals.contentColor,
                    fontSize = FontSize.BodySmall,
                    lineHeight = LineHeight.BodySmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = GlassFontFamily.ide(),
                    modifier = Modifier.weight(1f),
                )
                StatusDot(stage.status)
            }
        }
    }
}

/** A small dot in the item's corner: green when the stage is configured, red when it has errors. */
@Composable
private fun StatusDot(status: RailStageStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        RailStageStatus.NONE -> return
        RailStageStatus.DONE -> GlassTheme.diagnosticColors.success
        RailStageStatus.ERROR -> GlassTheme.diagnosticColors.error
    }
    Box(modifier = modifier.size(IconSize.Indicator).background(color, CircleShape))
}

private data class RailItemVisuals(val bg: Color, val contentColor: Color, val borderColor: Color?)

@Composable
private fun resolveRailItemVisuals(
    stage: IdePipelineStageItem,
    isSelected: Boolean,
    isPressed: Boolean,
    isHoveredOrFocused: Boolean,
    isFocused: Boolean,
): RailItemVisuals {
    val colors = MaterialTheme.colorScheme
    val isBlue = GlassTheme.appTheme == AppTheme.Blue
    val effectsEnabled = GlassTheme.effectsEnabled

    return RailItemVisuals(
        bg = railItemBackground(stage.enabled, isSelected, isPressed, isHoveredOrFocused, effectsEnabled, colors),
        contentColor = railItemContentColor(
            stage.enabled,
            isSelected,
            isHoveredOrFocused,
            isBlue,
            effectsEnabled,
            colors,
        ),
        borderColor = colors.primary.takeIf { isFocused },
    )
}

private fun railItemBackground(
    enabled: Boolean,
    selected: Boolean,
    pressed: Boolean,
    hoveredOrFocused: Boolean,
    effectsEnabled: Boolean,
    colors: ColorScheme,
): Color = when {
    !enabled -> Color.Transparent
    selected -> if (!effectsEnabled) colors.primaryContainer else colors.primary.copy(alpha = AlphaTokens.Hover)
    pressed -> colors.surfaceContainerHigh
    hoveredOrFocused -> colors.surfaceContainerHigh.copy(alpha = AlphaTokens.Half)
    else -> Color.Transparent
}

private fun railItemContentColor(
    enabled: Boolean,
    selected: Boolean,
    hoveredOrFocused: Boolean,
    isBlue: Boolean,
    effectsEnabled: Boolean,
    colors: ColorScheme,
): Color = when {
    !enabled -> colors.onSurfaceVariant.copy(alpha = AlphaTokens.Disabled)
    selected -> when {
        !effectsEnabled -> colors.onPrimaryContainer
        isBlue -> BrandColors.OnLogoBadge
        else -> colors.onSurface
    }
    hoveredOrFocused -> colors.onSurface
    else -> colors.onSurfaceVariant
}

@Composable
private fun RenderRailIcon(stageId: String, contentColor: Color) {
    val painter = resolveRailPainter(stageId)
    if (painter != null) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(IconSize.SidePanelRail),
        )
    } else {
        val vector = resolveRailIcon(stageId)
        Icon(
            imageVector = vector,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(IconSize.SidePanelRail),
        )
    }
}

@Composable
private fun resolveRailPainter(stageId: String): Painter? = when (stageId.lowercase()) {
    "acquire", "firmware_acquisition" -> AppIconsRomStages.acquire()
    "extract", "firmware_extraction" -> AppIconsRomStages.extract()
    "assemble", "work_tree_assembly" -> AppIconsRomStages.assemble()
    "debloat" -> AppIconsRomStages.debloat()
    "patches", "module_application" -> AppIconsRomStages.patches()
    "build", "build_flashable_zip" -> AppIconsRomStages.build()
    "metadata", "generate_ota_manifest" -> AppIconsRomStages.releaseMetadata()
    "publish", "publish_release" -> AppIconsRomStages.publish()
    else -> null
}

private fun resolveRailIcon(stageId: String): ImageVector = when (stageId.lowercase()) {
    "machine_setup" -> Icons.Default.Construction
    "environment_overview", "environment" -> Icons.Default.ViewInAr
    "wsl_runtime", "projects", "workspaces" -> Icons.Default.Folder
    "build_service", "tools" -> Icons.Default.Build
    "recovery" -> Icons.Default.Restore
    "device" -> Icons.Default.PhoneAndroid
    else -> Icons.Default.Construction
}
