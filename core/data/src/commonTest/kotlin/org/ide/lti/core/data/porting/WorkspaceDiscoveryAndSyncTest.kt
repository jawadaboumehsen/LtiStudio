/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.porting

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.data.repository.workspace.WorkDirDiscoveryService
import org.ide.lti.core.data.repository.workspace.WorkspaceRepositoryImpl
import org.ide.lti.core.datastore.WorkspacePreferencesDataSource
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.target.TargetBinding
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.WorkspaceType
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkspaceDiscoveryAndSyncTest {

    @Test
    fun discoveryPreservesPortingWorkflowKindProfileRefAndReadinessSummary() = runTest {
        val fs = okio.FileSystem.SYSTEM
        val tempRoot = okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY /
            "lti_port_discovery_${kotlinx.datetime.Clock.System.now().toEpochMilliseconds()}"
        val wsDir = tempRoot / "workspaces" / "s21u_port"
        fs.createDirectories(wsDir)
        try {
            fs.write(wsDir / "workspace.json") {
                writeUtf8(
                    """
                    {
                      "id": "ws-port-p3s-1",
                      "layoutVersion": 1,
                      "targetBinding": { "profileId": "ws-port-p3s-1", "profileRevision": 2 },
                      "createdAt": "2026-12-05T00:00:00Z",
                      "appVersion": "1.0.0",
                      "workflowKind": "ROM_PORTING",
                      "profileRef": {
                        "profileId": "port-p3s-exynos2100-essi",
                        "profileName": "p3s -> exynos2100 -> essi",
                        "revision": 2,
                        "kind": "PORTING"
                      }
                    }
                    """.trimIndent(),
                )
            }

            val discovery = WorkDirDiscoveryService(fileSystem = fs)
            val dispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            val dataSource = WorkspacePreferencesDataSource(settings = MapSettings(), ioDispatcher = dispatcher)
            val repo = WorkspaceRepositoryImpl(preferencesDataSource = dataSource, discoveryService = discovery)

            val firstPass = repo.discoverWorkspacesInWorkDir(tempRoot.toString())
            assertEquals(1, firstPass.size)
            assertEquals(WorkspaceWorkflowKind.ROM_PORTING, firstPass.first().workflowKind)
            assertEquals("port-p3s-exynos2100-essi", firstPass.first().profileRef?.profileId)

            // Seed updated readinessSummary and re-run refresh; merge retains all porting fields.
            repo.addRecentProject(
                RecentProject(
                    workspaceId = "ws-port-p3s-1",
                    name = "s21u_port",
                    path = wsDir.toString().replace('\\', '/'),
                    lastOpened = kotlinx.datetime.Instant.fromEpochMilliseconds(2000L),
                    type = WorkspaceType.REMOTE_WSL,
                    targetBinding = TargetBinding("ws-port-p3s-1", 2),
                    workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
                    profileRef = ProfileRevisionRef(
                        profileId = "port-p3s-exynos2100-essi",
                        profileName = "p3s -> exynos2100 -> essi",
                        revision = 2,
                        kind = ProfileKind.PORTING,
                    ),
                    readinessSummary = "Package verified · Boot unverified",
                ),
            )

            repo.discoverWorkspacesInWorkDir(tempRoot.toString())
            val recents = repo.getRecentProjects().first()
            assertEquals(1, recents.size)
            val merged = recents.first()
            assertEquals(WorkspaceWorkflowKind.ROM_PORTING, merged.workflowKind)
            assertEquals("port-p3s-exynos2100-essi", merged.profileRef?.profileId)
            assertEquals("Package verified · Boot unverified", merged.readinessSummary)
        } finally {
            runCatching { fs.deleteRecursively(tempRoot) }
        }
    }
}
