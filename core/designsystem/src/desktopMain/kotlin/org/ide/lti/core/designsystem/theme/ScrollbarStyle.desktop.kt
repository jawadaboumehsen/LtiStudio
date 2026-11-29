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

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

@Composable
internal actual fun ProvidePlatformScrollbarStyle(content: @Composable () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val unhoverColor = colorScheme.onSurfaceVariant.copy(alpha = AlphaTokens.Muted)
    val hoverColor = colorScheme.primary.copy(alpha = AlphaTokens.Intense)
    val scrollbarStyle = remember(unhoverColor, hoverColor) {
        ScrollbarStyle(
            minimalHeight = Spacing.ExtraLarge,
            thickness = Spacing.Small,
            shape = GlassShapes.Capsule,
            hoverDurationMillis = MotionDuration.Fast,
            unhoverColor = unhoverColor,
            hoverColor = hoverColor,
        )
    }
    CompositionLocalProvider(LocalScrollbarStyle provides scrollbarStyle, content = content)
}
