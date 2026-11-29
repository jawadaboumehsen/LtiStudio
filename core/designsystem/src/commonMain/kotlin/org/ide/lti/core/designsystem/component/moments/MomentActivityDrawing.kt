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

package org.ide.lti.core.designsystem.component.moments

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.MomentTokens as T

/** Indeterminate styles that have a real loading meaning, without simulated success states. */
enum class MomentActivityStyle(val moment: UiMoment) {
    BarsFade(UiMoment.BarsFade),
    BlocksScale(UiMoment.BlocksScale),
    EclipseHalf(UiMoment.EclipseHalf),
    DotRevolve(UiMoment.DotRevolve),
}

internal fun DrawScope.activityBars(p: Float, color: Color = T.White) {
    repeat(3) { i ->
        val alpha = .3f + .7f * (.5f + .5f * cosine(p - i / 3f))
        box(37f + i * 28, 36f, 20f, 48f, 3f, color.copy(alpha = alpha.coerceIn(0f, 1f)))
    }
}

internal fun DrawScope.activityBlocks(p: Float, color: Color = T.Light) {
    repeat(4) { i ->
        val index = if (i < 2) i else 5 - i
        val growth = 1f + .18f * cosine(p - i / 4f)
        scale(growth, growth, Offset(61f + index % 2 * 28, 46f + index / 2 * 28)) {
            box(50f + index % 2 * 28, 35f + index / 2 * 28, 22f, 22f, 4f, color)
        }
    }
}

private val Stroke3 = Stroke(3f)
private val Stroke7 = Stroke(7f)

internal fun DrawScope.activityEclipse(p: Float, color: Color = T.White) {
    drawArc(color, p * 360f, 185f, false, Offset(45f, 30f), Size(60f, 60f), style = Stroke7)
    drawArc(color, p * 360f + 5f, 175f, false, Offset(45f, 30f), Size(60f, 60f), style = Stroke3)
}

internal fun DrawScope.activityDot(
    p: Float,
    color: Color = T.White,
    trackColor: Color = color.copy(alpha = AlphaTokens.Muted),
) {
    ring(75f, 60f, 35f, trackColor, 8f)
    dot(75f + wave(p) * 35, 60f - cosine(p) * 35, 5f, color)
}

internal fun DrawScope.activity(style: MomentActivityStyle, p: Float, color: Color) {
    when (style) {
        MomentActivityStyle.BarsFade -> activityBars(p, color)
        MomentActivityStyle.BlocksScale -> activityBlocks(p, color)
        MomentActivityStyle.EclipseHalf -> activityEclipse(p, color)
        MomentActivityStyle.DotRevolve -> activityDot(p, color)
    }
}
