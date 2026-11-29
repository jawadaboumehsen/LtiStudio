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

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.LtiTheme
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class UiMomentsGalleryTest {
    @Test
    fun everyComponentRendersAndOpensAtTheSmallWindowSize() = runDesktopComposeUiTest(
        width = 900,
        height = 600,
        testTimeout = 60.seconds,
    ) {
        mainClock.autoAdvance = false
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = true) { UiMomentsGallery() }
        }
        mainClock.advanceTimeByFrame()
        UiMoment.entries.forEach { moment ->
            onNodeWithTag("Moment${moment.number}").assertIsDisplayed().performClick()
            mainClock.advanceTimeByFrame()
            onNodeWithContentDescription("Close ${moment.title}").assertIsDisplayed()
            assertTrue(onNodeWithTag("UiMomentsGallery").captureToImage().width > 0)
            onNodeWithTag("MomentClose").performClick()
            mainClock.advanceTimeByFrame()
        }
    }

    @Test
    fun navigationWrapsAndTheGalleryCanPauseResumeAndRestart() = runDesktopComposeUiTest(width = 900, height = 600) {
        mainClock.autoAdvance = false
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = true) { UiMomentsGallery() }
        }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("Moment01").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag("MomentPrevious").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithContentDescription("Close Dot Revolve").assertIsDisplayed()
        onNodeWithTag("MomentNext").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithContentDescription("Close Bars Fade").assertIsDisplayed()
        onNodeWithTag("UiMomentsGallery").performTouchInput { swipeLeft() }
        mainClock.advanceTimeByFrame()
        onNodeWithContentDescription("Close Bloom Toggle").assertIsDisplayed()
        onNodeWithTag("UiMomentsGallery").performTouchInput { swipeRight() }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("MomentClose").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithContentDescription("Pause animations").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithContentDescription("Resume animations").performClick()
        onNodeWithTag("MomentReset").performClick()
    }

    @Test
    fun allPhasesRenderDuringOneSharedLoop() = runDesktopComposeUiTest(
        width = 720,
        height = 560,
        testTimeout = 60.seconds,
    ) {
        mainClock.autoAdvance = false
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) { UiMomentsGallery() }
        }
        repeat(24) {
            mainClock.advanceTimeBy(500)
            assertTrue(onNodeWithTag("UiMomentsGallery").captureToImage().width > 0)
        }
    }

    @Test
    fun controlledSwitchChangesOnlyWhenActivatedAndLoadingHasProgressSemantics() = runDesktopComposeUiTest {
        mainClock.autoAdvance = false
        val checked = mutableStateOf(false)
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = true) {
                Column {
                    MomentSwitch(checked.value, { checked.value = it }, Modifier.testTag("switch"))
                    MomentActivityIndicator(Modifier.testTag("loading"))
                }
            }
        }
        onNodeWithTag("switch").assertIsOff().performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag("switch").assertIsOn()
        mainClock.advanceTimeBy(12_000)
        onNodeWithTag("switch").assertIsOn()
        onNodeWithTag("loading").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo.Indeterminate,
            ),
        )
    }

    @Test
    fun progressKeepsUnknownValuesIndeterminateAndReportsRealPercentages() = runDesktopComposeUiTest {
        mainClock.autoAdvance = false
        val progress = mutableStateOf<Float?>(null)
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = true) {
                MomentProgressIndicator(progress.value, Modifier.testTag("progress"))
            }
        }
        onNodeWithTag("progress").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo.Indeterminate,
            ),
        )
        runOnUiThread { progress.value = Float.NaN }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("progress").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo.Indeterminate,
            ),
        )
        runOnUiThread { progress.value = .5f }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("progress").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(.5f, 0f..1f),
            ),
        )
    }

    @Test
    fun eachControlledSwitchStyleAndLoadingStyleRenders() = runDesktopComposeUiTest {
        mainClock.autoAdvance = false
        val switchStyle = mutableIntStateOf(0)
        val activityStyle = mutableIntStateOf(0)
        val checked = mutableStateOf(false)
        setContent {
            LtiTheme(appTheme = AppTheme.Light, effectsEnabled = false, reducedMotion = true) {
                Column {
                    MomentSwitch(
                        checked.value,
                        { checked.value = it },
                        Modifier.testTag("styledSwitch"),
                        style = MomentSwitchStyle.entries[switchStyle.intValue],
                    )
                    MomentActivityIndicator(
                        Modifier.testTag("styledLoading"),
                        style = MomentActivityStyle.entries[activityStyle.intValue],
                    )
                }
            }
        }
        MomentSwitchStyle.entries.forEachIndexed { index, _ ->
            runOnUiThread {
                switchStyle.intValue = index
                checked.value = false
                activityStyle.intValue = index
            }
            mainClock.advanceTimeByFrame()
            onNodeWithTag("styledSwitch").assertIsOff().performClick()
            mainClock.advanceTimeByFrame()
            onNodeWithTag("styledSwitch").assertIsOn()
            assertTrue(onNodeWithTag("styledSwitch").captureToImage().width > 0)
            assertTrue(onNodeWithTag("styledLoading").captureToImage().width > 0)
        }
    }
}
