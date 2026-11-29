/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.display

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import org.ide.lti.core.designsystem.theme.BrandColors
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.StrokeWidth

private const val LAYER_COUNT = 3
private const val LAYER_OFFSET_START = 0.08f
private const val LAYER_OFFSET_STEP = 0.22f
private const val DIAMETER_HALF = 0.50f
private const val RIGHT_X = 0.88f
private const val LEFT_X = 0.12f
private const val VERTICAL_HALF = 0.20f
private const val VERTICAL_FULL = 0.40f

/**
 * Branded geometric mark for LtiRom Studio consisting of three stacked isometric layers.
 */
@Composable
fun LtiRomStudioMark(modifier: Modifier = Modifier, tint: Color = BrandColors.OnLogoBadge) {
    Box(
        modifier = modifier
            .size(IconSize.Large)
            .drawWithCache {
                val lineStyle = Stroke(
                    width = StrokeWidth.Standard.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val paths = List(LAYER_COUNT) { layer ->
                    val offset = size.height * (LAYER_OFFSET_START + layer * LAYER_OFFSET_STEP)
                    Path().apply {
                        moveTo(size.width * DIAMETER_HALF, offset)
                        lineTo(size.width * RIGHT_X, offset + size.height * VERTICAL_HALF)
                        lineTo(size.width * DIAMETER_HALF, offset + size.height * VERTICAL_FULL)
                        lineTo(size.width * LEFT_X, offset + size.height * VERTICAL_HALF)
                        close()
                    }
                }
                onDrawBehind {
                    for (path in paths) {
                        drawPath(path = path, color = tint, style = lineStyle)
                    }
                }
            },
    )
}
