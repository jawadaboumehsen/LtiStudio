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

import kotlinx.serialization.Serializable

@Serializable
enum class PortInputRole {
    TARGET,
    DONOR,
}

@Serializable
enum class VintfVerdict {
    COMPATIBLE,
    INCOMPATIBLE,
    INCOMPLETE,
    NOT_RUN,
    ;

    val label: String
        get() = when (this) {
            COMPATIBLE -> "Compatible"
            INCOMPATIBLE -> "Incompatible"
            INCOMPLETE -> "Incomplete"
            NOT_RUN -> "Not run"
        }
}

@Serializable
enum class PortFindingSeverity {
    INFO,
    WARNING,
    BLOCKING,
}

@Serializable
enum class PortFindingCategory {
    ARCHIVE_PRESENCE,
    IDENTITY_MISMATCH,
    ABI_COMPATIBILITY,
    SYSTEM_EXT_LAYOUT,
    VINTF_SKU,
    KERNEL_AND_DLKM,
    APEX_METADATA,
    PARTITION_BUDGET,
    PARTITION_PLAN,
    INSTALLER_COMPATIBILITY,
}

@Serializable
data class PortFinding(
    val id: String,
    val severity: PortFindingSeverity,
    val category: PortFindingCategory,
    val title: String,
    val whatWeInspected: String,
    val whatWeFound: String,
    val whatYouCanFix: String,
    val evidenceTargetPath: String? = null,
    val affectedPartition: String? = null,
)

@Serializable
data class PartitionPlanRow(
    val partition: String,
    val origin: PartitionOrigin,
    val mountPath: String,
    val filesystem: String,
    val transformation: String,
    val metadataSource: MetadataOwnershipSource,
    val estimatedBytes: Long,
    val budgetBytes: Long?,
    val resolved: Boolean,
    val issueSummary: String? = null,
)

@Serializable
data class FirmwarePartitionInventory(
    val partition: String,
    val present: Boolean,
    val directoryPath: String = "",
    val sizeBytes: Long = 0L,
    val hasFileContexts: Boolean = false,
    val hasFsConfig: Boolean = false,
    val hasBuildProp: Boolean = false,
    val apexFiles: List<String> = emptyList(),
    val unreadableApexFiles: List<String> = emptyList(),
    val kernelRelease: String? = null,
    val dlkmModules: List<String> = emptyList(),
)

@Serializable
data class FirmwareTreeMetadata(
    val role: PortInputRole,
    val archivePath: String = "",
    val extractedPath: String = "",
    val archivePresent: Boolean = false,
    val extractedPresent: Boolean = false,
    val model: String = "",
    val codename: String = "",
    val regionOrCsc: String = "",
    val buildId: String = "",
    val buildDisplay: String = "",
    val androidVersion: Int = 0,
    val apiLevel: Int = 0,
    val fingerprint: String = "",
    val primaryAbi: String = "",
    val supportedAbis: List<String> = emptyList(),
    val socPlatform: String = "",
    val superPartitionBytes: Long = 0L,
    val superGroupName: String = "",
    val superGroupSizeBytes: Long = 0L,
    val hasSeparateSystemExt: Boolean = false,
    val hasFoldedSystemExt: Boolean = false,
    val detectedVendorSkus: List<String> = emptyList(),
    val detectedOdmSkus: List<String> = emptyList(),
    val vendorVintfManifestFiles: List<String> = emptyList(),
    val odmVintfManifestFiles: List<String> = emptyList(),
    val bootKernelRelease: String = "",
    val kernelImages: Map<String, Long> = emptyMap(),
    val partitions: List<FirmwarePartitionInventory> = emptyList(),
    val archiveHashesSha256: Map<String, String> = emptyMap(),
)

@Serializable
data class PortAnalysisReport(
    val profileId: String,
    val profileRevision: Int,
    val target: FirmwareTreeMetadata,
    val donor: FirmwareTreeMetadata,
    val selectedVendorSku: String = "",
    val selectedOdmSku: String = "",
    val vintfVerdict: VintfVerdict = VintfVerdict.NOT_RUN,
    val partitionPlan: List<PartitionPlanRow> = emptyList(),
    val findings: List<PortFinding> = emptyList(),
    val blockingCount: Int = 0,
    val warningCount: Int = 0,
    val packagingAllowed: Boolean = false,
    val inputFingerprint: String = "",
)

/**
 * Porting-specific inputs, selected SKUs, latest analysis report, and package verification
 * status persisted with a ROM Porting workspace.
 */
@Serializable
data class PortingWorkspaceState(
    val donorArchivePath: String? = null,
    val donorExtractedPath: String? = null,
    val targetExtractedPath: String? = null,
    val selectedVendorSku: String = "",
    val selectedOdmSku: String = "",
    val approvedPartitionPlan: List<PartitionPlanRow> = emptyList(),
    val disabledAdaptationIds: Set<String> = emptySet(),
    val latestReport: PortAnalysisReport? = null,
    val packageVerified: Boolean = false,
    val bootQualification: BootQualificationStatus = BootQualificationStatus.BOOT_UNVERIFIED,
    val assembledTreeDigest: String? = null,
    val verifiedTargetFilesPath: String? = null,
    val verifiedPackagePath: String? = null,
    val recordedEvidence: List<VerifiedCombinationEvidence> = emptyList(),
) {
    fun statusBadge(): String {
        val pkg = if (packageVerified) {
            PackageVerificationBadge.PACKAGE_VERIFIED.label
        } else {
            PackageVerificationBadge.UNVERIFIED.label
        }
        return "$pkg · ${bootQualification.label}"
    }
}
