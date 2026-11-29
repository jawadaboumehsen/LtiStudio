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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.min
import kotlin.math.roundToInt
import org.ide.lti.core.designsystem.theme.MomentTokens as T

internal fun DrawScope.drawMomentBoard(
    geometry: MomentGeometry,
    seconds: Float,
    playing: Boolean,
    texts: MomentText,
    path: Path,
) {
    if (geometry.scale <= 0f) return
    withTransform({
        translate(geometry.origin.x, geometry.origin.y)
        scale(geometry.scale, geometry.scale, Offset.Zero)
    }) {
        // System fonts vary in width; keep the title inside its column.
        val titleScale = min(1f, 234f / texts.layout("UI Moments", 46).size.width)
        withTransform({
            translate(33f, 0f)
            scale(titleScale, 1f, Offset.Zero)
        }) { label(texts, "UI Moments", 0f, 72f, 46, centered = false) }
        label(texts, "36 Animations · 6 × 6", 283f, 72f, 29, T.Light, false)
        val caption = "MICRO INTERACTIONS   04"
        label(texts, caption, 1047f - texts.layout(caption, 14).size.width, 65f, 14, T.Caption, false)
        UiMoment.entries.forEach { moment ->
            val x = 29f + moment.ordinal % 6 * 172.4f
            val y = 107f + moment.ordinal / 6 * 198.3f
            box(x, y, 161f, 186f, 10f, T.Border)
            box(x + 1.5f, y + 1.5f, 158f, 183f, 9f, T.Tile)
            label(texts, moment.number, x + 12, y + 23, 13, T.Mid, false)
            label(texts, moment.title, x + 80, y + 170, 18, T.Light)
            clipRect(x + 1.5f, y + 1.5f, x + 159.5f, y + 184.5f) {
                translate(x + 5, y + 20) { drawMoment(moment, moment.phase(seconds), texts, path) }
            }
        }
        label(texts, "Tap any tile to open it", 33f, 1318f, 13, T.Caption, false)
        val status = if (playing) "12 s loop · 36 / 36" else "Paused · 36 / 36"
        label(texts, status, 1047f - texts.layout(status, 13).size.width, 1318f, 13, T.Caption, false)
        box(29f, 1336f, 1022f, 2f, 0f, T.Track)
        box(29f, 1336f, 1022f * ((seconds % 12f) / 12f), 2f, 0f, T.Caption)
    }
}

internal fun DrawScope.drawExpandedMoment(
    start: Rect,
    moment: UiMoment,
    amount: Float,
    seconds: Float,
    texts: MomentText,
    path: Path,
) {
    drawRect(T.Background.copy(alpha = amount))
    val width = min(size.width - 40, 650f).coerceAtLeast(1f)
    val height = min(size.height - 120, 700f).coerceAtLeast(1f)
    val target = Rect(
        (size.width - width) / 2,
        (size.height - height) / 2,
        (size.width + width) / 2,
        (size.height + height) / 2,
    )
    val rect = Rect(
        mix(start.left, target.left, amount),
        mix(start.top, target.top, amount),
        mix(start.right, target.right, amount),
        mix(start.bottom, target.bottom, amount),
    )
    box(rect.left, rect.top, rect.width, rect.height, mix(10f, 24f, amount), T.Border)
    box(rect.left + 1, rect.top + 1, rect.width - 2, rect.height - 2, mix(9f, 23f, amount), T.Tile)
    val artWidth = mix(start.width * .92f, min(width * .85f, 450f), amount)
    val factor = artWidth / 150f
    withTransform({
        translate(rect.center.x - artWidth / 2, rect.center.y - 60 * factor - 10 * amount)
        scale(factor, factor, Offset.Zero)
    }) { drawMoment(moment, moment.phase(seconds), texts, path) }
    label(texts, moment.number, rect.left + 20, rect.top + 32, 14, T.Caption, false)
    label(
        texts,
        moment.title,
        rect.center.x,
        rect.bottom - mix(16f, 70f, amount),
        mix(18f, 28f, amount).roundToInt(),
        T.Light,
    )
    if (amount > .85f) {
        label(texts, "Swipe to explore · Tap to return", rect.center.x, rect.bottom - 35, 13, T.Caption)
        label(texts, "×", rect.right - 25, rect.top + 33, 28, T.Caption)
        val hitSize = T.HitSize.toPx()
        val y = size.height - hitSize / 2 - 8
        dot(size.width / 2 - hitSize * 1.5f, y, hitSize / 2, T.Track)
        dot(size.width / 2 + hitSize * 1.5f, y, hitSize / 2, T.Track)
        label(texts, "←", size.width / 2 - hitSize * 1.5f, y + 7, 20)
        label(texts, "→", size.width / 2 + hitSize * 1.5f, y + 7, 20)
        label(texts, moment.number, size.width / 2, y + 5, 13, T.Caption)
    }
}
