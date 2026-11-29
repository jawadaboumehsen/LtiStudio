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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import dev.chrisbanes.haze.glass.GlassReducedMotionPolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.MotionDuration

/** One clock for the entire gallery; callers read the returned state only during drawing. */
@Composable
internal fun rememberMomentClock(playing: Boolean = true, restart: Int = 0, stepped: Boolean = false): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    val resetSeen = remember { intArrayOf(restart) }
    val reduced = GlassTheme.reducedMotionPolicy == GlassReducedMotionPolicy.Reduced
    LaunchedEffect(playing, restart, reduced, stepped) {
        if (resetSeen[0] != restart) {
            time.floatValue = 0f
            resetSeen[0] = restart
        }
        if (!playing || reduced) return@LaunchedEffect
        val motionScale = currentCoroutineContext()[MotionDurationScale]
        if (motionScale?.scaleFactor == 0f) return@LaunchedEffect
        val base = time.floatValue
        var started = -1L
        while (isActive) {
            withFrameNanos { now ->
                if (started < 0L) started = now
                val loopNanos = (now - started) % 12_000_000_000L
                time.floatValue = (base + loopNanos / 1_000_000_000f) % 12f
            }
            if (stepped) delay(MotionDuration.SpinnerStep.toLong())
        }
    }
    return time
}
