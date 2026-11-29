/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.performance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.navigation.GlassSidebarItem
import org.ide.lti.core.designsystem.component.progress.GlassProgressBar
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.designsystem.theme.Spacing
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies draw-phase animation deferral in [GlassProgressBar], [GlassChip], and [GlassSidebarItem]:
 * animating progress floats and hover/selection colors must advance in the Draw phase without
 * triggering parent/host recompositions per animation frame.
 */
@OptIn(ExperimentalTestApi::class)
class ColorAndProgressDeferralPerformanceTest {

    @Test
    fun glassProgressBarDefersFloatAnimationToDrawPhase() = runDesktopComposeUiTest {
        mainClock.autoAdvance = false
        var progress by mutableFloatStateOf(0.1f)
        var parentCompositions = 0

        setContent {
            LtiTheme(effectsEnabled = false) {
                parentCompositions++
                GlassProgressBar(progress = progress, contentDescription = "Build progress")
            }
        }

        mainClock.advanceTimeByFrame()
        waitForIdle()
        val afterTargetChange: Int
        progress = 0.85f
        mainClock.advanceTimeByFrame()
        waitForIdle()
        afterTargetChange = parentCompositions

        repeat(20) {
            mainClock.advanceTimeByFrame()
        }
        waitForIdle()

        assertTrue(afterTargetChange >= 1)
        assertEquals(
            afterTargetChange,
            parentCompositions,
            "Animating GlassProgressBar progress should advance in Draw without recomposing host",
        )
    }

    @Test
    fun glassChipAndSidebarItemDeferAnimatedBackgroundAndBorderToDrawPhase() = runDesktopComposeUiTest {
        mainClock.autoAdvance = false
        var selected by mutableStateOf(false)
        var chipSiblingCompositions = 0
        var sidebarHostCompositions = 0

        setContent {
            LtiTheme(effectsEnabled = false) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    GlassChip(
                        label = "Stable Chip",
                        selected = selected,
                        onClick = { selected = !selected },
                        leadingIcon = {
                            SideEffect { chipSiblingCompositions++ }
                        },
                    )
                    GlassSidebarItem(
                        label = "Sidebar Entry",
                        icon = Icons.Default.Settings,
                        selected = selected,
                        onClick = { selected = !selected },
                    )
                    SideEffect { sidebarHostCompositions++ }
                }
            }
        }

        mainClock.advanceTimeByFrame()
        waitForIdle()
        onNodeWithText("Stable Chip").assertIsDisplayed()
        onNodeWithText("Sidebar Entry").assertIsDisplayed()

        selected = true
        mainClock.advanceTimeByFrame()
        waitForIdle()
        val chipsAfterToggle = chipSiblingCompositions
        val sidebarAfterToggle = sidebarHostCompositions

        repeat(20) {
            mainClock.advanceTimeByFrame()
        }
        waitForIdle()

        assertEquals(
            chipsAfterToggle,
            chipSiblingCompositions,
            "GlassChip leadingIcon must not recompose while background/border animate",
        )
        assertEquals(
            sidebarAfterToggle,
            sidebarHostCompositions,
            "GlassSidebarItem host must not recompose while background/border/icon animate",
        )
    }
}
