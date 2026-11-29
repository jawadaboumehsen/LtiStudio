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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import dev.chrisbanes.haze.glass.GlassReducedMotionPolicy
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.MomentTokens
import org.ide.lti.core.designsystem.theme.MotionSpring
import kotlin.math.abs
import kotlin.math.roundToInt

/** An opt-in motion lab. The single clock is read in draw, not composition, for all thirty-six tiles. */
@Suppress("CyclomaticComplexMethod") // keyboard, gesture and expansion handling of one board
@Composable
fun UiMomentsGallery(modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    var painted by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var restart by remember { mutableIntStateOf(0) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val time = rememberMomentClock(playing, restart)
    val focus = remember { FocusRequester() }
    LaunchedEffect(selected) { if (selected >= 0) focus.requestFocus() }
    val reduced = GlassTheme.reducedMotionPolicy == GlassReducedMotionPolicy.Reduced
    val zoom = animateFloatAsState(
        if (selected >= 0) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = MotionSpring.DampingRatioNavigation),
        label = "Moment expansion",
    )
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val texts = remember(measurer) { MomentText(measurer) }
    val path = remember { Path() }
    val geometry = remember(viewport) { MomentGeometry(viewport.width.toFloat(), viewport.height.toFloat()) }
    fun open(index: Int) {
        painted = index
        selected = index
    }
    fun navigate(delta: Int) {
        open(UiMoment.entries[painted].next(delta).ordinal)
    }

    Box(
        modifier.fillMaxSize().background(MomentTokens.Background).testTag("UiMomentsGallery")
            .onSizeChanged { viewport = it }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.Escape -> if (selected >= 0) {
                            selected = -1
                            true
                        } else {
                            false
                        }
                        Key.DirectionLeft -> if (selected >= 0) {
                            navigate(-1)
                            true
                        } else {
                            false
                        }
                        Key.DirectionRight -> if (selected >= 0) {
                            navigate(1)
                            true
                        } else {
                            false
                        }
                        Key.R -> {
                            restart++
                            true
                        }
                        else -> false
                    }
                }
            }.focusRequester(focus).focusable()
            .pointerInput(selected) {
                if (selected >= 0) {
                    var travel = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { travel = 0f },
                        onDragEnd = {
                            if (abs(travel) > MomentTokens.HitSize.toPx()) navigate(if (travel < 0) 1 else -1)
                        },
                        onDragCancel = { travel = 0f },
                    ) { change, amount ->
                        change.consume()
                        travel += amount
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val progress = zoom.value.coerceIn(0f, 1f)
            val seconds = time.value
            if (progress < 1f) drawMomentBoard(geometry, seconds, playing && !reduced, texts, path)
            if (progress > 0f) {
                drawExpandedMoment(
                    geometry.tile(painted),
                    UiMoment.entries[painted],
                    progress,
                    seconds,
                    texts,
                    path,
                )
            }
        }
        MomentHitTargets(
            geometry, viewport, selected, playing,
            onOpen = ::open, onReset = { restart++ }, onPause = { playing = !playing },
            onClose = { selected = -1 }, onPrevious = { navigate(-1) }, onNext = { navigate(1) },
        )
    }
}

@Composable
private fun MomentHitTargets(
    geometry: MomentGeometry,
    viewport: IntSize,
    selected: Int,
    playing: Boolean,
    onOpen: (Int) -> Unit,
    onReset: () -> Unit,
    onPause: () -> Unit,
    onClose: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val expanded = selected >= 0
    Layout(modifier = Modifier.fillMaxSize(), content = {
        if (!expanded) {
            MomentHit("Restart all animations", "MomentReset", onReset)
            UiMoment.entries.forEach { moment ->
                MomentHit(moment.title, "Moment${moment.number}", { onOpen(moment.ordinal) })
            }
            MomentHit(if (playing) "Pause animations" else "Resume animations", "MomentPause", onPause)
        } else {
            MomentHit("Close ${UiMoment.entries[selected].title}", "MomentClose", onClose)
            MomentHit("Previous animation", "MomentPrevious", onPrevious)
            MomentHit("Next animation", "MomentNext", onNext)
        }
    }) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else viewport.width
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else viewport.height
        val hitSize = MomentTokens.HitSize.toPx()
        val boxes = if (expanded) {
            listOf(
                Rect(0f, 0f, width.toFloat(), height.toFloat()),
                Rect(width / 2f - hitSize * 2, height - hitSize - 8f, width / 2f - hitSize, height - 8f),
                Rect(width / 2f + hitSize, height - hitSize - 8f, width / 2f + hitSize * 2, height - 8f),
            )
        } else {
            listOf(geometry.boardRect(29f, 20f, 250f, 65f)) +
                UiMoment.entries.map { geometry.tile(it.ordinal) } + listOf(geometry.boardRect(780f, 1292f, 270f, 38f))
        }
        val placeables = measurables.mapIndexed { index, measurable ->
            val rect = boxes[index]
            val w = rect.width.roundToInt().coerceAtLeast(0)
            val h = rect.height.roundToInt().coerceAtLeast(0)
            measurable.measure(Constraints.fixed(w, h))
        }
        layout(width.coerceAtLeast(0), height.coerceAtLeast(0)) {
            placeables.forEachIndexed { index, placeable ->
                placeable.place(boxes[index].left.roundToInt(), boxes[index].top.roundToInt())
            }
        }
    }
}

@Composable
private fun MomentHit(label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.testTag(tag).semantics { contentDescription = label }
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
    )
}
