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

import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.porting.PortAnalyzeRequest
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.PortFindingCategory
import org.ide.lti.core.model.profile.PortInputRole
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalG998bInspectionTest {

    @Test
    fun inspectsLocalG998bAutTargetAndReportsMissingS901bDonorWithoutDownloading() = runTest {
        val targetTree = File("\\\\wsl.localhost\\Ubuntu\\home\\lti\\p3s-sources\\rom\\out\\fw\\SM-G998B_AUT")
        val targetArchive = File(
            "\\\\wsl.localhost\\Ubuntu\\home\\lti\\p3s-sources\\rom\\out\\odin\\SM-G998B_AUT\\" +
                "AP_G998BXXSJHZC2_G998BXXSJHZC2_MQB107295400_REV01_user_low_ship_MULTI_CERT_meta_OS15.tar.md5",
        )
        assumeTrue("Local SM-G998B AUT firmware is required", targetTree.isDirectory)

        val inspector = LocalFirmwareTreeInspector()
        val targetMeta = inspector.inspect(
            role = PortInputRole.TARGET,
            archivePath = targetArchive.absolutePath,
            extractedPath = targetTree.absolutePath,
        )
        assertTrue(targetMeta.extractedPresent)
        assertTrue(targetMeta.archivePresent)
        assertEquals("AP3A.240905.015.A2", targetMeta.buildId)
        assertEquals(35, targetMeta.apiLevel)
        assertEquals(15, targetMeta.androidVersion)
        assertEquals(11_744_051_200L, targetMeta.superPartitionBytes)
        assertTrue(targetMeta.vendorVintfManifestFiles.isNotEmpty())

        val missingDonorMeta = inspector.inspect(
            role = PortInputRole.DONOR,
            archivePath = "\\\\wsl.localhost\\Ubuntu\\home\\lti\\p3s-sources\\rom\\out\\odin\\SM-S901B_EUX",
            extractedPath = null,
        )
        assertFalse(missingDonorMeta.archivePresent)

        val report = PortAnalyzer().analyze(
            PortAnalyzeRequest(
                profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING,
                target = targetMeta,
                donor = missingDonorMeta,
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
}
