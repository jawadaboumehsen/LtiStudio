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

import org.ide.lti.core.model.workspace.PackageType
import org.ide.lti.core.model.workspace.PublishProvider
import org.ide.lti.core.model.workspace.Workspace

/**
 * Built-in catalog containing starter ROM Modding profiles and the verified-reference
 * `p3s -> exynos2100 -> essi` ROM Porting profile derived from UN1CA commit `0c2ea1d6`.
 */
object DefaultProfileCatalog {

    const val UNICA_REFERENCE_COMMIT: String = "0c2ea1d6"
    const val P3S_MODDING_PROFILE_ID: String = "mod-samsung-p3s-aut"
    const val PQ84P01_MODDING_PROFILE_ID: String = "mod-redmagic-pq84p01"
    const val P3S_ESSI_PORTING_PROFILE_ID: String = "port-p3s-exynos2100-essi"

    val G998B_AUT_SHAS: Map<String, String> = mapOf(
        "AP_G998BXXSJHZC2_G998BXXSJHZC2_MQB107295400_REV01_user_low_ship_MULTI_CERT_meta_OS15.tar.md5" to
            "67d24d521567d58072f70a4db21d65603bc28cb5b7bd16a027a35b0d18a700e2",
        "BL_G998BXXSJHZC2_G998BXXSJHZC2_MQB107295400_REV01_user_low_ship_MULTI_CERT.tar.md5" to
            "5b48c27798b103ec906112fc4baad1aacd8d39c970dae6c478d3bd559e2cf31f",
        "CP_G998BXXSJHZA6_CP32677266_MQB105755821_REV01_user_low_ship_MULTI_CERT.tar.md5" to
            "2fe596e0516ad1e9feda6bcdaad36c0ee0cf30b3e6d846e8eaa08f4139c85421",
        "CSC_OXM_G998BOXMJHZC2_MQB107295400_REV01_user_low_ship_MULTI_CERT.tar.md5" to
            "e357481a99295f3100d7951d05123e9e501241cb05890cb393f74589f0037f2",
        "HOME_CSC_OXM_G998BOXMJHZC2_MQB107295400_REV01_user_low_ship_MULTI_CERT.tar.md5" to
            "159133e2b9e092da2ebe09a702a019292f96aa7bcf28636790c71c43f3895662",
    )

    val PQ84P01_MODDING: RomModdingProfile = RomModdingProfile(
        id = PQ84P01_MODDING_PROFILE_ID,
        name = "REDMAGIC Astra (PQ84P01) Stock Mod",
        description = "Official Global / China retail baseline for Snapdragon 8 Elite (NP05J_GB).",
        revision = 1,
        isBuiltIn = true,
        targetDeviceId = "PQ84P01",
        targetModel = "PQ84P01",
        codename = "PQ84P01",
        socPlatform = "Snapdragon 8 Elite (SM8750 / sun)",
        supportedBuilds = listOf(
            SupportedBuildSpec(
                model = "PQ84P01",
                regionOrCsc = "GLOBAL",
                androidVersion = 15,
                apiLevel = 35,
                buildId = "NP05J_GB_V1",
                buildDisplay = "NP05J_GB Official Baseline",
                notes = "Supports GLOBAL and CHINA OTA/fastboot stock images",
            ),
        ),
        allowedRegions = listOf("GLOBAL", "CHINA"),
        targetPartitions = listOf(
            "system",
            "vendor",
            "product",
            "system_ext",
            "odm",
            "vendor_dlkm",
            "system_dlkm",
        ),
        bootPartitions = listOf("boot", "init_boot", "vendor_boot", "dtbo"),
        superPartitionBytes = 17_179_869_184L,
        superGroupName = "qti_dynamic_partitions",
        hasStandaloneSystemExt = true,
        mountLayoutHint = "virtual-ab",
        filesystem = "erofs",
        debloatPresetName = "Light Global Clean",
        validation = ProfileValidationPolicy(
            requireFirmwareIdentity = true,
            requireSkuVintfMatch = false,
            checkKernelModuleConsistency = false,
            checkFilesystemMetadata = true,
            enforcePartitionBudget = true,
            checkInstallerCompatibility = true,
        ),
        output = ProfileOutputPolicy(
            exportTargetFiles = false,
            packageType = PackageType.BOTH,
            filesystem = "erofs",
            compression = "lz4hc,9",
            permittedReleaseProviders = listOf(
                PublishProvider.LOCAL_EXPORT,
                PublishProvider.GITHUB_RELEASE,
            ),
            filenameTemplate = "Lti_{version}_{date}_{device}-sign.zip",
        ),
    )

    val P3S_MODDING: RomModdingProfile = RomModdingProfile(
        id = P3S_MODDING_PROFILE_ID,
        name = "Galaxy S21 Ultra 5G (p3s · SM-G998B) Stock Mod",
        description = "Stock Exynos 2100 AUT Android 15 (G998BXXSJHZC2) modding profile.",
        revision = 1,
        isBuiltIn = true,
        targetDeviceId = "p3s",
        targetModel = "SM-G998B",
        codename = "p3s",
        socPlatform = "Exynos 2100 (exynos2100)",
        supportedBuilds = listOf(
            SupportedBuildSpec(
                model = "SM-G998B",
                regionOrCsc = "AUT",
                androidVersion = 15,
                apiLevel = 35,
                buildId = "AP3A.240905.015.A2",
                buildDisplay = "G998BXXSJHZC2",
                fingerprintHint = "samsung/p3sxxx/essi:15/AP3A.240905.015.A2/G998BXXSJHZC2:user/release-keys",
                partitionSha256 = G998B_AUT_SHAS,
                notes = "Confirmed local AUT Odin archive",
            ),
        ),
        allowedRegions = listOf("AUT", "EUX"),
        targetPartitions = listOf("system", "vendor", "product", "odm"),
        bootPartitions = listOf("boot", "dtbo", "recovery", "vendor_boot"),
        superPartitionBytes = 11_744_051_200L,
        superGroupName = "group_basic",
        superGroupSizeBytes = 11_739_856_896L,
        hasStandaloneSystemExt = false,
        mountLayoutHint = "dynamic-non-ab-folded-system_ext",
        filesystem = "erofs",
        debloatPresetName = "Samsung Stock Clean",
        validation = ProfileValidationPolicy(
            requireFirmwareIdentity = true,
            requireSkuVintfMatch = false,
            checkKernelModuleConsistency = true,
            checkFilesystemMetadata = true,
            enforcePartitionBudget = true,
            checkInstallerCompatibility = true,
        ),
        output = ProfileOutputPolicy(
            exportTargetFiles = false,
            packageType = PackageType.FLASHABLE,
            filesystem = "erofs",
            compression = "lz4hc,9",
            permittedReleaseProviders = listOf(PublishProvider.LOCAL_EXPORT),
            filenameTemplate = "Lti_{version}_{date}_p3s-sign.zip",
        ),
    )

    val P3S_TO_ESSI_PORTING: RomPortingProfile = RomPortingProfile(
        id = P3S_ESSI_PORTING_PROFILE_ID,
        name = "p3s -> exynos2100 -> essi (S21 Ultra <- S22 One UI 8)",
        description = "Cross-generation Exynos 2100 port assembling SM-S901B EUX (API 36) framework " +
            "partitions onto SM-G998B AUT (API 35) hardware partitions with folded system_ext.",
        revision = 1,
        isBuiltIn = true,
        referenceRepoLabel = "UN1CA (local)",
        referenceCommit = UNICA_REFERENCE_COMMIT,
        unicaConfigSummary = "p3s -> exynos2100 -> essi",
        targetDeviceId = "p3s",
        targetModel = "SM-G998B",
        targetCodename = "p3s",
        targetPlatform = "exynos2100",
        targetBoardApiLevel = 30,
        targetShippingApiLevel = 30,
        supportedTargetBuilds = listOf(
            SupportedBuildSpec(
                model = "SM-G998B",
                regionOrCsc = "AUT",
                androidVersion = 15,
                apiLevel = 35,
                buildId = "AP3A.240905.015.A2",
                buildDisplay = "G998BXXSJHZC2",
                fingerprintHint = "samsung/p3sxxx/essi:15/AP3A.240905.015.A2/G998BXXSJHZC2:user/release-keys",
                role = SupportedArchiveRole.TARGET_STOCK,
                partitionSha256 = G998B_AUT_SHAS,
                notes = "Confirmed local SM-G998B AUT stock firmware",
            ),
        ),
        expectedVendorSkus = listOf("p3s", "g998b"),
        expectedOdmSkus = listOf("AUT", "EUX", "OXM"),
        donorModel = "SM-S901B",
        donorDeviceName = "Galaxy S22 (Exynos)",
        donorFirmwareFamily = "essi",
        donorSdkVersion = 36,
        donorBoardApiLevel = 31,
        supportedDonorBuilds = listOf(
            SupportedBuildSpec(
                model = "SM-S901B",
                regionOrCsc = "EUX",
                androidVersion = 16,
                apiLevel = 36,
                buildId = "ESSI_API36",
                buildDisplay = "SM-S901B/EUX Android 16 (API 36)",
                fingerprintHint = "samsung/r0sxxx/essi:16/*",
                role = SupportedArchiveRole.DONOR_STOCK,
                notes = "Required UN1CA essi donor archive (SM-S901B EUX)",
            ),
        ),
        superPartitionBytes = 11_744_051_200L,
        superGroupName = "group_basic",
        superGroupSizeBytes = 11_739_856_896L,
        systemExtLayout = SystemExtLayoutRule.FOLD_INTO_SYSTEM,
        partitionRules = listOf(
            PartitionRule(
                partition = "system",
                origin = PartitionOrigin.MERGED,
                mountPath = "/",
                filesystem = "erofs",
                systemExtLayout = SystemExtLayoutRule.FOLD_INTO_SYSTEM,
                metadataSource = MetadataOwnershipSource.MERGED_WITH_PREFIX,
                notes = "Donor system root plus folded donor system_ext into system/system/system_ext",
            ),
            PartitionRule(
                partition = "system_ext",
                origin = PartitionOrigin.EXCLUDED,
                mountPath = "/system/system_ext",
                filesystem = "erofs",
                systemExtLayout = SystemExtLayoutRule.FOLD_INTO_SYSTEM,
                metadataSource = MetadataOwnershipSource.MERGED_WITH_PREFIX,
                notes = "TARGET_OS_BUILD_SYSTEM_EXT_PARTITION=false; symlinked and prefixed into system",
            ),
            PartitionRule(
                partition = "product",
                origin = PartitionOrigin.DONOR,
                mountPath = "/product",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.DONOR_SIDECAR,
                notes = "Donor Android 16 framework/product partition",
            ),
            PartitionRule(
                partition = "vendor",
                origin = PartitionOrigin.TARGET,
                mountPath = "/vendor",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                notes = "Target SM-G998B vendor with donor sound properties merged into vendor/build.prop",
            ),
            PartitionRule(
                partition = "odm",
                origin = PartitionOrigin.TARGET,
                mountPath = "/odm",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                notes = "Target SM-G998B ODM partition",
            ),
            PartitionRule(
                partition = "vendor_dlkm",
                origin = PartitionOrigin.TARGET,
                mountPath = "/vendor_dlkm",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                notes = "Target vendor_dlkm when present in stock archive",
            ),
            PartitionRule(
                partition = "odm_dlkm",
                origin = PartitionOrigin.TARGET,
                mountPath = "/odm_dlkm",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                notes = "Target odm_dlkm when present in stock archive",
            ),
            PartitionRule(
                partition = "system_dlkm",
                origin = PartitionOrigin.TARGET,
                mountPath = "/system_dlkm",
                filesystem = "erofs",
                metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                notes = "Target system_dlkm when present in stock archive",
            ),
        ),
        kernelPartitions = listOf("boot", "dtbo", "recovery", "vendor_boot"),
        adaptations = listOf(
            AdaptationStep(
                id = "exynos2100-platform-patches",
                name = "Exynos 2100 hardware-family blobs, camera, and stock property rules",
                layer = AdaptationLayer.HARDWARE_FAMILY,
                kind = AdaptationStepKind.PROP_EDIT,
                sourceRef = "native://exynos2100/platform-adapt",
                description = "Applies LtiRom native Exynos 2100 hardware-family properties, single-SIM/edge rules, " +
                    "and vendor compat adjustments (UN1CA p3s/exynos2100 reference).",
                required = true,
                orderIndex = 1,
                affectedComponents = listOf("vendor", "system"),
            ),
            AdaptationStep(
                id = "exynos2100-platform-debloat-sff",
                name = "Exynos 2100 floating-feature & family cleanup",
                layer = AdaptationLayer.HARDWARE_FAMILY,
                kind = AdaptationStepKind.DEBLOAT_RULE,
                sourceRef = "native://exynos2100/floating-feature-debloat",
                description = "Applies Exynos 2100 floating_feature.xml capabilities and hardware-family " +
                    "removals inside Studio without external scripts.",
                required = true,
                orderIndex = 2,
                affectedComponents = listOf("system", "product"),
            ),
            AdaptationStep(
                id = "p3s-target-patches",
                name = "p3s (SM-G998B) camera, raw-camera & variant bindings",
                layer = AdaptationLayer.TARGET_DEVICE,
                kind = AdaptationStepKind.APPLY_OVERLAY,
                sourceRef = "native://p3s/device-adapt",
                description = "Applies Galaxy S21 Ultra (SM-G998B) camera/sensor properties and " +
                    "multi-variant configuration.",
                required = true,
                orderIndex = 3,
                affectedComponents = listOf("vendor", "system"),
            ),
            AdaptationStep(
                id = "p3s-target-overlay-vintf",
                name = "p3s system/product overlays & device VINTF compatibility matrix",
                layer = AdaptationLayer.TARGET_DEVICE,
                kind = AdaptationStepKind.VINTF_MATRIX_EDIT,
                sourceRef = "native://p3s/vintf-overlay",
                description = "Updates device VINTF compatibility matrix, RRO overlays, and p3s floating-feature keys.",
                required = true,
                orderIndex = 4,
                affectedComponents = listOf("vendor", "system", "product"),
            ),
            AdaptationStep(
                id = "essi-framework-adaptations",
                name = "Framework adaptation rules (floating-feature, props, VINTF/VNDK, SELinux)",
                layer = AdaptationLayer.DONOR_FRAMEWORK,
                kind = AdaptationStepKind.PATCH_SCRIPT,
                sourceRef = "native://essi/framework-adapt",
                description = "Applies LtiRom native framework adaptations for cross-generation API 36 donor " +
                    "onto API 35 Exynos 2100 vendor.",
                required = true,
                orderIndex = 5,
                affectedComponents = listOf("system", "product"),
            ),
            AdaptationStep(
                id = "workspace-optional-mods",
                name = "Optional workspace patches & mods",
                layer = AdaptationLayer.CUSTOM_OVERLAY,
                kind = AdaptationStepKind.CUSTOM_SCRIPT,
                sourceRef = "native://workspace/optional-mods",
                description = "Runs user-enabled workspace patches and custom scripts last.",
                required = false,
                orderIndex = 6,
                affectedComponents = listOf("system", "product"),
            ),
        ),
        validation = ProfileValidationPolicy(
            requireFirmwareIdentity = true,
            requireSkuVintfMatch = true,
            checkKernelModuleConsistency = true,
            checkFilesystemMetadata = true,
            enforcePartitionBudget = true,
            checkInstallerCompatibility = true,
        ),
        output = ProfileOutputPolicy(
            exportTargetFiles = true,
            packageType = PackageType.FLASHABLE,
            filesystem = "erofs",
            compression = "lz4hc,9",
            permittedReleaseProviders = listOf(PublishProvider.LOCAL_EXPORT),
            filenameTemplate = "Lti_{version}_{date}_p3s-essi-port.zip",
        ),
        verifiedCombinations = listOf(
            VerifiedCombinationEvidence(
                id = "ref-p3s-g998b-aut-essi-api36",
                targetBuildId = "AP3A.240905.015.A2",
                targetBuildDisplay = "G998BXXSJHZC2 (AUT)",
                donorBuildId = "ESSI_API36",
                donorBuildDisplay = "SM-S901B (EUX / API 36)",
                vendorSku = "p3s",
                odmSku = "AUT",
                packageVerified = false,
                bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
                notes = "Confirmed UN1CA 0c2ea1d6 recipe pairing; awaiting local SM-S901B donor archive " +
                    "and on-device verification.",
            ),
        ),
    )

    val DEFAULT_MODDING_PROFILES: List<RomModdingProfile> = listOf(
        PQ84P01_MODDING,
        P3S_MODDING,
    )

    val DEFAULT_PORTING_PROFILES: List<RomPortingProfile> = listOf(
        P3S_TO_ESSI_PORTING,
    )

    fun effectiveAndroidVersion(workspace: Workspace?, firmwareAndroidVersion: String): String {
        val portingVersion = if (workspace?.workflowKind == WorkspaceWorkflowKind.ROM_PORTING) {
            workspace.portingState?.latestReport?.donor?.androidVersion?.takeIf { it > 0 }
                ?: DEFAULT_PORTING_PROFILES
                    .firstOrNull { it.id == workspace.profileRef?.profileId }
                    ?.supportedDonorBuilds
                    ?.firstOrNull()
                    ?.androidVersion
                    ?.takeIf { it > 0 }
        } else {
            null
        }
        return portingVersion?.toString() ?: firmwareAndroidVersion
    }

    fun effectiveSsi(workspace: Workspace?, fallbackSsi: String): String {
        if (workspace?.workflowKind == WorkspaceWorkflowKind.ROM_PORTING) {
            DEFAULT_PORTING_PROFILES
                .firstOrNull { it.id == workspace.profileRef?.profileId }
                ?.donorFirmwareFamily
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return fallbackSsi
    }
}
