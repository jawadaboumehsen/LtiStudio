/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MatchingDeclarationName")

package org.ide.lti.core.designsystem.component.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier

/** Single action entry shown inside a right-click [GlassContextMenuArea]. */
@Immutable
data class GlassContextMenuAction(
    val label: String,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val isDividerBefore: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Provides LtiRom Studio's Liquid Glass context menu styling via [LocalContextMenuRepresentation]
 * on supported desktop platforms so both [GlassContextMenuArea] and standard text menus match.
 */
@Composable
expect fun ProvideGlassContextMenuRepresentation(content: @Composable () -> Unit)

/**
 * Wraps [content] with a desktop right-click context menu showing [items] using the studio's
 * Liquid Glass menu chrome.
 */
@Composable
expect fun GlassContextMenuArea(
    items: () -> List<GlassContextMenuAction>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
)
