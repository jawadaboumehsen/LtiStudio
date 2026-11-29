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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val odometerValues = floatArrayOf(30f, 42f, 53f, 42f, 30f, 19f, 8f, 19f, 30f)
private val tideClip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(33f, 18f, 117f, 102f)) }

internal fun DrawScope.rowFive(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        24 -> rocker(breath(p), texts)
        25 -> {
            dot(17f, 60f, 12f)
            line(14f, 56f, 14f, 64f, T.Track, 3f)
            line(20f, 56f, 20f, 64f, T.Track, 3f)
            repeat(40) { i ->
                val height = 4f + 29f * abs(wave(i * .17f + p)) * (.5f + .5f * cosine(i / 40f - p))
                line(36f + i * 2.8f, 60f - height, 36f + i * 2.8f, 60f + height, T.White, 1.5f)
            }
        }
        26 -> {
            val squash = abs(wave(p * 2))
            box(43f, 37f, 64f, 60f, 16f, T.Caption)
            scale(1f + .15f * squash, 1f - .3f * squash, Offset(75f, 90f)) {
                box(43f, 30f, 64f, 60f, 16f, T.White)
                if (p < .5f) {
                    line(68f, 50f, 68f, 70f, T.Track, 5f)
                    line(82f, 50f, 82f, 70f, T.Track, 5f)
                } else {
                    path.reset()
                    path.moveTo(68f, 48f)
                    path.lineTo(87f, 60f)
                    path.lineTo(68f, 72f)
                    path.close()
                    drawPath(path, T.Track)
                }
            }
        }
        27 -> searchField(1f - ease(((breath(p) - .5f) * 2).coerceIn(0f, 1f)), texts)
        28 -> odometer(sequence(odometerValues, p), texts, wave(p) >= 0)
        29 -> tide((.495f - .355f * cosine(p + .065f)).coerceIn(.14f, .85f), p, texts, path)
    }
}

internal fun DrawScope.rocker(value: Float, texts: MomentText) {
    box(30f, 35f, 90f, 50f, 8f, T.Track)
    box(33f, 37f + 4 * value, 41f, 44f - 4 * value, 5f, lerp(T.Light, T.Dark, value))
    box(76f, 41f - 4 * value, 41f, 40f + 4 * value, 5f, lerp(T.Dark, T.Light, value))
    label(texts, "I", 53f, 65f, 15, lerp(T.Track, T.Light, value))
    label(texts, "O", 96f, 65f, 15, lerp(T.Light, T.Track, value))
}

internal fun DrawScope.searchField(expanded: Float, texts: MomentText) {
    val width = 28f + 82f * expanded
    box(75f - width / 2, 46f, width, 28f, 14f, lerp(T.White, T.Dark, expanded))
    magnifier(75f - width / 2 + 12, 58f, lerp(T.Track, T.Caption, expanded))
    if (expanded > .4f) label(texts, "Search", 84f, 65f, 12, T.Caption.copy(alpha = expanded))
}

internal fun DrawScope.odometer(value: Float, texts: MomentText, increasing: Boolean = true) {
    box(10f, 40f, 130f, 40f, 20f, T.Track)
    dot(30f, 60f, 14f, if (increasing) T.Dark else T.Mid)
    dot(120f, 60f, 14f, if (increasing) T.Mid else T.Dark)
    label(texts, "−", 30f, 66f, 20)
    label(texts, "+", 120f, 66f, 20)
    val whole = value.toInt().coerceIn(0, 99)
    val fraction = value - whole
    clipRect(48f, 43f, 100f, 77f) {
        label(texts, texts.padded[whole], 75f, 68f - fraction * 26, 20)
        label(texts, texts.padded[(whole + 1).coerceAtMost(99)], 75f, 94f - fraction * 26, 20)
    }
}

internal fun DrawScope.tide(value: Float, phase: Float, texts: MomentText, path: Path) {
    dot(75f, 60f, 42f, T.Track)
    clipPath(tideClip) {
        repeat(2) { layer ->
            path.reset()
            path.moveTo(31f, 105f)
            for (x in 31..119 step 2) {
                val y = 102f - value * 84f + 4f * wave(x / 70f + phase + layer * .25f)
                path.lineTo(x.toFloat(), y)
            }
            path.lineTo(119f, 105f)
            path.close()
            drawPath(path, if (layer == 0) T.Mid else T.White)
        }
        label(
            texts,
            texts.percentages[(value * 100).roundToInt().coerceIn(0, 100)],
            75f,
            65f,
            15,
            if (value > .5f) T.Track else T.White,
        )
    }
}
