/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.configuration

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfilesLibraryScreenUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun moddingAndPortingInspectorControlsUpdateProfileState() {
        var state by mutableStateOf(ProfilesLibraryUiState())
        var saveRevisionCount = 0

        composeTestRule.setContent {
            LtiTheme(appTheme = AppTheme.Dark) {
                ProfilesLibraryScreenContent(
                    state = state,
                    onBackClick = {},
                    onSelectTab = { state = state.copy(activeTab = it) },
                    onSelectModding = { id ->
                        state = state.copy(
                            selectedModdingId = id,
                            editingModding = state.moddingProfiles.firstOrNull { it.id == id },
                        )
                    },
                    onSelectPorting = { id ->
                        state = state.copy(
                            selectedPortingId = id,
                            editingPorting = state.portingProfiles.firstOrNull { it.id == id },
                        )
                    },
                    onUpdateModding = { updated -> state = state.copy(editingModding = updated) },
                    onUpdatePorting = { updated -> state = state.copy(editingPorting = updated) },
                    onCreateModding = {},
                    onCreateDraftPorting = {},
                    onDuplicate = {},
                    onSaveRevision = { saveRevisionCount++ },
                    onExportJson = {},
                    onImportJson = {},
                    onDismissExport = {},
                )
            }
        }

        // Toggle filesystem on Modding tab
        composeTestRule.onNodeWithText("FS: ext4").performScrollTo().performClick()
        assertEquals("ext4", state.editingModding?.filesystem)

        // Switch to Porting tab and verify editable fields + system_ext layout chip
        composeTestRule.onNodeWithText("ROM Porting").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Target & Donor Pairing").assertIsDisplayed()
        composeTestRule.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag("PortingTargetCodenameField")),
        ).performScrollTo().performTextReplacement("p3s_custom")
        composeTestRule.waitForIdle()
        assertEquals("p3s_custom", state.editingPorting?.targetCodename)

        composeTestRule.onNodeWithText("system_ext: KEEP_SEPARATE").performScrollTo().performClick()
        assertEquals(SystemExtLayoutRule.KEEP_SEPARATE, state.editingPorting?.systemExtLayout)

        composeTestRule.onNodeWithText("Save New Revision").performClick()
        assertEquals(1, saveRevisionCount)
    }
}
