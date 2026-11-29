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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Integer cycle counts guarantee all poses return to their initial state after exactly twelve seconds. */
enum class UiMoment(val title: String, val cycles: Int) {
    BarsFade("Bars Fade", 12),
    BloomToggle("Bloom Toggle", 7),
    SnapGrid("Snap Grid", 4),
    CardFan("Card Fan", 6),
    GooeyTabBar("Gooey Tab Bar", 6),
    BlocksScale("Blocks Scale", 4),
    StretchToggle("Stretch Toggle", 9),
    MergeDrops("Merge Drops", 6),
    PaperPlane("Paper Plane", 6),
    DetentDial("Detent Dial", 7),
    DominoRow("Domino Row", 9),
    PebbleRating("Pebble Rating", 9),
    JellyPad("Jelly Pad", 6),
    SwipeConfirm("Swipe Confirm", 9),
    Bookmark("Bookmark", 5),
    DepthStack("Depth Stack", 8),
    MenuMorph("Menu Morph", 9),
    ElasticString("Elastic String", 9),
    RipplePad("Ripple Pad", 9),
    WormDots("Worm Dots", 6),
    DownloadRing("Download Ring", 7),
    LeafTabs("Leaf Tabs", 6),
    BellToggle("Bell Toggle", 9),
    InkSwitch("Ink Switch", 9),
    RockerSwitch("Rocker Switch", 12),
    ScrubWave("Scrub Wave", 7),
    SquashPlay("Squash Play", 12),
    RubberSearch("Rubber Search", 7),
    Odometer("Odometer", 4),
    TideProgress("Tide Progress", 5),
    EclipseHalf("Eclipse Half", 8),
    MagnetGrid("Magnet Grid", 5),
    Checklist("Checklist", 6),
    FlipCoin("Flip Coin", 8),
    RadialMenu("Radial Menu", 7),
    DotRevolve("Dot Revolve", 12),
    ;

    fun phase(seconds: Float): Float = (((seconds % 12f) * cycles / 12f) % 1f + 1f) % 1f
    val number: String = (ordinal + 1).toString().padStart(2, '0')
    fun next(delta: Int): UiMoment = entries[((ordinal + delta) % entries.size + entries.size) % entries.size]
}

internal fun wave(p: Float): Float = sin(p * (2 * PI).toFloat())
internal fun cosine(p: Float): Float = cos(p * (2 * PI).toFloat())
internal fun ease(p: Float): Float = p.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
internal fun mix(a: Float, b: Float, p: Float): Float = a + (b - a) * p
internal fun breath(p: Float): Float = (1f - cosine(p)) / 2f
internal fun springPose(p: Float): Float = 1f - exp(-8f * p.coerceIn(0f, 1f)) * cos(10f * p)
internal fun sequence(values: FloatArray, p: Float, spring: Boolean = false): Float {
    val x = p.coerceIn(0f, .999999f) * (values.size - 1)
    val index = x.toInt()
    val amount = if (spring) springPose(x - index) else ease(x - index)
    return mix(values[index], values[index + 1], amount)
}

/** Move near each arrival time and hold between hops rather than continuously drifting through slots. */
internal fun timedSequence(
    values: FloatArray,
    times: FloatArray,
    phase: Float,
    transition: Float,
    spring: Boolean = false,
): Float {
    var next = 1
    while (next < times.lastIndex && phase >= times[next]) next++
    val start = maxOf(times[next - 1], times[next] - transition)
    return when {
        phase <= start -> values[next - 1]
        phase >= times[next] -> values[next]
        else -> {
            val local = (phase - start) / (times[next] - start)
            mix(values[next - 1], values[next], if (spring) springPose(local) else ease(local))
        }
    }
}

internal class MomentGeometry(width: Float, height: Float) {
    val scale = min(width / 1080f, height / 1350f).coerceAtLeast(0f)
    val origin = Offset((width - 1080f * scale) / 2f, (height - 1350f * scale) / 2f)
    fun tile(index: Int): Rect = boardRect(29f + index % 6 * 172.4f, 107f + index / 6 * 198.3f, 161f, 186f)
    fun boardRect(x: Float, y: Float, w: Float, h: Float): Rect = Rect(
        origin.x + x * scale,
        origin.y + y * scale,
        origin.x + (x + w) * scale,
        origin.y + (y + h) * scale,
    )
}
