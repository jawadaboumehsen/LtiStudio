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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.ports.EnvironmentReadinessPort
import org.ide.lti.core.domain.ports.ProvisioningEvent
import org.ide.lti.core.domain.ports.ProvisioningSpec
import org.ide.lti.core.domain.ports.WorkspaceProvisioningPort
import org.ide.lti.core.domain.repository.snapshot.SnapshotRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.domain.usecase.profile.toTargetDevice
import org.ide.lti.core.domain.usecase.workspace.CreateWorkspaceParams
import org.ide.lti.core.domain.usecase.workspace.CreateWorkspaceUseCase
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.setup.EnvironmentReadiness
import org.ide.lti.core.model.setup.EnvironmentReadinessState
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceKeys
import org.ide.lti.core.model.workspace.WorkspaceSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModdingProfileIsolationAndReuseTest {

    @Test
    fun settingsReuseRejectsPortingAndOtherDevicesEvenThroughDirectCalls() = runTest {
        val repository = InMemoryWsRepo()
        val modding = Workspace("mod", "Modding", "/mod")
        val sibling = modding.copy(id = "sibling", path = "/sibling")
        val different = modding.copy(id = "other", path = "/other")
        val porting = modding.copy(id = "port", path = "/port", workflowKind = WorkspaceWorkflowKind.ROM_PORTING)
        listOf(modding, sibling, different, porting).forEach { repository.saveWorkspace(it) }
        val astra = org.ide.lti.core.model.target.DefaultTargetCatalog.PQ84P01_DEFAULT
        val settings = object : WorkspaceSettingsStore {
            override suspend fun current(workspaceId: String): ConfigurationSnapshot? =
                error("An ineligible copy must be rejected before loading settings")

            override suspend fun update(
                workspaceId: String,
                change: (ConfigurationSnapshot) -> ConfigurationSnapshot,
            ): Result<ConfigurationSnapshot> = error("An ineligible copy must never write settings")

            override suspend fun device(workspaceId: String) =
                if (workspaceId == different.id) astra.copy(codename = "different") else astra
        }
        val reuse = SamePhoneSettings(repository, settings)
        assertEquals(listOf(sibling), reuse.others(modding.id))
        assertTrue(reuse.carry(porting.id, modding.id).exceptionOrNull() is IllegalArgumentException)
        assertTrue(reuse.carry(different.id, modding.id).exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun twoProfilesOnSameStockArchiveKeepIsolatedSelectionsAndReuseMatchingExtraction() = runTest {
        val wsRepo = InMemoryWsRepo()
        val snapRepo = InMemorySnapRepo()
        val useCase = CreateWorkspaceUseCase(
            readinessPort = ReadyEnvPort,
            provisioningPort = NoOpProvisioningPort,
            workspaceRepository = wsRepo,
            snapshotRepository = snapRepo,
        )

        val baseProfile = DefaultProfileCatalog.P3S_MODDING
        val minimalProfile = baseProfile.copy(
            id = "mod-p3s-minimal",
            name = "p3s Minimal Debloat",
            debloatPresetName = "Aggressive",
            debloatRemoveSelectors = listOf("system:system/app/BloatA"),
            enabledModuleIds = listOf("mod-alpha"),
        )
        val gamerProfile = baseProfile.copy(
            id = "mod-p3s-gaming",
            name = "p3s Gaming Tweaks",
            debloatPresetName = "Minimal",
            debloatRemoveSelectors = emptyList(),
            enabledModuleIds = listOf("mod-beta", "mod-gamma"),
            partitionLimitsBytes = mapOf("system" to 5_000_000_000L),
        )

        val sharedArchive = "/stock/AP_G998BXXSJHZC2.tar.md5"
        useCase(
            CreateWorkspaceParams(
                name = "p3s-minimal-ws",
                target = minimalProfile.toTargetDevice(),
                workflowKind = WorkspaceWorkflowKind.ROM_MODDING,
                profileRef = minimalProfile.toRevisionRef(),
                moddingProfile = minimalProfile,
                initialArchivePath = sharedArchive,
            ),
        ).collect {}
        useCase(
            CreateWorkspaceParams(
                name = "p3s-gaming-ws",
                target = gamerProfile.toTargetDevice(),
                workflowKind = WorkspaceWorkflowKind.ROM_MODDING,
                profileRef = gamerProfile.toRevisionRef(),
                moddingProfile = gamerProfile,
                initialArchivePath = sharedArchive,
            ),
        ).collect {}

        val wsA = wsRepo.byName("p3s-minimal-ws")
        val wsB = wsRepo.byName("p3s-gaming-ws")
        assertNotEquals(wsA.id, wsB.id)
        assertNotEquals(wsA.path, wsB.path)
        assertEquals("mod-p3s-minimal", wsA.profileRef?.profileId)
        assertEquals("mod-p3s-gaming", wsB.profileRef?.profileId)

        val snapA = assertNotNull(snapRepo.getSnapshot(wsA.effectiveSnapshotId!!))
        val snapB = assertNotNull(snapRepo.getSnapshot(wsB.effectiveSnapshotId!!))
        assertEquals(listOf("system:system/app/BloatA"), snapA.debloat.removeSelectors)
        assertTrue(snapB.debloat.removeSelectors.isEmpty())
        assertEquals(listOf("mod-alpha"), snapA.customization.enabledPackages)
        assertEquals(listOf("mod-beta", "mod-gamma"), snapB.customization.enabledPackages)

        // Both share identical archive SHA-256 and matching extraction settings -> reuse succeeds!
        val index = SharedExtractionIndex()
        val archiveSha = DefaultProfileCatalog.G998B_AUT_SHAS.values.first()
        val targetDevice = baseProfile.toTargetDevice()
        index.record(archiveSha, wsA, targetDevice, snapA.extraction)

        val hit = index.findReusable(
            archiveSha256 = archiveSha,
            target = targetDevice,
            extraction = snapB.extraction,
            excludeWorkspaceId = wsB.id,
        )
        assertNotNull(hit)
        assertEquals(wsA.id, hit.sourceWorkspaceId)

        // Changing extraction settings or archive hash causes a clean cache miss!
        val missSettings = index.findReusable(
            archiveSha256 = archiveSha,
            target = targetDevice,
            extraction = snapB.extraction.copy(adapter = "lpunpack"),
            excludeWorkspaceId = wsB.id,
        )
        assertNull(missSettings)
        val missHash = index.findReusable(
            archiveSha256 = "different-sha256",
            target = targetDevice,
            extraction = snapB.extraction,
            excludeWorkspaceId = wsB.id,
        )
        assertNull(missHash)

        // Profile partition limit check
        val budgetIssues = SharedExtractionIndex.validateAgainstProfile(
            profile = gamerProfile,
            snapshot = snapB,
            partitionSizes = mapOf("system" to 5_500_000_000L),
        )
        assertEquals(1, budgetIssues.size)
        assertFalse(budgetIssues.single().isBlank())
    }

    private object ReadyEnvPort : EnvironmentReadinessPort {
        private val ready = EnvironmentReadiness(EnvironmentReadinessState.READY, workDirLinuxPath = "/work")
        override fun observe() = flowOf(ready)
        override suspend fun refresh() = ready
        override suspend fun forWorkspace(workspace: Workspace) = ready
    }

    private object NoOpProvisioningPort : WorkspaceProvisioningPort {
        override fun provision(spec: ProvisioningSpec): Flow<ProvisioningEvent> = flow {
            emit(ProvisioningEvent.Completed(WorkspaceKeys()))
        }
        override suspend fun cancel(id: String) {}
        override suspend fun writeConfig(workspace: Workspace, snapshot: ConfigurationSnapshot) {}
    }

    private class InMemoryWsRepo : WorkspaceRepository {
        private val map = linkedMapOf<String, Workspace>()
        fun byName(name: String) = map.values.first { it.name == name }
        override fun getWorkspaces() = flowOf(map.values.toList())
        override suspend fun getWorkspace(id: String) = map[id]
        override suspend fun saveWorkspace(workspace: Workspace) {
            map[workspace.id] = workspace
        }
        override suspend fun deleteWorkspace(id: String) {
            map.remove(id)
        }
        override suspend fun getWorkspaceSession(workspaceId: String): WorkspaceSession? = null
        override suspend fun saveWorkspaceSession(session: WorkspaceSession) {}
        override fun getRecentProjects() = flowOf(emptyList<RecentProject>())
        override suspend fun addRecentProject(project: RecentProject) {}
        override suspend fun removeRecentProject(workspaceId: String) {}
        override suspend fun clearRecentProjects() {}
        override suspend fun discoverWorkspacesInWorkDir(basePath: String?) = emptyList<RecentProject>()
    }

    private class InMemorySnapRepo : SnapshotRepository {
        private val map = linkedMapOf<String, ConfigurationSnapshot>()
        override val snapshots = flowOf(emptyList<ConfigurationSnapshot>())
        override fun snapshotsForWorkspace(workspaceId: String) = flowOf(emptyList<ConfigurationSnapshot>())
        override suspend fun getSnapshot(id: String) = map[id]
        override suspend fun saveSnapshot(snapshot: ConfigurationSnapshot) {
            map[snapshot.id] = snapshot
        }
    }
}
