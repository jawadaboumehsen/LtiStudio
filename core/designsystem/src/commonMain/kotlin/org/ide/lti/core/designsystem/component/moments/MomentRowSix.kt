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
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.abs
import kotlin.math.sqrt
import org.ide.lti.core.designsystem.theme.MomentTokens as T

private val checklistLabels = arrayOf("Gather requirements", "Sketch wireframes", "Write the handoff")
private val radialLabels = arrayOf("♡", "▯", "↑", "×", "○")

@Suppress("UnusedParameter") // same signature as the other rows' drawers
internal fun DrawScope.rowSix(id: Int, p: Float, texts: MomentText, path: Path) {
    when (id) {
        30 -> activityEclipse(p)
        31 -> {
            val mx = 75f + cosine(p) * 45
            val my = 60f + wave(p) * 30
            repeat(35) { i ->
                val x = 27f + i % 7 * 16f
                val y = 28f + i / 7 * 16f
                val d = sqrt((x - mx) * (x - mx) + (y - my) * (y - my))
                val pull = (1f - d / 40f).coerceIn(0f, 1f)
                val radius = 1.5f + pull * 4f
                box(
                    x + (mx - x) * pull * .25f - radius,
                    y + (my - y) * pull * .25f - radius,
                    radius * 2,
                    radius * 2,
                    2f,
                    androidx.compose.ui.graphics.lerp(T.Mid, T.White, pull),
                )
            }
        }
        32 -> checklist(((p + 1f / 3f) % 1f * 6).toInt().let { if (it <= 3) it else 6 - it }, texts)
        33 -> {
            val hop = abs(wave(p))
            box(53f, 95f, 44f, 6f, 6f, T.Track)
            val horizontal = abs(cosine(p / 2f)).coerceAtLeast(.05f)
            scale(horizontal, 1f, Offset(75f, 60f - hop * 18)) {
                dot(75f, 60f - hop * 18, 25f, T.Caption)
                dot(75f, 58f - hop * 18, 23f, T.White)
                ring(75f, 58f - hop * 18, 19f, T.Light, 1f)
                label(texts, "☾", 75f, 66f - hop * 18, 28, T.Caption)
            }
        }
        34 -> radial(breath(p), texts)
        35 -> activityDot(p, trackColor = T.Mid)
    }
}

internal fun DrawScope.checklist(checked: Int, texts: MomentText) {
    repeat(3) { i ->
        val y = 24f + i * 27
        box(10f, y, 130f, 22f, 5f, T.Track)
        box(16f, y + 5, 12f, 12f, 3f, if (i < checked) T.White else T.Mid)
        if (i < checked) check(22f, y + 11, 4f)
        label(texts, checklistLabels[i], 35f, y + 15, 10, if (i < checked) T.Caption else T.Light, false)
        if (i < checked) line(35f, y + 11, 130f, y + 11, T.Mid, 1f)
    }
}

internal fun DrawScope.radial(expanded: Float, texts: MomentText) {
    repeat(5) { i ->
        val angle = (i - 2f) / 10f
        val x = 75f + wave(angle) * 55 * expanded
        val y = 80f - cosine(angle) * 55 * expanded
        dot(x, y, 13f * expanded, T.Mid)
        if (expanded > .2f) label(texts, radialLabels[i], x, y + 5, 15, T.White.copy(alpha = expanded))
    }
    dot(75f, 80f, 18f)
    rotate(45f * expanded, Offset(75f, 80f)) {
        line(68f, 80f, 82f, 80f, T.Track)
        line(75f, 73f, 75f, 87f, T.Track)
    }
}
