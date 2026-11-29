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

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Native vertical scrollbar bound to a Compose [ScrollState].
 */
@Composable
expect fun GlassVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
)

/**
 * Native vertical scrollbar bound to a Compose [LazyListState].
 */
@Composable
expect fun GlassVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
)

/**
 * Native horizontal scrollbar bound to a Compose [ScrollState].
 */
@Composable
expect fun GlassHorizontalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
)

/**
 * Native horizontal scrollbar bound to a Compose [LazyListState].
 */
@Composable
expect fun GlassHorizontalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
)
