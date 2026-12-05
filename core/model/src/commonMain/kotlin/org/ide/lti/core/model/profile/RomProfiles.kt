/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.model.profile

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import org.ide.lti.core.model.workspace.PackageType
import org.ide.lti.core.model.workspace.PublishProvider

/**
 * Top-level workflow classification for workspaces and studio pipelines.
 * Existing persisted workspaces default to [ROM_MODDING].
 */
@Serializable
enum class WorkspaceWorkflowKind {
    ROM_MODDING,
    ROM_PORTING,
    ;

    val displayName: String
        get() = when (this) {
            ROM_MODDING -> "Modding"
            ROM_PORTING -> "Porting"
        }
}

/**
 * Distinguishes the two first-class profile types managed in the Studio Profiles library.
 */
@Serializable
enum class ProfileKind {
    MODDING,
    PORTING,
    ;

    val workflowKind: WorkspaceWorkflowKind
        get() = when (this) {
            MODDING -> WorkspaceWorkflowKind.ROM_MODDING
            PORTING -> WorkspaceWorkflowKind.ROM_PORTING
        }

    val displayName: String
        get() = when (this) {
            MODDING -> "ROM Modding"
            PORTING -> "ROM Porting"
        }
}

/**
 * Pinned profile revision stored on a workspace, recent entry, and build run so
 * library edits never silently mutate an active workspace.
 */
@Serializable
data class ProfileRevisionRef(
    val profileId: String,
    val kind: ProfileKind,
    val revision: Int,
    val profileName: String = profileId,
    val contentDigest: String = "",
) {
    init {
        require(profileId.isNotBlank()) { "profileId must not be blank" }
        require(revision >= 1) { "revision must be >= 1, was $revision" }
    }
}

@Serializable
enum class SupportedArchiveRole {
    TARGET_STOCK,
    DONOR_STOCK,
}

@Serializable
data class SupportedBuildSpec(
    val model: String,
    val regionOrCsc: String,
    val androidVersion: Int,
    val apiLevel: Int,
    val buildId: String,
    val buildDisplay: String = "",
    val fingerprintHint: String = "",
    val role: SupportedArchiveRole = SupportedArchiveRole.TARGET_STOCK,
    val partitionSha256: Map<String, String> = emptyMap(),
    val notes: String = "",
)

@Serializable
enum class SystemExtLayoutRule {
    AUTO,
    FOLD_INTO_SYSTEM,
    KEEP_SEPARATE,
}

@Serializable
enum class PartitionOrigin {
    TARGET,
    DONOR,
    MERGED,
    GENERATED,
    EXCLUDED,
}

@Serializable
enum class MetadataOwnershipSource {
    TARGET_SIDECAR,
    DONOR_SIDECAR,
    MERGED_WITH_PREFIX,
    SYNTHESIZED,
}

@Serializable
data class PartitionRule(
    val partition: String,
    val origin: PartitionOrigin,
    val mountPath: String,
    val filesystem: String = "erofs",
    val systemExtLayout: SystemExtLayoutRule = SystemExtLayoutRule.AUTO,
    val metadataSource: MetadataOwnershipSource = MetadataOwnershipSource.TARGET_SIDECAR,
    val maxSizeBytes: Long? = null,
    val resolved: Boolean = true,
    val notes: String = "",
)

@Serializable
enum class AdaptationLayer {
    HARDWARE_FAMILY,
    TARGET_DEVICE,
    DONOR_FRAMEWORK,
    CUSTOM_OVERLAY,
}

@Serializable
enum class AdaptationStepKind {
    APPLY_OVERLAY,
    PATCH_SCRIPT,
    PROP_EDIT,
    VINTF_MATRIX_EDIT,
    DEBLOAT_RULE,
    RRO_OVERLAY,
    CUSTOM_SCRIPT,
}

@Serializable
data class AdaptationStep(
    val id: String,
    val name: String,
    val layer: AdaptationLayer,
    val kind: AdaptationStepKind = AdaptationStepKind.PATCH_SCRIPT,
    val sourceRef: String = "",
    val description: String = "",
    val required: Boolean = true,
    val enabled: Boolean = true,
    val orderIndex: Int = 0,
    val affectedComponents: List<String> = emptyList(),
)

@Serializable
data class ProfileValidationPolicy(
    val requireFirmwareIdentity: Boolean = true,
    val requireSkuVintfMatch: Boolean = false,
    val checkKernelModuleConsistency: Boolean = false,
    val checkFilesystemMetadata: Boolean = true,
    val enforcePartitionBudget: Boolean = true,
    val checkInstallerCompatibility: Boolean = true,
)

@Serializable
data class ProfileOutputPolicy(
    val exportTargetFiles: Boolean = true,
    val packageType: PackageType = PackageType.FLASHABLE,
    val filesystem: String = "erofs",
    val compression: String = "lz4hc,9",
    val permittedReleaseProviders: List<PublishProvider> = listOf(
        PublishProvider.LOCAL_EXPORT,
        PublishProvider.GITHUB_RELEASE,
    ),
    val filenameTemplate: String = "Lti_{version}_{date}_{device}-sign.zip",
)

@Serializable
enum class PackageVerificationBadge {
    UNVERIFIED,
    PACKAGE_VERIFIED,
    ;

    val label: String
        get() = when (this) {
            UNVERIFIED -> "Package unverified"
            PACKAGE_VERIFIED -> "Package verified"
        }
}

@Serializable
enum class BootQualificationStatus {
    BOOT_UNVERIFIED,
    DEVICE_QUALIFIED,
    DEVICE_FAILED,
    ;

    val label: String
        get() = when (this) {
            BOOT_UNVERIFIED -> "Boot unverified"
            DEVICE_QUALIFIED -> "Device qualified"
            DEVICE_FAILED -> "Device check failed"
        }
}

@Serializable
enum class DeviceCheckCategory(val displayName: String) {
    BOOT("Boot"),
    CALLS_AND_DATA("Calls & Data"),
    WIFI("Wi-Fi"),
    CAMERA("Camera"),
    AUDIO("Audio"),
    SENSORS("Sensors"),
}

@Serializable
data class DeviceCheckResult(val category: DeviceCheckCategory, val passed: Boolean, val notes: String = "")

@Serializable
data class VerifiedCombinationEvidence(
    val id: String,
    val targetBuildId: String,
    val targetBuildDisplay: String,
    val donorBuildId: String? = null,
    val donorBuildDisplay: String? = null,
    val vendorSku: String = "",
    val odmSku: String = "",
    val packageVerified: Boolean = false,
    val bootQualification: BootQualificationStatus = BootQualificationStatus.BOOT_UNVERIFIED,
    val checks: List<DeviceCheckResult> = emptyList(),
    val recordedAt: Instant? = null,
    val notes: String = "",
) {
    fun formattedBadge(): String {
        val pkg = if (packageVerified) {
            PackageVerificationBadge.PACKAGE_VERIFIED.label
        } else {
            PackageVerificationBadge.UNVERIFIED.label
        }
        return "$pkg · ${bootQualification.label}"
    }
}

/**
 * Reusable profile defining device rules, layout, debloat/patch defaults, validation,
 * output policy, and tested evidence for ROM Modding workspaces.
 */
@Serializable
data class RomModdingProfile(
    val id: String,
    val name: String,
    val description: String = "",
    val revision: Int = 1,
    val isBuiltIn: Boolean = false,
    val isDraft: Boolean = false,
    val updatedAt: Instant? = null,
    val targetDeviceId: String,
    val targetModel: String,
    val codename: String,
    val socPlatform: String,
    val supportedBuilds: List<SupportedBuildSpec> = emptyList(),
    val allowedRegions: List<String> = emptyList(),
    val targetPartitions: List<String> = emptyList(),
    val bootPartitions: List<String> = emptyList(),
    val superPartitionBytes: Long = 0L,
    val superGroupName: String = "group_basic",
    val superGroupSizeBytes: Long? = null,
    val hasStandaloneSystemExt: Boolean = true,
    val mountLayoutHint: String = "dynamic",
    val filesystem: String = "erofs",
    val partitionLimitsBytes: Map<String, Long> = emptyMap(),
    val debloatPresetName: String = "Balanced",
    val debloatRemoveSelectors: List<String> = emptyList(),
    val debloatKeepSelectors: List<String> = emptyList(),
    val propertyEdits: Map<String, String> = emptyMap(),
    val overlayTargets: List<String> = emptyList(),
    val enabledModuleIds: List<String> = emptyList(),
    val moduleOrder: List<String> = emptyList(),
    val validation: ProfileValidationPolicy = ProfileValidationPolicy(),
    val output: ProfileOutputPolicy = ProfileOutputPolicy(),
    val testedEvidence: List<VerifiedCombinationEvidence> = emptyList(),
)

/**
 * Reusable profile defining a target/donor firmware pairing, per-partition rules,
 * layout conversion (e.g. folded system_ext), ordered hardware/target/framework
 * adaptations, SKU validation rules, and verified combination evidence.
 */
@Serializable
data class RomPortingProfile(
    val id: String,
    val name: String,
    val description: String = "",
    val revision: Int = 1,
    val isBuiltIn: Boolean = false,
    val isDraft: Boolean = false,
    val updatedAt: Instant? = null,
    val referenceRepoLabel: String = "",
    val referenceCommit: String = "",
    val unicaConfigSummary: String = "",
    val targetDeviceId: String,
    val targetModel: String,
    val targetCodename: String,
    val targetPlatform: String,
    val targetBoardApiLevel: Int = 30,
    val targetShippingApiLevel: Int = 30,
    val supportedTargetBuilds: List<SupportedBuildSpec> = emptyList(),
    val expectedVendorSkus: List<String> = emptyList(),
    val expectedOdmSkus: List<String> = emptyList(),
    val donorModel: String,
    val donorDeviceName: String,
    val donorFirmwareFamily: String,
    val donorSdkVersion: Int = 36,
    val donorBoardApiLevel: Int = 31,
    val supportedDonorBuilds: List<SupportedBuildSpec> = emptyList(),
    val superPartitionBytes: Long = 0L,
    val superGroupName: String = "group_basic",
    val superGroupSizeBytes: Long? = null,
    val systemExtLayout: SystemExtLayoutRule = SystemExtLayoutRule.FOLD_INTO_SYSTEM,
    val partitionRules: List<PartitionRule> = emptyList(),
    val kernelPartitions: List<String> = listOf("boot", "dtbo", "recovery", "vendor_boot"),
    val adaptations: List<AdaptationStep> = emptyList(),
    val optionalPropertyEdits: Map<String, String> = emptyMap(),
    val optionalDebloatSelectors: List<String> = emptyList(),
    val optionalModuleIds: List<String> = emptyList(),
    val validation: ProfileValidationPolicy = ProfileValidationPolicy(
        requireFirmwareIdentity = true,
        requireSkuVintfMatch = true,
        checkKernelModuleConsistency = true,
        checkFilesystemMetadata = true,
        enforcePartitionBudget = true,
        checkInstallerCompatibility = true,
    ),
    val output: ProfileOutputPolicy = ProfileOutputPolicy(),
    val verifiedCombinations: List<VerifiedCombinationEvidence> = emptyList(),
)

/**
 * Declarative profile export payload containing configuration and build references,
 * explicitly excluding signing keys, credentials, and firmware archives.
 */
@Serializable
data class ExportedProfileBundle(
    val schemaVersion: Int = 1,
    val kind: ProfileKind,
    val moddingProfile: RomModdingProfile? = null,
    val portingProfile: RomPortingProfile? = null,
)
