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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import dev.chrisbanes.haze.glass.GlassReducedMotionPolicy
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.MomentTokens
import org.ide.lti.core.designsystem.theme.MotionSpring
import kotlin.math.min

/** All 36 independent visual components share this renderer. Supply one clock to synchronize a group. */
@Composable
fun MomentAnimation(moment: UiMoment, modifier: Modifier = Modifier, clock: State<Float>? = null) {
    val time = clock ?: rememberMomentClock(stepped = true)
    MomentVisual(moment, modifier) { moment.phase(time.value) }
}

/** A timer-free component. Read a caller-owned pose during drawing for gesture/state-driven use. */
@Composable
fun MomentVisual(moment: UiMoment, modifier: Modifier = Modifier, phase: () -> Float) {
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val texts = remember(measurer) { MomentText(measurer) }
    val path = remember { Path() }
    Canvas(modifier.defaultMinSize(ComponentSize.ActionCardHeight, ComponentSize.ActionCardHeight).clipToBounds()) {
        val factor = min(size.width / 150f, size.height / 120f)
        withTransform({
            translate((size.width - 150 * factor) / 2, (size.height - 120 * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) { drawMoment(moment, phase().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f, texts, path) }
    }
}

/** A restrained eight-Hz production loading indicator; only the opt-in gallery runs at display rate. */
@Composable
fun MomentActivityIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    style: MomentActivityStyle = MomentActivityStyle.DotRevolve,
) {
    val time = rememberMomentClock(stepped = true)
    Canvas(modifier.size(ComponentSize.IconButtonSize).progressSemantics()) {
        val factor = min(size.width, size.height) / 90f
        withTransform({
            translate(size.width / 2 - 75 * factor, size.height / 2 - 60 * factor)
            scale(factor, factor, Offset.Zero)
        }) { activity(style, style.moment.phase(time.value), color) }
    }
}

enum class MomentSwitchStyle { Stretch, Bloom, Ink, Rocker }

/** An actual controlled switch: its checked state comes from the caller, never an autoplay loop. */
@Composable
fun MomentSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    style: MomentSwitchStyle = MomentSwitchStyle.Stretch,
) {
    val reduced = GlassTheme.reducedMotionPolicy == GlassReducedMotionPolicy.Reduced
    val pose = animateFloatAsState(
        if (checked) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = MotionSpring.DampingRatioNavigation),
        label = "Moment switch",
    )
    val texts = if (style == MomentSwitchStyle.Rocker) {
        val measurer = rememberTextMeasurer(cacheSize = 8)
        remember(measurer) { MomentText(measurer) }
    } else {
        null
    }
    val knob = if (activeColor.luminance() > .4f) MomentTokens.Background else MomentTokens.White
    Canvas(
        modifier.size(MomentTokens.SwitchWidth, MomentTokens.HitSize)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        val artWidth = when (style) {
            MomentSwitchStyle.Stretch -> 150f
            MomentSwitchStyle.Bloom -> 120f
            MomentSwitchStyle.Ink -> 84f
            MomentSwitchStyle.Rocker -> 100f
        }
        val factor = min(size.width / artWidth, size.height / if (style == MomentSwitchStyle.Bloom) 120f else 70f)
        withTransform({
            translate((size.width - factor * 150) / 2, (size.height - factor * 120) / 2)
            scale(factor, factor, Offset.Zero)
        }) {
            val value = pose.value.coerceIn(0f, 1f)
            when (style) {
                MomentSwitchStyle.Stretch -> stretchSwitch(value, activeColor, knob)
                MomentSwitchStyle.Bloom -> bloom(value, activeColor)
                MomentSwitchStyle.Ink -> inkSwitch(value, activeColor, knob)
                MomentSwitchStyle.Rocker -> rocker(value, checkNotNull(texts))
            }
        }
    }
}
