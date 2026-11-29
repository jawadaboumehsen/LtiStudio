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

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Desktop actual binding [GlassVerticalScrollbar] to Compose Foundation's native [VerticalScrollbar].
 */
@Composable
actual fun GlassVerticalScrollbar(scrollState: ScrollState, modifier: Modifier, reverseLayout: Boolean) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState),
        modifier = modifier,
        reverseLayout = reverseLayout,
    )
}

/**
 * Desktop actual binding [GlassVerticalScrollbar] to Compose Foundation's native [VerticalScrollbar].
 */
@Composable
actual fun GlassVerticalScrollbar(listState: LazyListState, modifier: Modifier, reverseLayout: Boolean) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(listState),
        modifier = modifier,
        reverseLayout = reverseLayout,
    )
}

/**
 * Desktop actual binding [GlassHorizontalScrollbar] to Compose Foundation's native [HorizontalScrollbar].
 */
@Composable
actual fun GlassHorizontalScrollbar(scrollState: ScrollState, modifier: Modifier, reverseLayout: Boolean) {
    HorizontalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState),
        modifier = modifier,
        reverseLayout = reverseLayout,
    )
}

/**
 * Desktop actual binding [GlassHorizontalScrollbar] to Compose Foundation's native [HorizontalScrollbar].
 */
@Composable
actual fun GlassHorizontalScrollbar(listState: LazyListState, modifier: Modifier, reverseLayout: Boolean) {
    HorizontalScrollbar(
        adapter = rememberScrollbarAdapter(listState),
        modifier = modifier,
        reverseLayout = reverseLayout,
    )
}
