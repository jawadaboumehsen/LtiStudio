/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.domain.workbench.LogLevel
import org.ide.lti.core.domain.workbench.WorkbenchLog
import org.ide.lti.core.model.run.StageId
import org.ide.lti.feature.workspace.studio.components.OutputPanel
import org.junit.Rule
import org.junit.Test

class StudioRecompositionPerformanceTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun outputPanelHandlesParentRecompositionsAndFilterSwitchingCleanly() {
        val log = WorkbenchLog(now = { 0 })
        log.add(LogLevel.INF, (1..40).joinToString("\n") { "Step [$it] ok" })
        log.add(LogLevel.WRN, "Heads up warning")
        var unrelatedTick by mutableIntStateOf(0)

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false) {
                Column {
                    Text("Tick $unrelatedTick", modifier = Modifier.testTag("UnrelatedTick"))
                    OutputPanel(log)
                }
            }
        }

        compose.onNodeWithTag("OutputToggle").performClick()
        compose.waitForIdle()

        compose.runOnIdle { unrelatedTick++ }
        compose.waitForIdle()
        compose.runOnIdle { unrelatedTick++ }
        compose.waitForIdle()

        compose.onNodeWithTag("OutputFilter_WRN").performClick()
        compose.waitForIdle()
        compose.onNode(
            hasAnyAncestor(hasTestTag("WorkbenchOutputLines")) and hasText("Heads up warning", substring = true),
        ).assertIsDisplayed()

        compose.onNodeWithTag("OutputFilter_INF").performClick()
        compose.waitForIdle()
        compose.onNode(
            hasAnyAncestor(hasTestTag("WorkbenchOutputLines")) and hasText("Step [40] ok", substring = true),
        ).assertIsDisplayed()
    }

    @Test
    fun workspaceOverviewResponsiveCustomLayoutSurvivesWidthChanges() {
        val sampleState = sampleOverviewState()
        var isCompact by mutableStateOf(false)

        compose.setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false) {
                val width = if (isCompact) ComponentSize.MinPanelWidth else GlassDimens.ReferenceWindowWidth
                Box(Modifier.size(width, GlassDimens.ReferenceWindowHeight)) {
                    WorkspaceOverview(
                        state = sampleState,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        compose.onNodeWithTag("WorkspaceOverview").assertExists()
        compose.onNodeWithTag("TargetProfileCard").assertExists()
        compose.onNodeWithTag("ReadinessMatrix").assertExists()

        compose.runOnIdle { isCompact = true }
        compose.waitForIdle()

        compose.onNodeWithTag("TargetProfileCard").assertExists()
        compose.onNodeWithTag("ReadinessMatrix").assertExists()
    }

    private fun sampleOverviewState(): WorkspaceOverviewUiState = WorkspaceOverviewUiState(
        workspaceTitle = "Workspace Perf Sample",
        subtitle = "PQ84P01",
        targetSummary = TargetSummaryUi(
            revision = DisplayValue.Available("4"),
            binding = DisplayValue.Available("Bound"),
            deviceId = DisplayValue.Available("PQ84P01"),
            androidTarget = DisplayValue.Available("14"),
            partitionSlot = DisplayValue.Available("A / B"),
            buildFlavor = DisplayValue.Available("userdebug"),
        ),
        readinessItems = listOf(
            ReadinessItemUi(
                id = ReadinessId.SOURCE,
                title = "Source",
                contextLabel = "Step 01",
                severity = ReadinessSeverity.Ready,
                statusLabel = "Configured",
                description = "Source ready.",
                action = WorkspaceActionUi.OpenStage(StageId.FIRMWARE_ACQUISITION),
                reviewRequired = false,
            ),
            ReadinessItemUi(
                id = ReadinessId.DEBLOAT,
                title = "Debloat",
                contextLabel = "Step 04",
                severity = ReadinessSeverity.Neutral,
                statusLabel = "Default rules",
                description = "Using default keep rules.",
                action = WorkspaceActionUi.OpenStage(StageId.DEBLOAT),
                reviewRequired = false,
            ),
            ReadinessItemUi(
                id = ReadinessId.PATCHES,
                title = "Patches",
                contextLabel = "Step 05",
                severity = ReadinessSeverity.Neutral,
                statusLabel = "No modules",
                description = "No patch modules enabled.",
                action = WorkspaceActionUi.OpenStage(StageId.MODULE_APPLICATION),
                reviewRequired = false,
            ),
            ReadinessItemUi(
                id = ReadinessId.SIGNING,
                title = "Signing",
                contextLabel = "Step 06",
                severity = ReadinessSeverity.Warning,
                statusLabel = "Key required",
                description = "Configure signing key.",
                action = WorkspaceActionUi.OpenStage(StageId.BUILD_FLASHABLE_ZIP),
                reviewRequired = true,
            ),
            ReadinessItemUi(
                id = ReadinessId.PUBLICATION,
                title = "Publication",
                contextLabel = "Step 08",
                severity = ReadinessSeverity.Neutral,
                statusLabel = "Optional",
                description = "Release target optional.",
                action = WorkspaceActionUi.OpenStage(StageId.PUBLISH_RELEASE),
                reviewRequired = false,
            ),
        ),
        reviewCount = 1,
        nextAction = WorkspaceActionUi.OpenStage(StageId.FIRMWARE_ACQUISITION),
        buildState = BuildStateUi.NotStarted,
        recentActivity = emptyList(),
    )
}
