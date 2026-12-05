/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.creation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.savedstate.read
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.workspace.Workspace

const val CREATE_WORKSPACE_ROUTE = "workspace/create"
private const val MODE_ARG = "mode"
private const val CREATE_WORKSPACE_ROUTE_PATTERN = "$CREATE_WORKSPACE_ROUTE?$MODE_ARG={$MODE_ARG}"

fun NavController.navigateToCreateWorkspace(
    workflowKind: WorkspaceWorkflowKind = WorkspaceWorkflowKind.ROM_MODDING,
    navOptions: NavOptions? = null,
) {
    navigate("$CREATE_WORKSPACE_ROUTE?$MODE_ARG=${workflowKind.name}", navOptions)
}

fun NavController.navigateToCreateWorkspace(navOptions: NavOptions? = null) {
    navigateToCreateWorkspace(WorkspaceWorkflowKind.ROM_MODDING, navOptions)
}

fun NavGraphBuilder.createWorkspaceScreen(
    onBackClick: () -> Unit,
    onWorkspaceCreated: (Workspace) -> Unit,
    onNavigateToSetup: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {
    composable(
        route = CREATE_WORKSPACE_ROUTE_PATTERN,
        arguments = listOf(
            navArgument(MODE_ARG) {
                type = NavType.StringType
                defaultValue = WorkspaceWorkflowKind.ROM_MODDING.name
            },
        ),
    ) { backStackEntry ->
        val rawMode = backStackEntry.arguments?.read { getStringOrNull(MODE_ARG) }
        val initialMode = runCatching {
            rawMode?.let { WorkspaceWorkflowKind.valueOf(it) }
        }.getOrNull() ?: WorkspaceWorkflowKind.ROM_MODDING
        CreateWorkspaceScreen(
            initialWorkflowKind = initialMode,
            onBackClick = onBackClick,
            onWorkspaceCreated = onWorkspaceCreated,
            onNavigateToSetup = onNavigateToSetup ?: onBackClick,
            onOpenSettings = onOpenSettings,
        )
    }
}
