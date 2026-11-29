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

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import org.ide.lti.core.designsystem.theme.MomentTokens as T

/** Layouts are cached outside the frame loop, including all counter/percentage strings. */
internal class MomentText(private val measurer: TextMeasurer) {
    private val layouts = mutableMapOf<Int, MutableMap<String, TextLayoutResult>>()
    val digits = Array(101) { it.toString() }
    val padded = Array(100) { it.toString().padStart(2, '0') }
    val percentages = Array(101) { "$it%" }
    val ratings = Array(6) { "$it / 5" }
    fun layout(text: String, font: Int): TextLayoutResult = layouts.getOrPut(font) { mutableMapOf() }.getOrPut(text) {
        measurer.measure(text, T.typography(font), density = Density(1f))
    }
}

internal fun DrawScope.label(
    texts: MomentText,
    text: String,
    x: Float,
    baseline: Float,
    font: Int = 13,
    color: Color = T.White,
    centered: Boolean = true,
) {
    val layout = texts.layout(text, font)
    drawText(layout, color, Offset(x - if (centered) layout.size.width / 2f else 0f, baseline - layout.firstBaseline))
}
internal fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, radius: Float = 6f, color: Color = T.Dark) =
    drawRoundRect(color, Offset(x, y), Size(w.coerceAtLeast(.01f), h.coerceAtLeast(.01f)), CornerRadius(radius))
internal fun DrawScope.line(x: Float, y: Float, xx: Float, yy: Float, color: Color = T.White, width: Float = 2f) =
    drawLine(color, Offset(x, y), Offset(xx, yy), width, StrokeCap.Round)
internal fun DrawScope.dot(x: Float, y: Float, radius: Float, color: Color = T.White) =
    drawCircle(color, radius, Offset(x, y))
private val Stroke2 = Stroke(2f)

internal fun DrawScope.ring(x: Float, y: Float, radius: Float, color: Color = T.White, width: Float = 2f) =
    drawCircle(color, radius, Offset(x, y), style = if (width == 2f) Stroke2 else Stroke(width))
internal fun DrawScope.check(x: Float, y: Float, size: Float = 8f, color: Color = T.Track) {
    line(x - size, y, x - size / 3f, y + size / 2, color)
    line(x - size / 3f, y + size / 2, x + size, y - size / 1.5f, color)
}
internal fun DrawScope.magnifier(x: Float, y: Float, color: Color = T.White) {
    ring(x, y, 6f, color)
    line(x + 5, y + 5, x + 10, y + 10, color)
}
internal fun DrawScope.bookmark(x: Float, y: Float, filled: Boolean, path: Path) {
    path.reset()
    path.moveTo(x - 8, y - 11)
    path.lineTo(x + 8, y - 11)
    path.lineTo(x + 8, y + 12)
    path.lineTo(x, y + 6)
    path.lineTo(x - 8, y + 12)
    path.close()
    if (filled) drawPath(path, T.White) else drawPath(path, T.White, style = Stroke2)
}
internal fun DrawScope.drawMoment(moment: UiMoment, p: Float, texts: MomentText, path: Path) {
    when (moment.ordinal / 6) {
        0 -> rowOne(moment.ordinal, p, texts, path)
        1 -> rowTwo(moment.ordinal, p, texts, path)
        2 -> rowThree(moment.ordinal, p, texts, path)
        3 -> rowFour(moment.ordinal, p, texts, path)
        4 -> rowFive(moment.ordinal, p, texts, path)
        else -> rowSix(moment.ordinal, p, texts, path)
    }
}

/** A state-driven switch pose, shared by the demonstration and the actual Settings control. */
internal fun DrawScope.stretchSwitch(value: Float, color: Color = T.Light, checkedKnob: Color = T.Dark) {
    val v = value.coerceIn(0f, 1f)
    box(5f, 35f, 140f, 50f, 25f, androidx.compose.ui.graphics.lerp(T.Dark, color, v))
    val stretch = 36f * (1f - kotlin.math.abs(2f * v - 1f))
    val cx = mix(31f, 119f, v)
    box(
        cx - 20 - stretch / 2f,
        40f,
        40 + stretch,
        40f,
        20f,
        androidx.compose.ui.graphics.lerp(T.White, checkedKnob, v),
    )
}
