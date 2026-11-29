/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.setup

import org.ide.lti.core.domain.setup.ToolchainSetupState
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class SetupUiStateCachingTest {

    @Test
    fun derivedPresentationsAreCachedPerImmutableStateSnapshot() {
        val state = SetupUiState(
            toolchainSetupState = ToolchainSetupState(),
            isToolchainBound = true,
        )

        val envFirst = state.environmentPresentation
        val envSecond = state.environmentPresentation
        assertSame(envFirst, envSecond)

        val summaryFirst = state.environmentSummary
        val summarySecond = state.environmentSummary
        assertSame(summaryFirst, summarySecond)

        val statusFirst = state.statusBarPresentation
        val statusSecond = state.statusBarPresentation
        assertSame(statusFirst, statusSecond)

        val recoveryFirst = state.recoveryPresentation
        val recoverySecond = state.recoveryPresentation
        assertSame(recoveryFirst, recoverySecond)

        val updated = state.copy(
            toolchainSetupState = state.toolchainSetupState.copy(isChecking = true),
        )
        assertNotSame(envFirst, updated.environmentPresentation)
        assertNotSame(statusFirst, updated.statusBarPresentation)
    }
}
