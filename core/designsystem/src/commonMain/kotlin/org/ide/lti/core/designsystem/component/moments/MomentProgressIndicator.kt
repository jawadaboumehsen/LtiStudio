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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.rememberTextMeasurer
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.ComponentSize
import kotlin.math.min

enum class MomentProgressStyle { DownloadRing, Tide }

/** Real progress only. Unknown/non-finite values stay indeterminate; 100% never implies installation success. */
@Composable
fun MomentProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier,
    style: MomentProgressStyle = MomentProgressStyle.DownloadRing,
) {
    val value = progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    if (value == null) {
        MomentActivityIndicator(modifier, style = MomentActivityStyle.EclipseHalf)
        return
    }
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = AlphaTokens.Hover)
    val time = rememberMomentClock(playing = style == MomentProgressStyle.Tide, stepped = true)
    val texts = if (style == MomentProgressStyle.Tide) {
        val measurer = rememberTextMeasurer(cacheSize = 16)
        remember(measurer) { MomentText(measurer) }
    } else {
        null
    }
    val path = remember { Path() }
    Canvas(modifier.size(ComponentSize.IconButtonSize).progressSemantics(value)) {
        when (style) {
            MomentProgressStyle.DownloadRing -> {
                val stroke = min(size.width, size.height) * .08f
                val bounds = Size(size.width - stroke, size.height - stroke)
                val origin = Offset(stroke / 2, stroke / 2)
                drawArc(track, 0f, 360f, false, origin, bounds, style = Stroke(stroke))
                drawArc(color, -90f, value * 360f, false, origin, bounds, style = Stroke(stroke))
                val length = min(size.width, size.height) * .2f
                drawLine(color, center - Offset(0f, length), center + Offset(0f, length), strokeWidth = stroke)
                val tip = center + Offset(0f, length)
                drawLine(color, center + Offset(-length / 2, length / 2), tip, strokeWidth = stroke)
                drawLine(color, center + Offset(length / 2, length / 2), tip, strokeWidth = stroke)
            }
            MomentProgressStyle.Tide -> {
                val factor = min(size.width, size.height) / 90f
                withTransform({
                    translate(size.width / 2 - 75 * factor, size.height / 2 - 60 * factor)
                    scale(factor, factor, Offset.Zero)
                }) { tide(value, time.value / 12f, checkNotNull(texts), path) }
            }
        }
    }
}
