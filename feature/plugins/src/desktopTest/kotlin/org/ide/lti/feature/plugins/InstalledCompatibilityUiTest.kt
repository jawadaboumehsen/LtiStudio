/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.plugins

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.model.plugin.Compatibility
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class InstalledCompatibilityUiTest {
    @Test
    fun showsCompatibilityGroupsAndSearchesTheirLabels() = runDesktopComposeUiTest(
        width = SCREENSHOT_WIDTH,
        height = SCREENSHOT_HEIGHT,
    ) {
        val query = mutableStateOf("")
        val (astra, samsung, global) = createInstalledUiState().installedPackages
        val records = listOf(
            astra.copy(compatibility = listOf(Compatibility("PQ84P01", listOf("REDMAGICOS10.5.15_NP05J_GB")))),
            samsung.copy(
                compatibility = listOf(
                    Compatibility("p3s", listOf("G998BXXSJHZC2")),
                    Compatibility("PQ84P01", listOf("REDMAGICOS10.5.15_NP05J_GB")),
                ),
            ),
            global.copy(compatibility = emptyList()),
        )
        setContent {
            LtiTheme(appTheme = AppTheme.Dark, effectsEnabled = false) {
                PluginInstalledTab(
                    records = records,
                    references = emptyMap(),
                    searchQuery = query.value,
                    onOpenDetails = {},
                    onArchive = {},
                    onUninstall = {},
                )
            }
        }

        onNodeWithText("Global › Any device › Any firmware").assertIsDisplayed()
        onNodeWithText("REDMAGIC › Astra (PQ84P01) › Android 15").assertIsDisplayed()
        onNodeWithText("Samsung › Galaxy S21 Ultra 5G (p3s) › Android 15").assertIsDisplayed()

        runOnIdle { query.value = "Android 15" }
        onNodeWithText("Global › Any device › Any firmware").assertDoesNotExist()
        onNodeWithText("REDMAGIC › Astra (PQ84P01) › Android 15").assertIsDisplayed()
        onNodeWithText("Samsung › Galaxy S21 Ultra 5G (p3s) › Android 15").assertIsDisplayed()

        runOnIdle { query.value = "G998BXXSJHZC2" }
        onNodeWithText("REDMAGIC › Astra (PQ84P01) › Android 15").assertDoesNotExist()
        onNodeWithText("Samsung › Galaxy S21 Ultra 5G (p3s) › Android 15").assertIsDisplayed()
    }
}
