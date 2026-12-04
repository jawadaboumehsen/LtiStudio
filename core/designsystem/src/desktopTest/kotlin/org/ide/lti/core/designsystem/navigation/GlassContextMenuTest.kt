/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuAction
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuArea
import org.ide.lti.core.designsystem.component.navigation.ProvideGlassContextMenuRepresentation
import org.ide.lti.core.designsystem.component.navigation.computeContextMenuPopupPosition
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassContextMenuTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun popupPositionFlipsAndClampsInsideWindowBounds() {
        val normal = computeContextMenuPopupPosition(
            anchorBounds = IntRect(100, 100, 300, 140),
            pointerRect = Rect(20f, 15f, 21f, 16f),
            windowSize = IntSize(1280, 800),
            popupSize = IntSize(180, 120),
        )
        assertEquals(IntOffset(121, 116), normal)

        val flippedNearEdge = computeContextMenuPopupPosition(
            anchorBounds = IntRect(1100, 700, 1270, 790),
            pointerRect = Rect(120f, 50f, 121f, 51f),
            windowSize = IntSize(1280, 800),
            popupSize = IntSize(200, 150),
        )
        assertEquals(IntOffset(1020, 600), flippedNearEdge)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rightClickOpensGlassContextMenuAndInvokesEnabledAction() {
        var copyCalled = false
        var disabledCalled = false

        composeTestRule.setContent {
            LtiTheme {
                ProvideGlassContextMenuRepresentation {
                    Box(modifier = Modifier.fillMaxSize()) {
                        GlassContextMenuArea(
                            items = {
                                listOf(
                                    GlassContextMenuAction(label = "Reveal in Explorer", enabled = false) {
                                        disabledCalled = true
                                    },
                                    GlassContextMenuAction(
                                        label = "Copy Path",
                                        isDividerBefore = true,
                                    ) {
                                        copyCalled = true
                                    },
                                )
                            },
                            modifier = Modifier.testTag("ContextTarget"),
                        ) {
                            Text("Target Row")
                        }
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("ContextTarget").performMouseInput { rightClick() }
        composeTestRule.onNodeWithText("Reveal in Explorer").assertIsDisplayed().assertIsNotEnabled()
        composeTestRule.onNodeWithText("Copy Path").assertIsDisplayed().performClick()

        assertFalse(disabledCalled)
        assertTrue(copyCalled)
    }
}
