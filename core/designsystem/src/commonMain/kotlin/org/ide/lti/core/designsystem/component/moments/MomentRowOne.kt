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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val snapX = floatArrayOf(35f, 115f, 75f, 115f, 35f, 35f, 35f)
private val snapY = floatArrayOf(20f, 20f, 60f, 100f, 100f, 20f, 20f)
private val snapTimes = floatArrayOf(0f, 1f / 12, 1f / 3, .5f, 2f / 3, 11f / 12, 1f)
private val tabStops = floatArrayOf(3f, 2f, 1f, 0f, 1f, 2f, 3f)
private val tabTimes = floatArrayOf(0f, .25f, .375f, .5f, .75f, .875f, 1f)

@Suppress("UnusedParameter") // same signature as the other rows' drawers
internal fun DrawScope.rowOne(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        0 -> activityBars(p)
        1 -> bloom(if (p < .85f) wave(p / 1.7f) * 1.1f else 0f)
        2 -> {
            box(15f, 0f, 120f, 120f, 12f, T.Track)
            repeat(9) { i -> box(23f + i % 3 * 40, 8f + i / 3 * 40, 24f, 24f, 5f, T.Dark) }
            box(
                timedSequence(snapX, snapTimes, p, 1f / 12, true) - 13,
                timedSequence(snapY, snapTimes, p, 1f / 12, true) - 13,
                26f,
                26f,
                6f,
                T.White,
            )
        }
        3 -> {
            val spread = ease((1f + wave(p)) / 2)
            repeat(5) { i ->
                rotate((i - 2f) * 16f * spread, Offset(75f, 97f)) {
                    card(57f, 33f - i * .6f, 36f, 48f, lerp(T.Dark, T.Light, i / 4f))
                }
            }
        }
        4 -> {
            box(0f, 45f, 150f, 30f, 15f, T.Track)
            val slot = timedSequence(tabStops, tabTimes, p, .12f)
            val moving = kotlin.math.abs(wave(slot / 2))
            box(6f + slot * 37f - moving * 3f, 48f, 27f + moving * 7f, 24f, 12f, T.White)
            repeat(4) { i ->
                val x = 19f + 37 * i
                val color = if (kotlin.math.abs(slot - i) < .4f) T.Dark else T.Caption
                when (i) {
                    0 -> {
                        line(x - 6, 60f, x, 54f, color)
                        line(x, 54f, x + 6, 60f, color)
                        line(x - 4, 59f, x - 4, 66f, color)
                        line(x + 4, 59f, x + 4, 66f, color)
                        line(x - 4, 66f, x + 4, 66f, color)
                    }
                    1 -> magnifier(x - 2, 58f, color)
                    2 -> label(texts, "♡", x, 67f, 20, color)
                    else -> {
                        ring(x, 56f, 3f, color)
                        line(x - 5, 65f, x, 61f, color)
                        line(x, 61f, x + 5, 65f, color)
                    }
                }
            }
        }
        5 -> activityBlocks(p)
    }
}

internal fun DrawScope.bloom(value: Float, color: androidx.compose.ui.graphics.Color = T.White) {
    rotate(30f * value, Offset(75f, 60f)) {
        repeat(6) { i ->
            rotate(i * 60f, Offset(75f, 60f)) {
                box(
                    68f - 4 * value,
                    57f - 44 * value,
                    14f + 8 * value,
                    8f + 43 * value,
                    13f,
                    lerp(T.Dark, color, value.coerceIn(0f, 1f)),
                )
            }
        }
    }
    dot(75f, 60f, 7f + 5f * value, T.Track)
}

internal fun DrawScope.card(x: Float, y: Float, w: Float, h: Float, color: androidx.compose.ui.graphics.Color) {
    box(x, y, w, h, 5f, color)
    box(x + 5, y + 5, w - 10, h * .46f, 2f, T.Mid)
    line(x + 5, y + h * .7f, x + w - 6, y + h * .7f, T.Mid, 2f)
    line(x + 5, y + h * .83f, x + w * .65f, y + h * .83f, T.Mid, 2f)
}
