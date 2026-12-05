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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import org.ide.lti.core.data.repository.workspace.WorkDirDiscoveryService
import org.ide.lti.core.data.repository.workspace.WorkspaceRepositoryImpl
import org.ide.lti.core.datastore.WorkspacePreferencesDataSource
import org.ide.lti.core.domain.porting.PortAnalyzeRequest
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.domain.porting.PortAssemblyRequest
import org.ide.lti.core.domain.porting.PortPackageVerificationInput
import org.ide.lti.core.domain.porting.PortingBuildGateUseCase
import org.ide.lti.core.domain.porting.RecordDeviceQualificationRequest
import org.ide.lti.core.domain.porting.RecordDeviceQualificationUseCase
import org.ide.lti.core.domain.porting.VerifyPortPackageUseCase
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.DeviceCheckResult
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import org.ide.lti.core.model.profile.VintfVerdict
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.target.TargetBinding
import org.ide.lti.core.model.workspace.Workspace
import org.junit.Assume
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalG998bEndToEndPortingTest {

    private class InMemoryProfileRepo : RomProfileRepository {
        private val mod = MutableStateFlow(DefaultProfileCatalog.DEFAULT_MODDING_PROFILES)
        private val port = MutableStateFlow(DefaultProfileCatalog.DEFAULT_PORTING_PROFILES)

        override val moddingProfiles: Flow<List<RomModdingProfile>> = mod.asStateFlow()
        override val portingProfiles: Flow<List<RomPortingProfile>> = port.asStateFlow()

        override suspend fun getModdingProfile(id: String) = mod.value.firstOrNull { it.id == id }
        override suspend fun getPortingProfile(id: String) = port.value.firstOrNull { it.id == id }
        override suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean) = profile
        override suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean) = profile
        override suspend fun duplicateModdingProfile(id: String, newName: String?) = null
        override suspend fun duplicatePortingProfile(id: String, newName: String?) = null
        override suspend fun deleteProfile(id: String, kind: ProfileKind) = Unit
        override suspend fun exportProfileJson(id: String, kind: ProfileKind) = ""
        override suspend fun importProfileJson(jsonText: String): ProfileRevisionRef =
            port.value.first().toRevisionRef()

        override suspend fun recordVerifiedCombination(
            profileId: String,
            kind: ProfileKind,
            evidence: VerifiedCombinationEvidence,
        ) {
            port.value = port.value.map {
                if (it.id == profileId) it.copy(verifiedCombinations = it.verifiedCombinations + evidence) else it
            }
        }
    }

    @Test
    fun realG998bAutTargetPairsWithSyntheticEssiDonorAndVerifiesIntoTempWorkDir() = runTest {
        val realG998b = File("""\\wsl.localhost\Ubuntu\home\lti\p3s-sources\rom\out\fw\SM-G998B_AUT""")
        Assume.assumeTrue("Local SM-G998B_AUT tree not present", realG998b.isDirectory)

        val inspector = LocalFirmwareTreeInspector()
        val realTarget = inspector.inspect(
            role = PortInputRole.TARGET,
            archivePath = null,
            extractedPath = realG998b.absolutePath,
        )
        assertEquals("SM-G998B", realTarget.model)
        assertEquals("p3s", realTarget.codename)
        assertEquals("exynos2100", realTarget.socPlatform)
        assertEquals(35, realTarget.apiLevel)
        assertEquals("group_basic", realTarget.superGroupName)
        assertEquals(11_739_856_896L, realTarget.superGroupSizeBytes)
        assertTrue("p3s" in realTarget.detectedVendorSkus)
        assertTrue("p3s" in realTarget.detectedOdmSkus)
        assertTrue("boot" in realTarget.kernelImages)
        assertEquals(false, realTarget.hasSeparateSystemExt)

        // Stage compact temp target/donor trees seeded directly with real G998B metadata (no 9GB copy in test).
        val tempRoot = Files.createTempDirectory("lti_g998b_e2e_").toFile()
        try {
            val targetDir = File(tempRoot, "target_fw")
            val donorDir = File(tempRoot, "donor_fw")
            val workDir = File(tempRoot, "work")
            copyG998bMetadataIntoTemp(realG998b, targetDir)
            populateSyntheticEssiDonor(donorDir)

            val stagedTarget = inspector.inspect(
                role = PortInputRole.TARGET,
                archivePath = null,
                extractedPath = targetDir.absolutePath,
            )
            val stagedDonor = inspector.inspect(
                role = PortInputRole.DONOR,
                archivePath = null,
                extractedPath = donorDir.absolutePath,
            )
            val analyzer = PortAnalyzer()
            val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
            val report = analyzer.analyze(
                PortAnalyzeRequest(
                    profile = profile,
                    target = stagedTarget,
                    donor = stagedDonor,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            )
            val blocking = report.findings.filter { it.severity == PortFindingSeverity.BLOCKING }
            assertTrue(report.packagingAllowed, "Blockers: ${blocking.map { it.title }}")
            assertEquals(VintfVerdict.COMPATIBLE, report.vintfVerdict)

            val assembly = LocalPortAssemblyExecutor().assembleAndAdapt(
                PortAssemblyRequest(
                    profile = profile,
                    partitionPlan = report.partitionPlan,
                    targetExtractedDir = targetDir.absolutePath,
                    donorExtractedDir = donorDir.absolutePath,
                    workDir = workDir.absolutePath,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            ).getOrThrow()

            assertTrue(File(workDir, "configs/fs_config-system").isFile)
            assertTrue(File(workDir, "configs/file_context-system").isFile)
            assertTrue(File(workDir, "configs/fs_config-vendor").isFile)
            assertTrue(File(workDir, "system/system/system_ext/etc/build.prop").isFile)
            assertTrue(File(workDir, "kernel/boot.img").isFile)
            assertTrue(assembly.foldedSystemExt)
            assertTrue(assembly.appliedAdaptations.isNotEmpty())

            verifyGateAndQualification(workDir.absolutePath, profile, report, assembly.assembledTreeDigest)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private suspend fun verifyGateAndQualification(
        workDirPath: String,
        profile: RomPortingProfile,
        report: org.ide.lti.core.model.profile.PortAnalysisReport,
        treeDigest: String,
    ) {
        val dataSource = WorkspacePreferencesDataSource(
            settings = MapSettings(),
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
        )
        val wsRepo = WorkspaceRepositoryImpl(dataSource, WorkDirDiscoveryService(FileSystem.SYSTEM))
        val profRepo = InMemoryProfileRepo()
        val wsId = "ws-real-p3s-e2e"
        wsRepo.saveWorkspace(
            Workspace(
                id = wsId,
                name = "G998B Port E2E",
                path = File(workDirPath).parentFile.absolutePath,
                linuxPath = "/tmp/ws-real-p3s-e2e",
                targetBinding = TargetBinding(profile.id, profile.revision),
                workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
                profileRef = profile.toRevisionRef(),
                portingState = PortingWorkspaceState(
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                    latestReport = report,
                    approvedPartitionPlan = report.partitionPlan,
                    assembledTreeDigest = treeDigest,
                ),
            ),
        )
        val buildGate = PortingBuildGateUseCase(profRepo)
        val savedWs = checkNotNull(wsRepo.getWorkspace(wsId))
        assertTrue(buildGate.verifyBeforeBuild(savedWs, StageId.BUILD_FLASHABLE_ZIP).allowed)

        val verifier = VerifyPortPackageUseCase(wsRepo, profRepo, buildGate)
        val verified = verifier(
            PortPackageVerificationInput(
                workspaceId = wsId,
                targetFilesPath = "$workDirPath/out/target-files.zip",
                packagePath = "$workDirPath/out/package/p3s-essi.zip",
                partitionBytes = mapOf(
                    "system" to 4_000_000_000L,
                    "vendor" to 1_500_000_000L,
                    "product" to 1_400_000_000L,
                    "odm" to 50_000_000L,
                ),
                presentPartitionsInPackage = setOf("system", "vendor", "product", "odm"),
                packageTargetModel = "SM-G998B",
                hasTargetAssertions = true,
                hasSigningMetadata = true,
            ),
        ).getOrThrow()
        assertEquals(
            BootQualificationStatus.BOOT_UNVERIFIED,
            verified.workspace.portingState?.bootQualification,
        )
        assertEquals("Package verified · Boot unverified", verified.badge)

        val qualifier = RecordDeviceQualificationUseCase(wsRepo, profRepo)
        val qualified = qualifier(
            RecordDeviceQualificationRequest(
                workspaceId = wsId,
                targetBuildId = "AP3A.240905.015.A2",
                targetBuildDisplay = "G998BXXSJHZC2",
                donorBuildId = "S901BXXU8ZYK1",
                vendorSku = "p3s",
                odmSku = "AUT",
                checks = DeviceCheckCategory.entries.map { DeviceCheckResult(it, passed = true) },
            ),
        ).getOrThrow()
        assertEquals(BootQualificationStatus.DEVICE_QUALIFIED, qualified.bootQualification)
        assertTrue(qualified.formattedBadge().contains("Device qualified"))
    }

    private fun copyG998bMetadataIntoTemp(src: File, dst: File) {
        listOf(
            "os_partitions_metadata.txt",
            "fs_config-vendor",
            "file_context-vendor",
            "fs_config-odm",
            "file_context-odm",
            "vendor/build.prop",
            "odm/etc/build.prop",
            "vendor/etc/vintf/manifest.xml",
            "vendor/etc/vintf/compatibility_matrix.xml",
        ).forEach { rel ->
            val srcFile = File(src, rel)
            if (srcFile.isFile) {
                File(dst, rel).apply {
                    parentFile?.mkdirs()
                    srcFile.copyTo(this, overwrite = true)
                }
            }
        }
        File(dst, "system/system/build.prop").apply {
            parentFile?.mkdirs()
            writeText("ro.build.id=AP3A.240905.015.A2\nro.build.version.release=15\nro.build.version.sdk=35\n")
        }
        File(dst, "kernel").mkdirs()
        File(dst, "kernel/boot.img").writeBytes(ByteArray(1024))
    }

    private fun populateSyntheticEssiDonor(donorDir: File) {
        donorDir.mkdirs()
        File(donorDir, "os_partitions_metadata.txt").writeText("super_partition_group=group_basic\n")
        File(donorDir, "system/system/build.prop").apply {
            parentFile?.mkdirs()
            writeText(
                """
                ro.product.system.model=SM-S901B
                ro.product.system.device=essi
                ro.build.id=BP2A.250605.031.A3
                ro.build.display.id=S901BXXU8ZYK1
                ro.build.version.release=16
                ro.build.version.sdk=36
                ro.product.cpu.abi=arm64-v8a
                ro.product.cpu.abilist=arm64-v8a,armeabi-v7a,armeabi
                ro.csc.sales_code=EUX
                """.trimIndent(),
            )
        }
        File(donorDir, "system_ext/etc/build.prop").apply {
            parentFile?.mkdirs()
            writeText("ro.product.system_ext.device=essi\n")
        }
        File(donorDir, "product/etc/build.prop").apply {
            parentFile?.mkdirs()
            writeText("ro.product.product.device=essi\n")
        }
        File(donorDir, "fs_config-system").writeText("system/system/build.prop 0 0 0644\n")
        File(donorDir, "file_context-system").writeText("/system/system/build\\.prop u:object_r:system_file:s0\n")
        File(donorDir, "fs_config-system_ext").writeText("system_ext/etc/build.prop 0 0 0644\n")
        File(donorDir, "file_context-system_ext").writeText("/system_ext/etc/build\\.prop u:object_r:system_file:s0\n")
        File(donorDir, "fs_config-product").writeText("product/etc/build.prop 0 0 0644\n")
        File(donorDir, "file_context-product").writeText("/product/etc/build\\.prop u:object_r:system_file:s0\n")
    }
}
