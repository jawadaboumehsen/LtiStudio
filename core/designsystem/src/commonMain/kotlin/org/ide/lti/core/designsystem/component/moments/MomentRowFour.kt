/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.moments

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.exp
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val wormStops = floatArrayOf(0f, 1f, 2f, 3f, 4f, 3f, 2f, 1f, 0f)
private val segments = arrayOf("D", "W", "M", "Y")
private val RowFourStroke = Stroke(2f)

@Suppress("CyclomaticComplexMethod") // one branch per tile of the row
internal fun DrawScope.rowFour(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        18 -> {
            box(10f, 20f, 130f, 80f, 8f, T.Track)
            clipRect(13f, 23f, 137f, 97f) {
                repeat(4) { i ->
                    val radius = ((p + i / 4f) % 1f) * 73
                    ring(75f, 60f, radius, T.Caption.copy(alpha = 1f - radius / 73f), 1f)
                }
            }
            dot(75f, 60f, 2f)
        }
        19 -> {
            box(12f, 45f, 126f, 30f, 15f, T.Track)
            repeat(5) { dot(31f + it * 22, 60f, 4f, T.Mid) }
            val slot = sequence(wormStops, p)
            val stretch = 17f * kotlin.math.abs(wave(p * 8))
            box(27f + slot * 22 - stretch / 2, 56f, 8 + stretch, 8f, 4f, T.White)
        }
        20 -> {
            val amount = if (p < .35f) 0f else ease((p - .35f) / .3f)
            val width = mix(30f, 100f, amount)
            box(75f - width / 2, 44f, width, 32f, 16f, if (p in 0.25f..0.45f) T.White else T.Dark)
            when {
                p < .25f -> drawArc(
                    T.White,
                    p * 1080f,
                    250f,
                    false,
                    Offset(63f, 48f),
                    Size(24f, 24f),
                    style = RowFourStroke,
                )
                p < .45f -> check(75f, 60f)
                else -> label(texts, "↓ Download", 75f, 64f, 12)
            }
        }
        21 -> {
            val selection = ((p * 4).toInt() + 3) % 4
            box(5f, 15f, 140f, 18f, 5f, T.Track)
            box(6f + selection * 35, 16f, 33f, 16f, 4f, T.Mid)
            repeat(4) { label(texts, segments[it], 23f + it * 35, 28f, 10, T.Light) }
            repeat(8) { i ->
                val shape = when (selection) {
                    0 -> 1f - i / 8f
                    1 -> 1f - kotlin.math.abs(i - 3.5f) / 4f
                    2 -> kotlin.math.abs(i - 3.5f) / 4f
                    else -> (i + 1f) / 8f
                }
                val height = 12f + 44f * shape + 3f * wave(p * 4 - i / 8f)
                box(10f + i * 17, 103f - height, 11f, height, 2f, if (i % 2 == 0) T.White else T.Caption)
            }
        }
        22 -> {
            val angle = wave(p * 4) * 25 * exp(-3f * p)
            box(50f, 25f, 50f, 50f, 12f, T.Dark)
            rotate(angle, Offset(75f, 39f)) {
                path.reset()
                path.moveTo(64f, 61f)
                path.lineTo(67f, 55f)
                path.lineTo(67f, 44f)
                path.cubicTo(67f, 32f, 83f, 32f, 83f, 44f)
                path.lineTo(83f, 55f)
                path.lineTo(86f, 61f)
                path.close()
                drawPath(path, T.White, style = RowFourStroke)
                dot(75f, 65f, 2f)
            }
            dot(97f, 27f, 9f)
            label(texts, "3", 97f, 31f, 10, T.Track)
            label(texts, "Notifications on", 75f, 96f, 10, T.Caption)
        }
        23 -> inkSwitch(breath(p))
    }
}

internal fun DrawScope.inkSwitch(
    value: Float,
    color: androidx.compose.ui.graphics.Color = T.White,
    checkedKnob: androidx.compose.ui.graphics.Color = T.Background,
) {
    box(38f, 40f, 74f, 40f, 20f, T.Dark)
    box(38f, 40f, 40f + 34f * value, 40f, 20f, color.copy(alpha = value))
    val x = mix(58f, 92f, value)
    dot(x, 60f, 6f + 9f * value, androidx.compose.ui.graphics.lerp(T.White, checkedKnob, value))
    dot(x, 60f, 4f, androidx.compose.ui.graphics.lerp(T.White, color, value))
}
