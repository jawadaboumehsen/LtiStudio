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

import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.FirmwarePartitionInventory
import org.ide.lti.core.model.profile.FirmwareTreeMetadata
import org.ide.lti.core.model.profile.PortFindingCategory
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.VintfVerdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PortAnalyzerFixturesTest {

    private val analyzer = PortAnalyzer()
    private val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING

    private fun validTargetMetadata(): FirmwareTreeMetadata = FirmwareTreeMetadata(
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
        supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        socPlatform = "exynos2100",
        superPartitionBytes = 11_744_051_200L,
        superGroupName = "group_basic",
        superGroupSizeBytes = 11_739_856_896L,
        hasSeparateSystemExt = false,
        hasFoldedSystemExt = true,
        detectedVendorSkus = listOf("p3s"),
        detectedOdmSkus = listOf("AUT"),
        vendorVintfManifestFiles = listOf("manifest.xml", "deviceManifest.xml"),
        bootKernelRelease = "5.4.254",
        kernelImages = mapOf("boot" to 67_108_864L, "dtbo" to 8_388_608L, "vendor_boot" to 67_108_864L),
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
            FirmwarePartitionInventory(
                "vendor_dlkm",
                true,
                sizeBytes = 60_000_000L,
                hasFileContexts = true,
                hasFsConfig = true,
                kernelRelease = "5.4.254",
            ),
        ),
    )

    private fun validDonorMetadata(): FirmwareTreeMetadata = FirmwareTreeMetadata(
        role = PortInputRole.DONOR,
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
        supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        socPlatform = "s5e9925",
        hasSeparateSystemExt = true,
        hasFoldedSystemExt = false,
        partitions = listOf(
            FirmwarePartitionInventory(
                partition = "system",
                present = true,
                sizeBytes = 4_200_000_000L,
                hasFileContexts = true,
                hasFsConfig = true,
            ),
            FirmwarePartitionInventory(
                partition = "system_ext",
                present = true,
                sizeBytes = 900_000_000L,
                hasFileContexts = true,
                hasFsConfig = true,
            ),
            FirmwarePartitionInventory(
                partition = "product",
                present = true,
                sizeBytes = 1_400_000_000L,
                hasFileContexts = true,
                hasFsConfig = true,
            ),
        ),
    )

    @Test
    fun missingDonorArchiveIsReportedClearlyWithoutBlockingTargetInspection() {
        val missingDonor = FirmwareTreeMetadata(
            role = PortInputRole.DONOR,
            archivePath = "/missing/SM-S901B_EUX.zip",
            archivePresent = false,
            extractedPresent = false,
        )
        val report = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = validTargetMetadata(),
                donor = missingDonor,
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
            ),
        )
        assertFalse(report.packagingAllowed)
        assertTrue(
            report.findings.any {
                it.category == PortFindingCategory.ARCHIVE_PRESENCE && it.whatWeFound.contains("SM-S901B")
            },
        )
    }

    @Test
    fun wrongDonorModelTriggersBlockingIdentityMismatch() {
        val wrongDonor = validDonorMetadata().copy(
            model = "SM-S928B",
            primaryAbi = "riscv64",
            supportedAbis = listOf("riscv64"),
        )
        val report = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = validTargetMetadata(),
                donor = wrongDonor,
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
            ),
        )
        assertFalse(report.packagingAllowed)
        assertTrue(report.findings.any { it.category == PortFindingCategory.IDENTITY_MISMATCH })
        assertTrue(report.findings.any { it.category == PortFindingCategory.ABI_COMPATIBILITY })
    }

    @Test
    fun missingAndAmbiguousSkuProducesIncompleteVintfVerdict() {
        val ambiguousTarget = validTargetMetadata().copy(detectedVendorSkus = listOf("p3s", "p3sk"))
        val ambiguousReport = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = ambiguousTarget,
                donor = validDonorMetadata(),
                selectedVendorSku = "",
                selectedOdmSku = "AUT",
            ),
        )
        assertEquals(VintfVerdict.INCOMPLETE, ambiguousReport.vintfVerdict)
        assertFalse(ambiguousReport.packagingAllowed)
        assertTrue(
            ambiguousReport.findings.any {
                it.category == PortFindingCategory.VINTF_SKU && it.severity == PortFindingSeverity.BLOCKING
            },
        )
    }

    @Test
    fun unreadableApexAndIncompatibleVintfHalBlockPackaging() {
        val badTarget = validTargetMetadata().let { t ->
            t.copy(
                partitions = t.partitions + FirmwarePartitionInventory(
                    partition = "system_dlkm",
                    present = true,
                    unreadableApexFiles = listOf("vendor/apex/corrupt.apex"),
                    hasFileContexts = true,
                    hasFsConfig = true,
                ),
            )
        }
        val report = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = badTarget,
                donor = validDonorMetadata(),
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
                incompatibleVintfHals = listOf("vendor.samsung.hardware.camera.provider@4.0"),
            ),
        )
        assertEquals(VintfVerdict.INCOMPATIBLE, report.vintfVerdict)
        assertFalse(report.packagingAllowed)
        assertTrue(report.findings.any { it.category == PortFindingCategory.APEX_METADATA })
        assertTrue(report.findings.any { it.category == PortFindingCategory.VINTF_SKU })
    }

    @Test
    fun oversizedPartitionExceedingSuperBudgetIsBlocked() {
        val hugeDonor = validDonorMetadata().let { d ->
            d.copy(
                partitions = listOf(
                    FirmwarePartitionInventory(
                        partition = "system",
                        present = true,
                        sizeBytes = 10_500_000_000L,
                        hasFileContexts = true,
                        hasFsConfig = true,
                    ),
                    FirmwarePartitionInventory(
                        partition = "system_ext",
                        present = true,
                        sizeBytes = 1_500_000_000L,
                        hasFileContexts = true,
                        hasFsConfig = true,
                    ),
                    FirmwarePartitionInventory(
                        partition = "product",
                        present = true,
                        sizeBytes = 1_500_000_000L,
                        hasFileContexts = true,
                        hasFsConfig = true,
                    ),
                ),
            )
        }
        val report = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = validTargetMetadata(),
                donor = hugeDonor,
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
            ),
        )
        assertFalse(report.packagingAllowed)
        assertTrue(report.findings.any { it.category == PortFindingCategory.PARTITION_BUDGET })
    }

    @Test
    fun validP3sToEssiFixtureProducesCompatibleVintfFoldedSystemExtAndAllowedPackaging() {
        val report = analyzer.analyze(
            PortAnalyzeRequest(
                profile = profile,
                target = validTargetMetadata(),
                donor = validDonorMetadata(),
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
            ),
        )
        assertEquals(VintfVerdict.COMPATIBLE, report.vintfVerdict)
        assertTrue(report.packagingAllowed)
        assertEquals(0, report.blockingCount)
        assertTrue(report.findings.any { it.category == PortFindingCategory.SYSTEM_EXT_LAYOUT })
        val systemRow = report.partitionPlan.first { it.partition == "system" }
        assertTrue(systemRow.transformation.contains("folded system_ext"))
        assertTrue(systemRow.resolved)
    }
}
