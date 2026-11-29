/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Grayscale reference artwork, intentionally independent of the surrounding Studio theme. */
object MomentTokens {
    val Background = MomentColors.Background
    val Tile = MomentColors.Tile
    val Border = MomentColors.Border
    val White = MomentColors.White
    val Light = MomentColors.Light
    val Mid = MomentColors.Mid
    val Dark = MomentColors.Dark
    val Track = MomentColors.Track
    val Caption = MomentColors.Caption
    val SwitchWidth = MomentDimens.SwitchWidth
    val SwitchHeight = MomentDimens.SwitchHeight
    val HitSize = MomentDimens.HitSize

    /** Sizes are in the fixed reference canvas, which is uniformly scaled at draw time. */
    fun typography(size: Int): TextStyle = TextStyle(
        fontSize = size.sp,
        fontFamily = FontFamily.SansSerif,
        fontWeight = when (size) {
            46 -> FontWeight.Bold
            20, 28 -> FontWeight.SemiBold
            else -> FontWeight.Normal
        },
    )
}
