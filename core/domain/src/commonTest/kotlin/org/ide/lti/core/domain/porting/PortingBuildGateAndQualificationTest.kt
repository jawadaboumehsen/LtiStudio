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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Clock
import org.ide.lti.core.domain.pipeline.DefaultPipelineStages
import org.ide.lti.core.domain.pipeline.PipelineDefinitionRegistry
import org.ide.lti.core.domain.pipeline.PipelineOrchestrator
import org.ide.lti.core.domain.pipeline.ToolResult
import org.ide.lti.core.domain.ports.EnvironmentReadinessPort
import org.ide.lti.core.domain.ports.FileStat
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.RunHandle
import org.ide.lti.core.domain.ports.StepEvent
import org.ide.lti.core.domain.ports.StepStatus
import org.ide.lti.core.domain.ports.VendoredFilePort
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.run.RunRepository
import org.ide.lti.core.domain.repository.snapshot.SnapshotRepository
import org.ide.lti.core.domain.repository.target.WorkspaceDeviceRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.usecase.build.StartPipelineRunUseCase
import org.ide.lti.core.domain.usecase.profile.AdoptProfileRevisionUseCase
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.domain.usecase.profile.toTargetDevice
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.DeviceCheckResult
import org.ide.lti.core.model.profile.FirmwarePartitionInventory
import org.ide.lti.core.model.profile.FirmwareTreeMetadata
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.run.StepCommand
import org.ide.lti.core.model.setup.EnvironmentReadiness
import org.ide.lti.core.model.setup.EnvironmentReadinessState
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.workspace.AcquisitionMode
import org.ide.lti.core.model.workspace.AcquisitionSettings
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PortingBuildGateAndQualificationTest {

    private fun sampleReport(profile: RomPortingProfile, vendorSku: String = "p3s", odmSku: String = "AUT") =
        PortAnalyzer().analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = FirmwareTreeMetadata(
                    role = PortInputRole.TARGET,
                    archivePresent = true,
                    extractedPresent = true,
                    model = "SM-G998B",
                    codename = "p3s",
                    regionOrCsc = "AUT",
                    buildId = "AP3A.240905.015.A2",
                    buildDisplay = "G998BXXSJHZC2",
                    androidVersion = 15,
                    apiLevel = 35,
                    primaryAbi = "arm64-v8a",
                    supportedAbis = listOf("arm64-v8a"),
                    superPartitionBytes = 11_744_051_200L,
                    superGroupName = "group_basic",
                    superGroupSizeBytes = 11_739_856_896L,
                    detectedVendorSkus = listOf("p3s"),
                    detectedOdmSkus = listOf("AUT"),
                    vendorVintfManifestFiles = listOf("manifest.xml"),
                    kernelImages = mapOf("boot" to 67_108_864L),
                    partitions = listOf(
                        FirmwarePartitionInventory(
                            partition = "vendor",
                            present = true,
                            sizeBytes = 1_200_000_000L,
                            hasFileContexts = true,
                            hasFsConfig = true,
                        ),
                        FirmwarePartitionInventory(
                            partition = "odm",
                            present = true,
                            sizeBytes = 120_000_000L,
                            hasFileContexts = true,
                            hasFsConfig = true,
                        ),
                    ),
                ),
                donor = FirmwareTreeMetadata(
                    role = PortInputRole.DONOR,
                    archivePath = "/donor/SM-S901B_EUX.zip",
                    extractedPath = "/work/ws-1/donor/extracted",
                    archivePresent = true,
                    extractedPresent = true,
                    model = "SM-S901B",
                    codename = "r0s",
                    regionOrCsc = "EUX",
                    buildId = "ESSI_API36",
                    buildDisplay = "S901BXXU1API36",
                    androidVersion = 16,
                    apiLevel = 36,
                    primaryAbi = "arm64-v8a",
                    supportedAbis = listOf("arm64-v8a"),
                    hasSeparateSystemExt = true,
                    partitions = listOf(
                        FirmwarePartitionInventory(
                            partition = "system",
                            present = true,
                            sizeBytes = 4_000_000_000L,
                            hasFileContexts = true,
                            hasFsConfig = true,
                        ),
                        FirmwarePartitionInventory(
                            partition = "system_ext",
                            present = true,
                            sizeBytes = 800_000_000L,
                            hasFileContexts = true,
                            hasFsConfig = true,
                        ),
                        FirmwarePartitionInventory(
                            partition = "product",
                            present = true,
                            sizeBytes = 1_300_000_000L,
                            hasFileContexts = true,
                            hasFsConfig = true,
                        ),
                    ),
                ),
                selectedVendorSku = vendorSku,
                selectedOdmSku = odmSku,
            ),
        )

    @Test
    fun staleValidationIsRefusedAfterSkuChangeAndProfileRevisionBumpAndVerifiedPackageStaysBootUnverified() = runTest {
        val profileRepo = FakeProfileRepo()
        val wsRepo = FakeWsRepo()
        val snapRepo = FakeSnapRepo()
        val devRepo = FakeDeviceRepo()
        val runRepo = FakeRunRepo()
        val execPort = FakeExecPort()

        val profileV1 = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        profileRepo.savePortingProfile(profileV1, bumpRevision = false)
        val report = sampleReport(profileV1)
        assertTrue(report.packagingAllowed)

        val wsId = "ws-port-1"
        val device = profileV1.toTargetDevice()
        devRepo.save(wsId, device)

        val snap = ConfigurationSnapshot.create(
            id = "snap-1",
            workspaceId = wsId,
            profileRevision = 1,
            acquisition = AcquisitionSettings(
                mode = AcquisitionMode.IMPORT_ARCHIVE,
                region = TargetRegion.GLOBAL,
                archiveRef = "/stock/AP_G998BXXSJHZC2.tar.md5",
                firmware = device.availableFirmwares.values.first().first(),
            ),
            createdAt = Clock.System.now(),
        )
        snapRepo.saveSnapshot(snap)

        val workspace = Workspace(
            id = wsId,
            name = "p3s-essi-port",
            path = "C:\\work\\ws-port-1",
            linuxPath = "/work/ws-port-1",
            workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
            profileRef = profileV1.toRevisionRef(),
            effectiveSnapshotId = snap.id,
            portingState = PortingWorkspaceState(
                donorArchivePath = "/donor/SM-S901B_EUX.zip",
                donorExtractedPath = "/work/ws-1/donor/extracted",
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
                approvedPartitionPlan = report.partitionPlan,
                latestReport = report,
                assembledTreeDigest = "deadbeef12345678",
            ),
        )
        wsRepo.saveWorkspace(workspace)

        val buildGate = PortingBuildGateUseCase(profileRepo)
        val orchestrator = PipelineOrchestrator(
            executionPort = execPort,
            runRepository = runRepo,
            vendoredFiles = object : VendoredFilePort {
                override fun load(resourceId: String) = null
            },
            registry = PipelineDefinitionRegistry(
                DefaultPipelineStages.with(org.ide.lti.core.domain.plugin.EmptyPluginCatalog).associateBy { it.id },
            ),
        )
        val startRun = StartPipelineRunUseCase(
            workspaceRepository = wsRepo,
            snapshotRepository = snapRepo,
            workspaceDeviceRepository = devRepo,
            readinessPort = FakeReadinessPort,
            executionPort = execPort,
            runRepository = runRepo,
            orchestrator = orchestrator,
            portingBuildGate = buildGate,
        )

        // 1. Analysis passes but the stock-ROM queue must not package an assembled port.
        val allowedDecision = buildGate.evaluate(workspace, profileV1, throughStage = StageId.BUILD_FLASHABLE_ZIP)
        assertTrue(allowedDecision.allowed, "Expected clean porting gate pass: ${allowedDecision.blockingReasons}")
        val unapproved = workspace.copy(
            portingState = workspace.portingState!!.copy(approvedPartitionPlan = emptyList()),
        )
        assertFalse(buildGate.evaluate(unapproved, profileV1, throughStage = StageId.WORK_TREE_ASSEMBLY).allowed)

        val queuedResult = startRun(wsId, throughStage = StageId.BUILD_FLASHABLE_ZIP)
        assertTrue(queuedResult.isFailure)
        assertTrue(queuedResult.exceptionOrNull()?.message?.contains("does not yet validate or package") == true)

        // 2. Verify target-files & flashable ZIP produces "Package verified · Boot unverified"
        val verifyPackage = VerifyPortPackageUseCase(wsRepo, profileRepo, buildGate)
        val verified = verifyPackage(
            PortPackageVerificationInput(
                workspaceId = wsId,
                targetFilesPath = "/work/ws-port-1/out/target_files.zip",
                packagePath = "/work/ws-port-1/out/Lti_p3s-essi-port.zip",
                partitionBytes = mapOf(
                    "system" to 4_800_000_000L,
                    "product" to 1_300_000_000L,
                    "vendor" to 1_200_000_000L,
                    "odm" to 120_000_000L,
                ),
                presentPartitionsInPackage = setOf("system", "product", "vendor", "odm"),
                packageTargetModel = "SM-G998B",
                hasTargetAssertions = true,
                hasSigningMetadata = true,
            ),
        ).getOrThrow()
        assertEquals("Package verified · Boot unverified", verified.badge)
        assertEquals(BootQualificationStatus.BOOT_UNVERIFIED, verified.workspace.portingState?.bootQualification)
        assertTrue(verified.workspace.portingState?.packageVerified == true)

        // 3. Stale SKU mismatch (mutated SKU without re-running analyzer) is refused BEFORE build starts
        wsRepo.saveWorkspace(
            verified.workspace.copy(
                portingState = verified.workspace.portingState!!.copy(selectedOdmSku = "EUX"),
            ),
        )
        val staleSkuRun = startRun(wsId, throughStage = StageId.BUILD_FLASHABLE_ZIP)
        assertTrue(staleSkuRun.isFailure)
        assertTrue(staleSkuRun.exceptionOrNull()?.message?.contains("SKU changed", ignoreCase = true) == true)

        // 4. Coordinator invalidation resets downstream report, digest, and packageVerified
        val coordinator = PortingWorkspaceCoordinator(wsRepo)
        val invalidated = coordinator.updateInputsAndInvalidate(
            workspaceId = wsId,
            donorArchivePath = "/donor/SM-S901B_EUX_v2.zip",
        ).getOrThrow()
        assertNull(invalidated.portingState?.latestReport)
        assertTrue(invalidated.portingState?.approvedPartitionPlan.orEmpty().isEmpty())
        assertNull(invalidated.portingState?.assembledTreeDigest)
        assertFalse(invalidated.portingState?.packageVerified == true)

        // 5. Re-seed clean analysis & bump library profile revision -> AdoptProfileRevisionUseCase forces re-analysis
        wsRepo.saveWorkspace(workspace)
        profileRepo.savePortingProfile(profileV1.copy(description = "rev 2 update"), bumpRevision = true)
        val adoptUseCase = AdoptProfileRevisionUseCase(profileRepo, wsRepo, snapRepo, devRepo)
        adoptUseCase.adoptLatestRevision(wsId).getOrThrow()
        val staleRevRun = startRun(wsId, throughStage = null)
        assertTrue(staleRevRun.isFailure)
        val msg = staleRevRun.exceptionOrNull()?.message.orEmpty()
        assertTrue(
            msg.contains("invalidated", ignoreCase = true) ||
                msg.contains("not run", ignoreCase = true),
            "Unexpected staleRevRun failure message: $msg",
        )
    }

    @Test
    fun deviceQualificationKeepsPackageVerificationSeparateAndExpandsCombinationsByBuildAndSku() = runTest {
        val profileRepo = FakeProfileRepo()
        val wsRepo = FakeWsRepo()
        val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        profileRepo.savePortingProfile(profile, bumpRevision = false)

        val ws = Workspace(
            id = "ws-qual-1",
            name = "p3s-qual",
            path = "C:\\work\\ws-qual-1",
            linuxPath = "/work/ws-qual-1",
            workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
            profileRef = profile.toRevisionRef(),
            portingState = PortingWorkspaceState(
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
                packageVerified = true,
                bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
            ),
        )
        wsRepo.saveWorkspace(ws)

        val recordQualification = RecordDeviceQualificationUseCase(wsRepo, profileRepo)

        // 1. Failing a single check (e.g. CAMERA) marks DEVICE_FAILED while packageVerified stays true!
        val failedEvidence = recordQualification(
            RecordDeviceQualificationRequest(
                workspaceId = ws.id,
                targetBuildId = "AP3A.240905.015.A2",
                targetBuildDisplay = "G998BXXSJHZC2 (AUT)",
                donorBuildId = "ESSI_API36",
                vendorSku = "p3s",
                odmSku = "AUT",
                checks = DeviceCheckCategory.entries.map { cat ->
                    DeviceCheckResult(category = cat, passed = cat != DeviceCheckCategory.CAMERA)
                },
            ),
        ).getOrThrow()
        assertTrue(failedEvidence.packageVerified)
        assertEquals(BootQualificationStatus.DEVICE_FAILED, failedEvidence.bootQualification)
        assertEquals("Package verified · Device check failed", wsRepo.getWorkspace(ws.id)?.readinessSummary)

        // 2. Passing all 6 categories updates that exact combination cleanly to DEVICE_QUALIFIED
        val passedAut = recordQualification(
            RecordDeviceQualificationRequest(
                workspaceId = ws.id,
                targetBuildId = "AP3A.240905.015.A2",
                targetBuildDisplay = "G998BXXSJHZC2 (AUT)",
                donorBuildId = "ESSI_API36",
                vendorSku = "p3s",
                odmSku = "AUT",
                checks = DeviceCheckCategory.entries.map { DeviceCheckResult(it, passed = true) },
            ),
        ).getOrThrow()
        assertEquals(BootQualificationStatus.DEVICE_QUALIFIED, passedAut.bootQualification)
        assertEquals("Package verified · Device qualified", passedAut.formattedBadge())

        // 3. Expanding to a second (build, vendorSku, odmSku) tuple preserves AUT and adds EUX separately
        val passedEux = recordQualification(
            RecordDeviceQualificationRequest(
                workspaceId = ws.id,
                targetBuildId = "AP3A.241005.001",
                targetBuildDisplay = "G998BXXU1EUX (EUX)",
                donorBuildId = "ESSI_API36",
                vendorSku = "p3s",
                odmSku = "EUX",
                checks = DeviceCheckCategory.entries.map { DeviceCheckResult(it, passed = true) },
            ),
        ).getOrThrow()

        val savedProfile = profileRepo.getPortingProfile(profile.id)!!
        assertEquals(2, savedProfile.verifiedCombinations.size)
        assertTrue(
            savedProfile.verifiedCombinations.any {
                it.odmSku == "AUT" && it.bootQualification == BootQualificationStatus.DEVICE_QUALIFIED
            },
        )
        assertTrue(
            savedProfile.verifiedCombinations.any {
                it.odmSku == "EUX" &&
                    it.id == passedEux.id &&
                    it.bootQualification == BootQualificationStatus.DEVICE_QUALIFIED
            },
        )
    }

    private object FakeReadinessPort : EnvironmentReadinessPort {
        private val ready = EnvironmentReadiness(EnvironmentReadinessState.READY, workDirLinuxPath = "/work")
        override fun observe() = flowOf(ready)
        override suspend fun refresh() = ready
        override suspend fun forWorkspace(workspace: Workspace) = ready
    }

    private class FakeExecPort : PipelineExecutionPort {
        override suspend fun startStep(ws: Workspace, step: StepCommand, idempotencyKey: String) =
            RunHandle("run-step", "COMPLETED", 0L)
        override fun observe(serverRunId: String, fromSeq: Long): Flow<StepEvent> = flow { emit(StepEvent.Finished(0)) }
        override suspend fun status(serverRunId: String) = StepStatus(serverRunId, "COMPLETED", 0)
        override suspend fun cancel(serverRunId: String) = true
        override suspend fun uploadFile(ws: Workspace, relPath: String, bytes: ByteArray) = true
        override suspend fun readFile(ws: Workspace, relPath: String): String? = null
        override suspend fun stat(ws: Workspace, relPath: String) =
            FileStat(relPath, exists = true, sizeBytes = 4_000_000_000L)
        override suspend fun execute(ws: Workspace, command: StepCommand) = ToolResult(0, "")
        override suspend fun checkAvailableDiskSpace(ws: Workspace): Long = 200_000_000_000L
    }

    private class FakeWsRepo : WorkspaceRepository {
        private val map = linkedMapOf<String, Workspace>()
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

    private class FakeSnapRepo : SnapshotRepository {
        private val map = linkedMapOf<String, ConfigurationSnapshot>()
        override val snapshots = flowOf(emptyList<ConfigurationSnapshot>())
        override fun snapshotsForWorkspace(workspaceId: String) = flowOf(emptyList<ConfigurationSnapshot>())
        override suspend fun getSnapshot(id: String) = map[id]
        override suspend fun saveSnapshot(snapshot: ConfigurationSnapshot) {
            map[snapshot.id] = snapshot
        }
    }

    private class FakeDeviceRepo : WorkspaceDeviceRepository {
        private val map = linkedMapOf<String, TargetDevice>()
        override fun observe(workspaceId: String) = flowOf(map[workspaceId])
        override suspend fun get(workspaceId: String) = map[workspaceId]
        override suspend fun save(workspaceId: String, device: TargetDevice): TargetDevice {
            map[workspaceId] = device
            return device
        }
    }

    private class FakeRunRepo : RunRepository {
        private val runs = MutableStateFlow<List<BuildRun>>(emptyList())
        override fun observeRuns(workspaceId: String) = runs
        override suspend fun upsert(run: BuildRun) {
            runs.value = runs.value.filterNot { it.id == run.id } + run
        }
        override suspend fun appendEvents(runId: String, events: List<String>) {}
        override suspend fun cachedEvents(runId: String, fromSeq: Long) = emptyList<String>()
        override suspend fun latestActive(workspaceId: String) =
            runs.value.lastOrNull { it.workspaceId == workspaceId && it.state.isActive }
        override suspend fun deleteRun(runId: String) {
            runs.value = runs.value.filterNot { it.id == runId }
        }
        override suspend fun claimDriver(runId: String, instanceId: String, now: Long) = true
        override suspend fun heartbeatDriver(runId: String, instanceId: String, now: Long) {}
    }

    private class FakeProfileRepo : RomProfileRepository {
        private val mods = linkedMapOf<String, RomModdingProfile>()
        private val ports = linkedMapOf<String, RomPortingProfile>()
        override val moddingProfiles: Flow<List<RomModdingProfile>> = emptyFlow()
        override val portingProfiles: Flow<List<RomPortingProfile>> = emptyFlow()
        override suspend fun getModdingProfile(id: String) = mods[id]
        override suspend fun getPortingProfile(id: String) = ports[id]
        override suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean): RomModdingProfile {
            val existing = mods[profile.id]
            val rev = if (bumpRevision && existing != null) existing.revision + 1 else profile.revision
            return profile.copy(revision = rev).also { mods[profile.id] = it }
        }
        override suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean): RomPortingProfile {
            val existing = ports[profile.id]
            val rev = if (bumpRevision && existing != null) existing.revision + 1 else profile.revision
            return profile.copy(revision = rev).also { ports[profile.id] = it }
        }
        override suspend fun duplicateModdingProfile(id: String, newName: String?) = null
        override suspend fun duplicatePortingProfile(id: String, newName: String?) = null
        override suspend fun deleteProfile(id: String, kind: ProfileKind) {}
        override suspend fun exportProfileJson(id: String, kind: ProfileKind) = ""
        override suspend fun importProfileJson(jsonText: String) = error("unused")
        override suspend fun recordVerifiedCombination(
            profileId: String,
            kind: ProfileKind,
            evidence: VerifiedCombinationEvidence,
        ) {
            val p = ports[profileId] ?: return
            val updated = p.verifiedCombinations.filterNot {
                it.id == evidence.id || RecordDeviceQualificationUseCase.sameCombination(it, evidence)
            } + evidence
            ports[profileId] = p.copy(verifiedCombinations = updated)
        }
    }
}
