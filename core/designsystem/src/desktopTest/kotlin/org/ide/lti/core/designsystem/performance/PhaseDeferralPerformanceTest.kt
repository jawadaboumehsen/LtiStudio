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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.ide.lti.core.designsystem.component.display.LtiRomStudioMark
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerAction
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.layout.GlassBackdrop
import org.ide.lti.core.designsystem.component.layout.GlassGlintState
import org.ide.lti.core.designsystem.component.layout.GlassLayout
import org.ide.lti.core.designsystem.component.layout.glassAmbientGlint
import org.ide.lti.core.designsystem.component.layout.rememberLtiLayoutState
import org.ide.lti.core.designsystem.component.progress.GlassSkeletonCard
import org.ide.lti.core.designsystem.component.progress.GlassSkeletonRow
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PhaseDeferralPerformanceTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun glassLayoutPanelDragAndSpringDoNotRecomposePanelContent() {
        compose.mainClock.autoAdvance = false
        var leftCompositions = 0
        var centerCompositions = 0
        var bottomCompositions = 0
        var rightCompositions = 0
        lateinit var layoutState: org.ide.lti.core.designsystem.component.layout.LtiLayoutState

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                layoutState = rememberLtiLayoutState()
                GlassLayout(
                    state = layoutState,
                    modifier = Modifier.size(GlassDimens.ReferenceWindowWidth, GlassDimens.ReferenceWindowHeight),
                    leftPanel = {
                        SideEffect { leftCompositions++ }
                        Text("LeftPanel")
                    },
                    mainContent = {
                        SideEffect { centerCompositions++ }
                        Text("MainContent")
                    },
                    bottomPanel = {
                        SideEffect { bottomCompositions++ }
                        Text("BottomPanel")
                    },
                    rightPanel = {
                        SideEffect { rightCompositions++ }
                        Text("RightPanel")
                    },
                )
            }
        }

        repeat(3) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }
        val baseLeft = leftCompositions
        val baseCenter = centerCompositions
        val baseBottom = bottomCompositions
        val baseRight = rightCompositions

        compose.runOnUiThread {
            layoutState.onLeftDragStart()
            layoutState.onLeftDrag(DRAG_STEP_WEIGHT)
            layoutState.onLeftDrag(DRAG_STEP_WEIGHT)
            layoutState.onLeftDragEnd()
            layoutState.onBottomDragStart()
            layoutState.onBottomDrag(-DRAG_STEP_WEIGHT)
            layoutState.onBottomDragEnd()
        }

        repeat(ANIMATION_FRAMES) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }

        assertEquals(baseLeft, leftCompositions)
        assertEquals(baseCenter, centerCompositions)
        assertEquals(baseBottom, bottomCompositions)
        assertEquals(baseRight, rightCompositions)
        compose.onNodeWithText("MainContent").assertIsDisplayed()
    }

    @Test
    fun glassAmbientGlintPulseRunsInDrawPhaseWithZeroRecompositions() {
        compose.mainClock.autoAdvance = false
        var siblingCompositions = 0

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = true, reducedMotion = false) {
                Column {
                    Box(
                        modifier = Modifier
                            .testTag("ActiveGlint")
                            .size(ComponentSize.ButtonMinWidth, ComponentSize.ButtonMinHeight)
                            .glassAmbientGlint(GlassGlintState.ActiveBuild(GLINT_PROGRESS), GlassShapes.HazeMedium),
                    )
                    SideEffect { siblingCompositions++ }
                    Text("Sibling", modifier = Modifier.testTag("GlintSibling"))
                }
            }
        }

        repeat(3) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }
        val settledCount = siblingCompositions

        repeat(ANIMATION_FRAMES) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }

        assertEquals(settledCount, siblingCompositions)
        compose.onNodeWithTag("ActiveGlint").assertIsDisplayed()
        compose.onNodeWithTag("GlintSibling").assertIsDisplayed()
    }

    @Test
    fun glassSkeletonShimmerRunsInDrawPhaseWithZeroRecompositions() {
        compose.mainClock.autoAdvance = false
        var hostCompositions = 0

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = true, reducedMotion = false) {
                Column {
                    SideEffect { hostCompositions++ }
                    GlassSkeletonCard(modifier = Modifier.testTag("SkeletonCard"))
                    GlassSkeletonRow(modifier = Modifier.testTag("SkeletonRow"))
                }
            }
        }

        repeat(3) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }
        val settledCount = hostCompositions

        repeat(ANIMATION_FRAMES) { compose.mainClock.advanceTimeBy(FRAME_STEP_MS) }

        assertEquals(settledCount, hostCompositions)
        compose.onNodeWithTag("SkeletonCard").assertExists()
        compose.onNodeWithTag("SkeletonRow").assertExists()
    }

    @Test
    fun glassBannerSinglePassLayoutAdaptsToNarrowAndWideWidths() {
        var narrow by mutableStateOf(false)

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false) {
                val width = if (narrow) ComponentSize.MinPanelWidth else GlassDimens.ReferenceWindowWidth
                Box(modifier = Modifier.size(width, ComponentSize.ActionCardHeight * 2)) {
                    GlassBanner(
                        severity = GlassBannerSeverity.INFO,
                        title = "Responsive Banner Title",
                        description = "Banner adapts in a single Layout pass.",
                        primaryAction = GlassBannerAction("Inspect") {},
                    )
                }
            }
        }

        compose.onNodeWithText("Responsive Banner Title").assertIsDisplayed()
        compose.onNodeWithText("Inspect").assertIsDisplayed()

        compose.runOnIdle { narrow = true }
        compose.waitForIdle()

        compose.onNodeWithText("Responsive Banner Title").assertIsDisplayed()
        compose.onNodeWithText("Inspect").assertIsDisplayed()
    }

    @Test
    fun glassBackdropAndBrandMarkRenderAcrossThemeChanges() {
        var theme by mutableStateOf(AppTheme.Dark)

        compose.setContent {
            LtiTheme(appTheme = theme, effectsEnabled = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    GlassBackdrop()
                    LtiRomStudioMark(modifier = Modifier.testTag("StudioBrandMark"))
                }
            }
        }

        compose.onNodeWithTag("StudioBrandMark").assertIsDisplayed()
        compose.runOnIdle { theme = AppTheme.Blue }
        compose.waitForIdle()
        compose.onNodeWithTag("StudioBrandMark").assertIsDisplayed()
    }

    private companion object {
        const val FRAME_STEP_MS = 16L
        const val ANIMATION_FRAMES = 30
        const val DRAG_STEP_WEIGHT = 0.04f
        const val GLINT_PROGRESS = 0.45f
    }
}
