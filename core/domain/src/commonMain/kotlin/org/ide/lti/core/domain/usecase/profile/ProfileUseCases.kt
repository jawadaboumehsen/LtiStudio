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

import kotlinx.datetime.Clock
import org.ide.lti.core.common.utils.sha256
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.repository.snapshot.SnapshotRepository
import org.ide.lti.core.domain.repository.target.WorkspaceDeviceRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SupportedBuildSpec
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.target.MetadataPolicy
import org.ide.lti.core.model.target.PackagePolicy
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.target.TargetFirmware
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.target.TargetStatus
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import java.util.UUID

data class ProfileRevisionChange(val section: String, val summary: String, val affectedStage: StageId)

data class ProfileRevisionDiff(
    val profileId: String,
    val profileName: String,
    val kind: ProfileKind,
    val pinnedRevision: Int,
    val availableRevision: Int,
    val changes: List<ProfileRevisionChange>,
) {
    val hasUpdate: Boolean get() = availableRevision > pinnedRevision
}

/**
 * Compares a workspace's pinned [ProfileRevisionRef] against the current library profile
 * and applies explicit revision adoption while marking downstream validation stale.
 */
class AdoptProfileRevisionUseCase(
    private val profileRepository: RomProfileRepository,
    private val workspaceRepository: WorkspaceRepository,
    private val snapshotRepository: SnapshotRepository,
    private val workspaceDeviceRepository: WorkspaceDeviceRepository? = null,
    private val workspaceManager: org.ide.lti.core.domain.workspace.WorkspaceManager? = null,
) {
    suspend fun checkForUpdates(workspaceId: String): ProfileRevisionDiff? {
        val workspace = workspaceRepository.getWorkspace(workspaceId)
        val ref = workspace?.profileRef
        return if (ref == null) {
            null
        } else {
            when (ref.kind) {
                ProfileKind.MODDING -> moddingRevisionDiff(ref)
                ProfileKind.PORTING -> portingRevisionDiff(ref)
            }
        }
    }

    private suspend fun moddingRevisionDiff(ref: ProfileRevisionRef): ProfileRevisionDiff? {
        val latest = profileRepository.getModdingProfile(ref.profileId)
            ?.takeIf { it.revision > ref.revision }
        return latest?.let {
            val modsCount = it.enabledModuleIds.size
            ProfileRevisionDiff(
                profileId = it.id,
                profileName = it.name,
                kind = ProfileKind.MODDING,
                pinnedRevision = ref.revision,
                availableRevision = it.revision,
                changes = listOf(
                    ProfileRevisionChange(
                        section = "Layout & Debloat",
                        summary = "Updated partitions (${it.targetPartitions.joinToString()}), " +
                            "debloat preset '${it.debloatPresetName}', and $modsCount modules.",
                        affectedStage = StageId.WORK_TREE_ASSEMBLY,
                    ),
                    ProfileRevisionChange(
                        section = "Build & Output",
                        summary = "Filesystem ${it.output.filesystem}, package ${it.output.packageType}.",
                        affectedStage = StageId.BUILD_FLASHABLE_ZIP,
                    ),
                ),
            )
        }
    }

    private suspend fun portingRevisionDiff(ref: ProfileRevisionRef): ProfileRevisionDiff? {
        val latest = profileRepository.getPortingProfile(ref.profileId)
            ?.takeIf { it.revision > ref.revision }
        return latest?.let {
            ProfileRevisionDiff(
                profileId = it.id,
                profileName = it.name,
                kind = ProfileKind.PORTING,
                pinnedRevision = ref.revision,
                availableRevision = it.revision,
                changes = listOf(
                    ProfileRevisionChange(
                        section = "Partition & Layout Rules",
                        summary = "${it.partitionRules.size} partition rules, " +
                            "system_ext=${it.systemExtLayout}, " +
                            "${it.adaptations.size} ordered adaptations.",
                        affectedStage = StageId.PORT_REVIEW_PARTITION_PLAN,
                    ),
                    ProfileRevisionChange(
                        section = "Validation & Output",
                        summary = "Vendor SKUs ${it.expectedVendorSkus.joinToString()}, " +
                            "output ${it.output.packageType}.",
                        affectedStage = StageId.PORT_VALIDATE,
                    ),
                ),
            )
        }
    }

    suspend fun adoptLatestRevision(workspaceId: String): Result<ProfileRevisionRef> = runCatching {
        val workspace = requireNotNull(workspaceRepository.getWorkspace(workspaceId)) {
            "Workspace not found: $workspaceId"
        }
        val currentRef = requireNotNull(workspace.profileRef) {
            "Workspace ${workspace.name} has no pinned profile reference"
        }
        val snapshot = workspace.effectiveSnapshotId?.let { snapshotRepository.getSnapshot(it) }
        val now = Clock.System.now()

        when (currentRef.kind) {
            ProfileKind.MODDING -> {
                val profile = requireNotNull(profileRepository.getModdingProfile(currentRef.profileId)) {
                    "Modding profile not found: ${currentRef.profileId}"
                }
                val nextRef = profile.toRevisionRef()
                val updatedSnapshot = snapshot?.let { current ->
                    ConfigurationSnapshot.create(
                        id = "snap_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspaceId,
                        profileRevision = profile.revision,
                        acquisition = current.acquisition,
                        extraction = current.extraction.copy(
                            dynamicPartitions = profile.targetPartitions.ifEmpty {
                                current.extraction.dynamicPartitions
                            },
                            bootPartitions = profile.bootPartitions.ifEmpty {
                                current.extraction.bootPartitions
                            },
                        ),
                        assembly = current.assembly.copy(
                            includedPartitions = profile.targetPartitions.ifEmpty {
                                current.assembly.includedPartitions
                            },
                            systemExtMode = if (profile.hasStandaloneSystemExt) "standalone" else "fold",
                            propertyOverrides = profile.propertyEdits,
                        ),
                        debloat = current.debloat.copy(
                            enabled = profile.debloatRemoveSelectors.isNotEmpty(),
                            removeSelectors = profile.debloatRemoveSelectors,
                            keepSelectors = profile.debloatKeepSelectors,
                        ),
                        customization = current.customization.copy(
                            enabledPackages = profile.enabledModuleIds,
                        ),
                        build = current.build.copy(
                            filesystem = profile.output.filesystem,
                            compression = profile.output.compression,
                            packageType = profile.output.packageType,
                            filenameTemplate = profile.output.filenameTemplate,
                        ),
                        release = current.release,
                        publish = current.publish,
                        createdAt = now,
                    )
                }
                if (updatedSnapshot != null) {
                    snapshotRepository.saveSnapshot(updatedSnapshot)
                }
                workspaceDeviceRepository?.save(workspaceId, profile.toTargetDevice())
                val updatedWorkspace = workspace.copy(
                    profileRef = nextRef,
                    effectiveSnapshotId = updatedSnapshot?.id ?: workspace.effectiveSnapshotId,
                    targetBinding = workspace.targetBinding?.copy(profileRevision = profile.revision),
                    readinessSummary = "Adopted profile rev ${profile.revision} · re-verify before build",
                )
                workspaceRepository.saveWorkspace(updatedWorkspace)
                workspaceManager?.syncIfCurrent(updatedWorkspace)
                nextRef
            }

            ProfileKind.PORTING -> {
                val profile = requireNotNull(profileRepository.getPortingProfile(currentRef.profileId)) {
                    "Porting profile not found: ${currentRef.profileId}"
                }
                val nextRef = profile.toRevisionRef()
                val updatedSnapshot = snapshot?.let { current ->
                    ConfigurationSnapshot.create(
                        id = "snap_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspaceId,
                        profileRevision = profile.revision,
                        acquisition = current.acquisition,
                        extraction = current.extraction.copy(
                            dynamicPartitions = profile.partitionRules
                                .filter { it.origin != PartitionOrigin.EXCLUDED }
                                .map { it.partition },
                            bootPartitions = profile.kernelPartitions,
                        ),
                        assembly = current.assembly.copy(
                            includedPartitions = profile.partitionRules
                                .filter { it.origin != PartitionOrigin.EXCLUDED }
                                .map { it.partition },
                            systemExtMode = profile.systemExtLayout.toSystemExtMode(),
                            propertyOverrides = profile.optionalPropertyEdits,
                        ),
                        debloat = current.debloat.copy(
                            enabled = profile.optionalDebloatSelectors.isNotEmpty(),
                            removeSelectors = profile.optionalDebloatSelectors,
                        ),
                        customization = current.customization.copy(
                            enabledPackages = profile.optionalModuleIds,
                        ),
                        build = current.build.copy(
                            filesystem = profile.output.filesystem,
                            compression = profile.output.compression,
                            packageType = profile.output.packageType,
                            filenameTemplate = profile.output.filenameTemplate,
                        ),
                        release = current.release,
                        publish = current.publish,
                        createdAt = now,
                    )
                }
                if (updatedSnapshot != null) {
                    snapshotRepository.saveSnapshot(updatedSnapshot)
                }
                workspaceDeviceRepository?.save(workspaceId, profile.toTargetDevice())
                // Clear downstream validation / verification status so stale validation is refused.
                val invalidatedPort = workspace.portingState?.copy(
                    latestReport = null,
                    approvedPartitionPlan = emptyList(),
                    packageVerified = false,
                    bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
                    assembledTreeDigest = null,
                )
                val updatedWorkspace = workspace.copy(
                    profileRef = nextRef,
                    effectiveSnapshotId = updatedSnapshot?.id ?: workspace.effectiveSnapshotId,
                    targetBinding = workspace.targetBinding?.copy(profileRevision = profile.revision),
                    portingState = invalidatedPort,
                    readinessSummary = "Adopted profile rev ${profile.revision} · re-run compatibility analyzer",
                )
                workspaceRepository.saveWorkspace(updatedWorkspace)
                workspaceManager?.syncIfCurrent(updatedWorkspace)
                nextRef
            }
        }
    }
}

fun SystemExtLayoutRule.toSystemExtMode(): String = when (this) {
    SystemExtLayoutRule.AUTO -> "auto"
    SystemExtLayoutRule.FOLD_INTO_SYSTEM -> "fold"
    SystemExtLayoutRule.KEEP_SEPARATE -> "standalone"
}

fun RomModdingProfile.toRevisionRef(): ProfileRevisionRef = ProfileRevisionRef(
    profileId = id,
    kind = ProfileKind.MODDING,
    revision = revision,
    profileName = name,
    contentDigest = sha256("$id:$revision:${targetPartitions.joinToString()}:$filesystem:$debloatPresetName"),
)

fun RomPortingProfile.toRevisionRef(): ProfileRevisionRef = ProfileRevisionRef(
    profileId = id,
    kind = ProfileKind.PORTING,
    revision = revision,
    profileName = name,
    contentDigest = sha256(
        "$id:$revision:$systemExtLayout:${partitionRules.size}:${adaptations.size}:$donorModel:$targetModel",
    ),
)

fun RomModdingProfile.toTargetDevice(): TargetDevice = TargetDevice(
    id = targetDeviceId,
    name = name,
    codename = codename,
    revision = revision,
    availableRegions = allowedRegions.ifEmpty { listOf("GLOBAL") }.map { it.toTargetRegion() },
    availableFirmwares = buildFirmwareMap(supportedBuilds, codename),
    socPlatform = socPlatform,
    filesystemType = filesystem,
    superPartitionBytes = superPartitionBytes,
    superGroupBytes = superGroupSizeBytes ?: superPartitionBytes.coerceAtLeast(1L),
    dynamicPartitions = targetPartitions,
    bootPartitions = bootPartitions,
    status = if (isDraft) TargetStatus.EXPERIMENTAL else TargetStatus.QUALIFIED,
    description = description,
    productName = targetModel,
    fastbootProduct = codename,
    assertModels = listOf(targetModel),
    superGroupName = superGroupName,
    hasStandaloneSystemExt = hasStandaloneSystemExt,
    packagePolicy = PackagePolicy(
        flashablePartitions = targetPartitions,
        flashableBootPartitions = bootPartitions,
        metadataPolicy = MetadataPolicy.DEVICE_FIRST_WITH_PACKAGE_FALLBACK,
    ),
)

fun RomPortingProfile.toTargetDevice(): TargetDevice {
    val regions = supportedTargetBuilds.map { it.regionOrCsc }.distinct().ifEmpty { listOf("GLOBAL") }
    val outputPartitions = partitionRules
        .filter { it.origin != PartitionOrigin.EXCLUDED }
        .map { it.partition }
        .ifEmpty { listOf("system", "vendor", "product", "odm") }
    return TargetDevice(
        id = targetDeviceId,
        name = "$targetModel ($targetCodename <- $donorModel)",
        codename = targetCodename,
        revision = revision,
        availableRegions = regions.map { it.toTargetRegion() },
        availableFirmwares = buildFirmwareMap(supportedTargetBuilds, targetCodename),
        socPlatform = targetPlatform,
        filesystemType = output.filesystem,
        superPartitionBytes = superPartitionBytes,
        superGroupBytes = superGroupSizeBytes ?: superPartitionBytes.coerceAtLeast(1L),
        dynamicPartitions = outputPartitions,
        bootPartitions = kernelPartitions,
        status = if (isDraft) TargetStatus.EXPERIMENTAL else TargetStatus.QUALIFIED,
        description = description,
        productName = targetModel,
        fastbootProduct = targetCodename,
        assertModels = listOf(targetModel),
        superGroupName = superGroupName,
        hasStandaloneSystemExt = systemExtLayout == SystemExtLayoutRule.KEEP_SEPARATE,
        packagePolicy = PackagePolicy(
            flashablePartitions = outputPartitions,
            flashableBootPartitions = kernelPartitions,
            metadataPolicy = MetadataPolicy.DEVICE_FIRST_WITH_PACKAGE_FALLBACK,
        ),
    )
}

private fun String.toTargetRegion(): TargetRegion = when (uppercase()) {
    "CHINA", "CN" -> TargetRegion.CHINA
    else -> TargetRegion.GLOBAL
}

private fun buildFirmwareMap(
    specs: List<SupportedBuildSpec>,
    fallbackCodename: String,
): Map<TargetRegion, List<TargetFirmware>> {
    if (specs.isEmpty()) {
        val defaultFw = TargetFirmware(
            version = "1.0.0",
            buildId = "$fallbackCodename:15/AP3A.240905.015.A2",
            isOfficial = false,
            isRecommended = true,
        )
        return mapOf(TargetRegion.GLOBAL to listOf(defaultFw))
    }
    return specs.groupBy { it.regionOrCsc.toTargetRegion() }.mapValues { (_, list) ->
        list.mapIndexed { idx, spec ->
            TargetFirmware(
                version = spec.buildDisplay.ifBlank { spec.buildId },
                buildId = spec.fingerprintHint.ifBlank { spec.buildId },
                sha256 = spec.partitionSha256.values.firstOrNull(),
                isOfficial = true,
                isRecommended = idx == 0,
            )
        }
    }
}
