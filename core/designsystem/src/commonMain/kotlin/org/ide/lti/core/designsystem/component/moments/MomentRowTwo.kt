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
import kotlin.math.roundToInt
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val RowTwoStroke = Stroke(2f)

internal fun DrawScope.rowTwo(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        6 -> stretchSwitch((1f + wave(p)) / 2)
        7 -> {
            val distance = 15f + 43f * breath(p)
            rotate(90f * wave(p), Offset(75f, 60f)) {
                dot(75f - distance / 2f, 60f, 22f)
                dot(75f + distance / 2f, 60f, 13f)
                // Analytic liquid bridge avoids a separate blur/render pass per frame.
                if (distance < 48f) {
                    val neck = 11f * (1f - (distance - 15f) / 33f)
                    path.reset()
                    path.moveTo(75f - distance / 2, 43f)
                    path.cubicTo(75f, 60f - neck, 75f, 60f - neck, 75f + distance / 2, 49f)
                    path.lineTo(75f + distance / 2, 71f)
                    path.cubicTo(75f, 60f + neck, 75f, 60f + neck, 75f - distance / 2, 77f)
                    path.close()
                    drawPath(path, T.White)
                }
            }
        }
        8 -> {
            val sent = p < .4f
            box(25f, 42f, 100f, 36f, 18f, if (sent) T.Dark else T.White)
            label(texts, if (sent) "Sent" else "Send", 75f, 65f, 13, if (sent) T.Caption else T.Dark)
            val fly = if (p < .4f) ease(p / .4f) else ease((p - .65f) / .35f) - 1f
            val x = 76f + fly * 90f
            val y = 58f - fly * 65f
            path.reset()
            path.moveTo(x - 13, y + 1)
            path.lineTo(x + 13, y - 9)
            path.lineTo(x + 2, y + 14)
            path.lineTo(x - 2, y + 4)
            path.close()
            drawPath(path, T.White, style = RowTwoStroke)
        }
        9 -> dial(((1f - cosine(p + .1f)) * 5f).roundToInt().coerceIn(0, 10), texts)
        10 -> repeat(7) { i ->
            val rise = ease((p - i * .035f) / .14f)
            val fall = ease((p - .55f - i * .025f) / .15f)
            val angle = 80f * (1 - rise + fall).coerceIn(0f, 1f)
            rotate(angle, Offset(27f + i * 15, 82f)) { box(23f + i * 15, 42f, 8f, 40f, 3f, T.White) }
        }
        11 -> rating(1 + ((p + .2f) % 1f * 5).toInt(), texts)
    }
}

internal fun DrawScope.dial(value: Int, texts: MomentText) {
    dot(75f, 60f, 35f, T.Track)
    ring(75f, 60f, 35f, T.Mid, 1f)
    repeat(11) { i ->
        rotate(-140f + i * 28f, Offset(75f, 60f)) {
            line(75f, 17f, 75f, if (i == value) 9f else 13f, if (i == value) T.White else T.Mid)
        }
    }
    rotate(-140f + value * 28f, Offset(75f, 60f)) { line(75f, 31f, 75f, 38f) }
    label(texts, texts.digits[value.coerceIn(0, 10)], 75f, 67f, 20)
}

internal fun DrawScope.rating(value: Int, texts: MomentText) {
    repeat(5) { i ->
        val selected = i < value
        val radius = 6f + i * 1.5f
        box(
            20f + i * 24 - radius,
            52f - radius - if (selected) 5 else 0,
            radius * 2,
            radius * 2.4f,
            radius,
            if (selected) T.White else T.Mid,
        )
    }
    label(texts, texts.ratings[value.coerceIn(0, 5)], 75f, 96f, 11, T.Caption)
}
