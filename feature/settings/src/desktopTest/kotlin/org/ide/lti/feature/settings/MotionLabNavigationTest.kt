/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.ide.lti.core.ui.settings.AppSettingsState
import org.ide.lti.feature.settings.model.SettingsCategory
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class MotionLabNavigationTest {
    @Test
    fun galleryIsInsideSettingsAndIsRemovedWhenLeavingIt() = runSettingsUiTest(947, 700) {
        val settings = AppSettingsState(initialTheme = AppSettingsState.THEME_DARK)
        settings.effectsEnabled = false
        settings.reducedMotion = true
        setContent {
            SettingsScreenContent(
                onBackClick = {},
                appSettingsState = settings,
                initialCategory = SettingsCategory.MotionLab,
            )
        }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("UiMomentsGallery").assertIsDisplayed()
        onNodeWithTag("Moment36").assertIsDisplayed()
        onNodeWithTag("NavigatorItem_about").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag("UiMomentsGallery").assertDoesNotExist()
        onNodeWithTag("NavigatorItem_motion-lab").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag("UiMomentsGallery").assertIsDisplayed()
    }
}
