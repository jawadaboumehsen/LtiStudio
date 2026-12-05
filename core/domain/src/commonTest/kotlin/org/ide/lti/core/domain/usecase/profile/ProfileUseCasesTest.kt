/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.usecase.profile

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.Clock
import org.ide.lti.core.domain.pipeline.PipelineDefinitionRegistry
import org.ide.lti.core.domain.pipeline.PipelineStageSequence
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.snapshot.SnapshotRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.workspace.AcquisitionSettings
import org.ide.lti.core.model.workspace.AssemblySettings
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileUseCasesTest {

    @Test
    fun stageSequenceAndRegistrySelectByWorkflowKind() {
        val moddingOrder = PipelineStageSequence.stagesFor(WorkspaceWorkflowKind.ROM_MODDING)
        val portingOrder = PipelineStageSequence.stagesFor(WorkspaceWorkflowKind.ROM_PORTING)

        assertEquals(8, moddingOrder.size)
        assertEquals(StageId.DEBLOAT, moddingOrder[3])
        assertEquals(9, portingOrder.size)
        assertEquals(StageId.PORT_COMPARE_COMPATIBILITY, portingOrder[2])
        assertEquals(StageId.PORT_REVIEW_PARTITION_PLAN, portingOrder[3])
        assertEquals(StageId.PORT_ADAPT, portingOrder[5])
        assertEquals(StageId.PORT_VALIDATE, portingOrder[6])

        val registry = PipelineDefinitionRegistry()
        assertEquals(7, registry.executableStages(WorkspaceWorkflowKind.ROM_MODDING).size)
        assertEquals(8, registry.executableStages(WorkspaceWorkflowKind.ROM_PORTING).size)
    }

    @Test
    fun adoptLatestRevisionUpdatesPinnedRefAndInvalidatesPortVerification() {
        kotlinx.coroutines.test.runTest {
            val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
            val profileRepo = FakeRomProfileRepository(porting = listOf(profile.copy(revision = 2)))
            val target = profile.toTargetDevice()
            val snapshot = ConfigurationSnapshot.create(
                id = "snap-1",
                workspaceId = "ws-port",
                profileRevision = 1,
                acquisition = AcquisitionSettings(
                    region = TargetRegion.GLOBAL,
                    firmware = target.availableFirmwares.values.first().first(),
                ),
                assembly = AssemblySettings(),
                createdAt = Clock.System.now(),
            )
            val workspace = Workspace(
                id = "ws-port",
                name = "p3s Port",
                path = "/ws/p3s",
                linuxPath = "/ws/p3s",
                workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
                profileRef = profile.toRevisionRef(),
                effectiveSnapshotId = snapshot.id,
                portingState = PortingWorkspaceState(
                    packageVerified = true,
                    bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
                ),
            )
            val wsRepo = FakeWorkspaceRepo(workspace)
            val snapRepo = FakeSnapshotRepo(snapshot)

            val useCase = AdoptProfileRevisionUseCase(profileRepo, wsRepo, snapRepo)
            val diff = assertNotNull(useCase.checkForUpdates("ws-port"))
            assertTrue(diff.hasUpdate)
            assertEquals(1, diff.pinnedRevision)
            assertEquals(2, diff.availableRevision)

            val adopted = useCase.adoptLatestRevision("ws-port").getOrThrow()
            assertEquals(2, adopted.revision)

            val updatedWs = assertNotNull(wsRepo.getWorkspace("ws-port"))
            assertEquals(2, updatedWs.profileRef?.revision)
            assertFalse(updatedWs.portingState?.packageVerified ?: true)
            assertNull(updatedWs.portingState?.latestReport)
        }
    }

    @Test
    fun portingProfileConvertsSystemExtRuleAndTargetDeviceCorrectly() {
        val port = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        assertEquals("fold", port.systemExtLayout.toSystemExtMode())
        assertEquals("standalone", SystemExtLayoutRule.KEEP_SEPARATE.toSystemExtMode())
        val device = port.toTargetDevice()
        assertFalse(device.hasStandaloneSystemExt)
        assertTrue(device.dynamicPartitions.containsAll(listOf("system", "product", "vendor", "odm")))
    }

    private class FakeRomProfileRepository(
        modding: List<RomModdingProfile> = emptyList(),
        porting: List<RomPortingProfile> = emptyList(),
    ) : RomProfileRepository {
        private val modState = MutableStateFlow(modding)
        private val portState = MutableStateFlow(porting)
        override val moddingProfiles: Flow<List<RomModdingProfile>> = modState.asStateFlow()
        override val portingProfiles: Flow<List<RomPortingProfile>> = portState.asStateFlow()
        override suspend fun getModdingProfile(id: String) = modState.value.firstOrNull { it.id == id }
        override suspend fun getPortingProfile(id: String) = portState.value.firstOrNull { it.id == id }
        override suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean) = profile
        override suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean) = profile
        override suspend fun duplicateModdingProfile(id: String, newName: String?) = null
        override suspend fun duplicatePortingProfile(id: String, newName: String?) = null
        override suspend fun deleteProfile(id: String, kind: ProfileKind) {}
        override suspend fun exportProfileJson(id: String, kind: ProfileKind) = ""
        override suspend fun importProfileJson(jsonText: String) = ProfileRevisionRef("x", ProfileKind.PORTING, 1)
        override suspend fun recordVerifiedCombination(
            profileId: String,
            kind: ProfileKind,
            evidence: VerifiedCombinationEvidence,
        ) {}
    }

    private class FakeWorkspaceRepo(initial: Workspace) : WorkspaceRepository {
        private val items = mutableMapOf(initial.id to initial)
        override fun getWorkspaces() = flowOf(items.values.toList())
        override suspend fun getWorkspace(id: String) = items[id]
        override suspend fun saveWorkspace(workspace: Workspace) {
            items[workspace.id] = workspace
        }
        override suspend fun deleteWorkspace(id: String) {
            items.remove(id)
        }
        override suspend fun getWorkspaceSession(workspaceId: String): WorkspaceSession? = null
        override suspend fun saveWorkspaceSession(session: WorkspaceSession) {}
        override fun getRecentProjects() = flowOf(emptyList<RecentProject>())
        override suspend fun addRecentProject(project: RecentProject) {}
        override suspend fun removeRecentProject(workspaceId: String) {}
        override suspend fun clearRecentProjects() {}
        override suspend fun discoverWorkspacesInWorkDir(basePath: String?) = emptyList<RecentProject>()
    }

    private class FakeSnapshotRepo(initial: ConfigurationSnapshot) : SnapshotRepository {
        private val items = mutableMapOf(initial.id to initial)
        override val snapshots: Flow<List<ConfigurationSnapshot>> = flowOf(items.values.toList())
        override fun snapshotsForWorkspace(workspaceId: String): Flow<List<ConfigurationSnapshot>> =
            flowOf(items.values.filter { it.workspaceId == workspaceId })
        override suspend fun getSnapshot(id: String) = items[id]
        override suspend fun saveSnapshot(snapshot: ConfigurationSnapshot) {
            items[snapshot.id] = snapshot
        }
    }
}
