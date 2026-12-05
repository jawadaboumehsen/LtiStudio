/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workspace

import kotlinx.coroutines.flow.first
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.Workspace

/**
 * A phone's setup carried to its next firmware: the other workspaces of the same phone (device codename), and their
 * assembly, debloat, mods and build settings copied into this one. What belongs to the old firmware stays behind:
 * kernel overrides (hashes of its boot images), image-browser edits (its paths) and partitions kept as shipped (its
 * stock trees).
 */
class SamePhoneSettings(private val workspaces: WorkspaceRepository, private val settings: WorkspaceSettingsStore) {
    /** Other workspaces with the same workflow and device codename. */
    suspend fun others(workspaceId: String): List<Workspace> {
        val current = workspaces.getWorkspace(workspaceId)
        val codename = if (current != null) deviceCodename(workspaceId) else null
        return if (current == null || codename == null) {
            emptyList()
        } else {
            workspaces.getWorkspaces().first().filter { ws ->
                ws.id != workspaceId && ws.workflowKind == current.workflowKind && deviceCodename(ws.id) == codename
            }
        }
    }

    /** Copies settings only between distinct workspaces for the same device and workflow. */
    suspend fun carry(from: String, to: String): Result<ConfigurationSnapshot> = runCatchingCancellable {
        val sourceWorkspace = checkNotNull(workspaces.getWorkspace(from)) { "Source workspace no longer exists." }
        val destinationWorkspace =
            checkNotNull(workspaces.getWorkspace(to)) {
                "Destination workspace no longer exists."
            }
        require(from != to) { "Choose a different source workspace." }
        require(sourceWorkspace.workflowKind == destinationWorkspace.workflowKind) {
            "Settings can only be copied between workspaces of the same workflow."
        }
        val codename = deviceCodename(from)
        require(codename != null && codename == deviceCodename(to)) {
            "Settings can only be copied between workspaces for the same device."
        }
        val source = checkNotNull(settings.current(from)) { "$from has no settings" }
        settings.update(to) { mine -> carried(source, mine) }.getOrThrow()
    }

    private suspend fun deviceCodename(workspaceId: String): String? =
        runCatchingCancellable { settings.device(workspaceId)?.codename }.getOrNull()?.takeIf { it.isNotBlank() }

    companion object {
        /** [mine] with [source]'s phone settings, without what belongs to [source]'s firmware. */
        fun carried(source: ConfigurationSnapshot, mine: ConfigurationSnapshot): ConfigurationSnapshot = mine.copy(
            assembly = source.assembly.copy(kernelOverrides = emptyMap(), treeEdits = emptyList()),
            debloat = source.debloat,
            customization = source.customization,
            build = source.build.copy(keepStock = emptySet()),
        )
    }
}
