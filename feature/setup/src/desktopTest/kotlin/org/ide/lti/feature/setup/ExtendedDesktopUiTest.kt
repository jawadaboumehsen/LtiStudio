/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)

package org.ide.lti.feature.setup

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Runs a Compose UI test with matching outer and inner timeouts because
 * `v2.runDesktopComposeUiTest` hardcodes a 1-minute outer `runTest` timeout.
 */
internal fun runExtendedDesktopComposeUiTest(
    width: Int,
    height: Int,
    timeout: Duration = 5.minutes,
    block: suspend DesktopComposeUiTest.() -> Unit,
) = runTest(timeout = timeout) {
    with(
        DesktopComposeUiTest(
            width = width,
            height = height,
            testTimeout = timeout,
            useStandardTestDispatcherForComposition = true,
        ),
    ) {
        runTest { block() }
    }
}
