/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.porting

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.ide.lti.core.domain.pipeline.configuration.DeviceConfigReadiness
import org.ide.lti.core.domain.pipeline.configuration.Severity
import org.ide.lti.core.domain.pipeline.configuration.ValidationError
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.domain.usecase.profile.toTargetDevice
import org.ide.lti.core.domain.workspace.WorkspaceManager
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.setup.WorkspaceReadiness
import org.ide.lti.core.model.target.TargetBinding
import org.ide.lti.core.model.target.TargetFirmware
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.workspace.AcquisitionMode
import org.ide.lti.core.model.workspace.AcquisitionSettings
import org.ide.lti.core.model.workspace.AssemblySettings
import org.ide.lti.core.model.workspace.BuildSettings
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.CustomizationSettings
import org.ide.lti.core.model.workspace.DebloatSettings
import org.ide.lti.core.model.workspace.ExtractionSettings
import org.ide.lti.core.model.workspace.PublishSettings
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.ReleaseSettings
import org.ide.lti.core.model.workspace.SigningPolicy
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PortingReadinessAndSyncRegressionTest {

    private class FakeWsRepo : WorkspaceRepository {
        private val map = linkedMapOf<String, Workspace>()
        private val flow = MutableStateFlow<List<Workspace>>(emptyList())

        override fun getWorkspaces(): Flow<List<Workspace>> = flow.asStateFlow()
        override suspend fun getWorkspace(id: String): Workspace? = map[id]
        override suspend fun saveWorkspace(workspace: Workspace) {
            map[workspace.id] = workspace
            flow.value = map.values.toList()
        }

        override suspend fun deleteWorkspace(id: String) {
            map.remove(id)
            flow.value = map.values.toList()
        }

        override suspend fun getWorkspaceSession(workspaceId: String): WorkspaceSession? = null
        override suspend fun saveWorkspaceSession(session: WorkspaceSession) = Unit
        override fun getRecentProjects(): Flow<List<RecentProject>> = MutableStateFlow(emptyList())
        override suspend fun addRecentProject(project: RecentProject) = Unit
        override suspend fun removeRecentProject(workspaceId: String) = Unit
        override suspend fun clearRecentProjects() = Unit
        override suspend fun discoverWorkspacesInWorkDir(basePath: String?): List<RecentProject> = emptyList()
        override fun readinessOf(workspace: Workspace) = WorkspaceReadiness.READY
        override fun observeDecodeWarnings() =
            kotlinx.coroutines.flow.emptyFlow<org.ide.lti.core.model.workspace.DecodeWarning>()
    }

    @Test
    fun portingDeviceReadinessSkipsModdingAcquireAndOrdersByWorkflowSequence() {
        val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        val target = profile.toTargetDevice()
        // A fresh porting workspace often has blank firmware URL until Compare inspects local trees.
        val snap = ConfigurationSnapshot(
            id = "snap-port-1",
            workspaceId = "ws-port-1",
            profileRevision = 1,
            acquisition = AcquisitionSettings(
                mode = AcquisitionMode.DOWNLOAD,
                region = TargetRegion.GLOBAL,
                firmware = TargetFirmware(version = "", buildId = "", androidVersion = ""),
            ),
            extraction = ExtractionSettings(),
            assembly = AssemblySettings(),
            debloat = DebloatSettings(),
            customization = CustomizationSettings(),
            build = BuildSettings(signing = SigningPolicy(signPackage = false)),
            release = ReleaseSettings(),
            publish = PublishSettings(),
            createdAt = Instant.fromEpochMilliseconds(1000L),
            digest = "d1",
        )

        val moddingIssues = DeviceConfigReadiness.check(target, snap, WorkspaceWorkflowKind.ROM_MODDING)
        assertTrue(moddingIssues.any { it.stageId == StageId.FIRMWARE_ACQUISITION })

        val portingIssues = DeviceConfigReadiness.check(target, snap, WorkspaceWorkflowKind.ROM_PORTING)
        assertTrue(
            portingIssues.none { it.stageId == StageId.FIRMWARE_ACQUISITION },
            "Porting readiness must not block on FIRMWARE_ACQUISITION: $portingIssues",
        )

        val sampleIssues = listOf(
            ValidationError(StageId.PORT_COMPARE_COMPATIBILITY, null, "compare", "C", Severity.ERROR, "compare"),
            ValidationError(StageId.PORT_ADAPT, null, "adapt", "A", Severity.ERROR, "adapt"),
            ValidationError(
                StageId.BUILD_FLASHABLE_ZIP,
                DeviceConfigReadiness.DEVICE_OBJECT,
                "superPartitionBytes",
                "S",
                Severity.ERROR,
                "super",
            ),
        )
        val upToCompare = DeviceConfigReadiness.upTo(
            sampleIssues,
            throughStage = StageId.PORT_COMPARE_COMPATIBILITY,
            workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
        )
        // Includes PORT_COMPARE_COMPATIBILITY and DEVICE_OBJECT issue, excludes PORT_ADAPT.
        assertEquals(2, upToCompare.size)
        assertFalse(upToCompare.any { it.stageId == StageId.PORT_ADAPT })
    }

    @Test
    fun coordinatorAndWorkspaceManagerKeepCurrentWorkspaceSynchronized() = runTest {
        val repo = FakeWsRepo()
        val manager = WorkspaceManager(repo, CoroutineScope(Dispatchers.Unconfined))
        val ws = Workspace(
            id = "ws-sync-1",
            name = "Port Sync",
            path = "/tmp/ws-sync-1",
            targetBinding = TargetBinding("ws-sync-1", 1),
            workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
            profileRef = DefaultProfileCatalog.P3S_TO_ESSI_PORTING.toRevisionRef(),
            portingState = PortingWorkspaceState(selectedVendorSku = "p3s", selectedOdmSku = "AUT"),
        )
        repo.saveWorkspace(ws)
        manager.openWorkspace(ws.id)
        assertEquals("p3s", manager.currentWorkspace.value?.portingState?.selectedVendorSku)

        val coordinator = PortingWorkspaceCoordinator(workspaceRepository = repo, workspaceManager = manager)
        coordinator.updateInputsAndInvalidate(
            workspaceId = ws.id,
            selectedVendorSku = "g998b",
            selectedOdmSku = "EUX",
        )

        val live = manager.currentWorkspace.value
        assertEquals("g998b", live?.portingState?.selectedVendorSku)
        assertEquals("EUX", live?.portingState?.selectedOdmSku)
    }
}
