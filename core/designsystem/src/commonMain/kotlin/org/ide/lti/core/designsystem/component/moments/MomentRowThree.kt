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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.exp
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val RowThreeStroke = Stroke(2.5f)

internal fun DrawScope.rowThree(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        12 -> {
            val hop = abs(wave(p))
            val squash = exp(-90f * (p * 2f % 1f - .5f) * (p * 2f % 1f - .5f))
            box(46f, 94f, 58f, 8f, 8f, T.Track)
            rotate(wave(p) * 12, Offset(75f, 60f)) {
                scale(1f + .5f * squash, 1f - .5f * squash, Offset(75f, 78f - 36f * hop)) {
                    box(51f, 54f - 36f * hop, 48f, 48f, 14f, T.Light)
                    box(57f, 58f - 36f * hop, 36f, 6f, 4f, T.White)
                }
            }
        }
        13 -> swipe(ease((p / .75f).coerceIn(0f, 1f)), texts)
        14 -> {
            val fill = breath(p) > .4f
            val pop = 1f + .15f * exp(-12f * ((p + .7f) % 1f))
            scale(pop, pop, Offset(75f, 60f)) {
                box(50f, 35f, 50f, 50f, 12f, if (fill) T.Mid else T.Dark)
                bookmark(75f, 60f, fill, path)
            }
        }
        15 -> repeat(3) { i ->
            val depth = (i / 3f + p) % 1f
            val s = mix(.65f, 1f, depth)
            scale(s, s, Offset(75f, 60f)) {
                card(45f + 24 * wave(depth), 30f + 25 * depth, 60f, 44f, lerp(T.Mid, T.Light, depth))
            }
        }
        16 -> menu(breath(p))
        17 -> {
            val amplitude = 35f * wave(p * 3) * exp(-4f * p) * kotlin.math.sin(p * kotlin.math.PI).toFloat()
            path.reset()
            path.moveTo(8f, 60f)
            path.cubicTo(45f, 60f - amplitude, 105f, 60f + amplitude, 142f, 60f)
            drawPath(path, T.White, style = RowThreeStroke)
            dot(8f, 60f, 3f)
            dot(142f, 60f, 3f)
        }
    }
}

internal fun DrawScope.swipe(value: Float, texts: MomentText) {
    box(0f, 46f, 150f, 28f, 14f, T.Dark)
    box(0f, 46f, 27f + value * 123f, 28f, 14f, T.Caption)
    label(texts, "›››", 83f, 66f, 15, T.Mid)
    dot(14f + value * 122, 60f, 13f)
    if (value > .95f) check(14f + value * 122, 60f, 6f) else label(texts, "→", 14f + value * 122, 65f, 15, T.Track)
}

internal fun DrawScope.menu(value: Float) {
    rotate(wave(value * .5f) * 10, Offset(75f, 60f)) {
        box(47f, 32f, 56f, 56f, 14f, lerp(T.Dark, T.Mid, value))
        rotate(45f * value, Offset(75f, 60f)) { line(62f, 60f - 8 * (1 - value), 88f, 60f - 8 * (1 - value)) }
        line(62f, 60f, 88f, 60f, T.White.copy(alpha = 1 - value))
        rotate(-45f * value, Offset(75f, 60f)) { line(62f, 60f + 8 * (1 - value), 88f, 60f + 8 * (1 - value)) }
    }
}
