/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.scroll

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.height
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.designsystem.theme.MotionDuration
import org.ide.lti.core.designsystem.theme.Spacing
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class GlassScrollbarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun themeProvidesPlatformScrollbarStyleWithDesignTokens() {
        var resolvedStyle: ScrollbarStyle? = null
        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                resolvedStyle = LocalScrollbarStyle.current
            }
        }
        compose.waitForIdle()

        val style = assertNotNull(resolvedStyle)
        assertEquals(Spacing.ExtraLarge, style.minimalHeight)
        assertEquals(Spacing.Small, style.thickness)
        assertEquals(GlassShapes.Capsule, style.shape)
        assertEquals(MotionDuration.Fast, style.hoverDurationMillis)
    }

    @Test
    fun verticalScrollBoxDrawsAndDragsNativeScrollbar() {
        lateinit var scrollState: androidx.compose.foundation.ScrollState

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                scrollState = rememberScrollState()
                GlassVerticalScrollBox(
                    scrollState = scrollState,
                    modifier = Modifier.size(ComponentSize.PluginPipelineBoxWidth, ComponentSize.ActionCardHeight),
                    scrollbarModifier = Modifier.testTag("VerticalBar"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState),
                    ) {
                        repeat(30) { index ->
                            Text(
                                text = "Line $index",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Spacing.ExtraLarge),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        assertTrue(scrollState.maxValue > 0, "Expected overflowing column to be scrollable")
        assertEquals(0, scrollState.value)
        compose.onNodeWithTag("VerticalBar").assertIsDisplayed()

        compose.onNodeWithTag("VerticalBar").performMouseInput {
            val start = Offset(center.x, height * 0.1f)
            moveTo(start)
            press()
            moveBy(Offset(0f, height * 0.6f))
            release()
        }
        compose.waitForIdle()

        assertTrue(scrollState.value > 0, "Expected dragging native vertical scrollbar thumb to scroll content")
    }

    @Test
    fun horizontalScrollBoxDrawsAndDragsNativeScrollbar() {
        lateinit var scrollState: androidx.compose.foundation.ScrollState

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                scrollState = rememberScrollState()
                GlassHorizontalScrollBox(
                    scrollState = scrollState,
                    modifier = Modifier.width(ComponentSize.PluginPipelineBoxWidth),
                    scrollbarModifier = Modifier.testTag("HorizontalBar"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState),
                    ) {
                        repeat(20) { index ->
                            Text(
                                text = "Col $index",
                                modifier = Modifier
                                    .width(Spacing.ExtraExtraLarge)
                                    .height(Spacing.ExtraLarge),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        assertTrue(scrollState.maxValue > 0, "Expected overflowing row to be horizontally scrollable")
        assertEquals(0, scrollState.value)
        compose.onNodeWithTag("HorizontalBar").assertIsDisplayed()

        compose.onNodeWithTag("HorizontalBar").performMouseInput {
            val start = Offset(width * 0.1f, center.y)
            moveTo(start)
            press()
            moveBy(Offset(width * 0.6f, 0f))
            release()
        }
        compose.waitForIdle()

        assertTrue(scrollState.value > 0, "Expected dragging native horizontal scrollbar thumb to scroll row")
    }

    @Test
    fun wrappedVerticalScrollBoxDoesNotStretchShortContent() {
        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                val listState = rememberLazyListState()
                Box(modifier = Modifier.size(ComponentSize.PluginPipelineBoxWidth, ComponentSize.DialogDefaultHeight)) {
                    GlassVerticalScrollBox(
                        listState = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ComponentSize.DialogDefaultHeight)
                            .testTag("WrappedBox"),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(2) { index ->
                                Text(
                                    text = "Short $index",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(Spacing.ExtraLarge),
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val bounds = compose.onNodeWithTag("WrappedBox").getUnclippedBoundsInRoot()
        assertTrue(
            bounds.height < ComponentSize.DialogDefaultHeight,
            "Expected wrapped GlassVerticalScrollBox to shrink to short content instead of stretching " +
                "(was ${bounds.height})",
        )
    }

    @Test
    fun dualScrollBoxRendersAndScrollsBothAxes() {
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState
        lateinit var horizontalState: androidx.compose.foundation.ScrollState

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                listState = rememberLazyListState()
                horizontalState = rememberScrollState()
                GlassDualScrollBox(
                    verticalListState = listState,
                    horizontalScrollState = horizontalState,
                    modifier = Modifier.size(ComponentSize.PluginPipelineBoxWidth, ComponentSize.ActionCardHeight),
                    verticalScrollbarModifier = Modifier.testTag("DualV"),
                    horizontalScrollbarModifier = Modifier.testTag("DualH"),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(horizontalState),
                    ) {
                        items(30) { index ->
                            Text(
                                text = "Wide log line $index " + "x".repeat(80),
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.height(Spacing.ExtraLarge),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("DualV").assertIsDisplayed()
        compose.onNodeWithTag("DualH").assertIsDisplayed()

        compose.onNodeWithTag("DualV").performMouseInput {
            moveTo(Offset(center.x, height * 0.1f))
            press()
            moveBy(Offset(0f, height * 0.5f))
            release()
        }
        compose.onNodeWithTag("DualH").performMouseInput {
            moveTo(Offset(width * 0.1f, center.y))
            press()
            moveBy(Offset(width * 0.5f, 0f))
            release()
        }
        compose.waitForIdle()

        assertTrue(listState.firstVisibleItemIndex > 0, "Expected vertical drag on DualV to scroll LazyColumn")
        assertTrue(horizontalState.value > 0, "Expected horizontal drag on DualH to scroll content")
    }

    @Test
    fun lazyColumnVerticalScrollBoxPreservesInnerTestTagAndDragScrolls() {
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false, reducedMotion = false) {
                listState = rememberLazyListState()
                GlassVerticalScrollBox(
                    listState = listState,
                    modifier = Modifier.size(ComponentSize.PluginPipelineBoxWidth, ComponentSize.ActionCardHeight),
                    scrollbarModifier = Modifier.testTag("LazyVBar"),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("InnerLazyList"),
                    ) {
                        items(40) { index ->
                            Text(
                                text = "Item $index",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Spacing.ExtraLarge),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("LazyVBar").assertIsDisplayed()
        compose.onNodeWithTag("InnerLazyList").performScrollToIndex(39)
        compose.waitForIdle()
        val bottomIndex = listState.firstVisibleItemIndex
        assertTrue(bottomIndex > 20, "Expected inner testTag performScrollToIndex to reach bottom (was $bottomIndex)")

        compose.onNodeWithTag("LazyVBar").performMouseInput {
            moveTo(Offset(center.x, height * 0.85f))
            press()
            moveBy(Offset(0f, -height * 0.7f))
            release()
        }
        compose.waitForIdle()

        assertTrue(
            listState.firstVisibleItemIndex < bottomIndex,
            "Expected dragging native scrollbar up from $bottomIndex to scroll back " +
                "(was ${listState.firstVisibleItemIndex})",
        )
    }
}
