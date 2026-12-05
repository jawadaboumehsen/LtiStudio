/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.repository.profile

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.datastore.ProfileLibraryDataSource
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.DeviceCheckCategory
import org.ide.lti.core.model.profile.DeviceCheckResult
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RomProfileRepositoryImplTest {

    @Test
    fun editBumpsRevisionAndExportImportPreservesDeclarativeRulesWithoutSecrets() = runTest {
        val repo = RomProfileRepositoryImpl(ProfileLibraryDataSource(settings = MapSettings()))
        val draft = assertNotNull(
            repo.duplicatePortingProfile(
                DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID,
                "p3s Draft Variant",
            ),
        )
        assertEquals(1, draft.revision)
        assertFalse(draft.isBuiltIn)

        val edited = repo.savePortingProfile(
            draft.copy(description = "Updated description with tested SKU"),
            bumpRevision = true,
        )
        assertEquals(2, edited.revision)

        val exportedJson = repo.exportProfileJson(edited.id, ProfileKind.PORTING)
        assertFalse(exportedJson.contains("avbKeyRef"))
        assertFalse(exportedJson.contains("credentialRef"))
        assertTrue(exportedJson.contains("SM-G998B"))
        assertTrue(exportedJson.contains("SM-S901B"))

        // Import into a clean store
        val cleanRepo = RomProfileRepositoryImpl(ProfileLibraryDataSource(settings = MapSettings()))
        val importedRef = cleanRepo.importProfileJson(exportedJson)
        assertEquals(ProfileKind.PORTING, importedRef.kind)
        val imported = assertNotNull(cleanRepo.getPortingProfile(importedRef.profileId))
        assertNotEquals("", imported.targetModel)
        assertEquals("SM-S901B", imported.donorModel)
        assertEquals(edited.partitionRules.size, imported.partitionRules.size)
    }

    @Test
    fun recordVerifiedCombinationStoresDeviceEvidenceSeparately() = runTest {
        val repo = RomProfileRepositoryImpl(ProfileLibraryDataSource(settings = MapSettings()))
        repo.recordVerifiedCombination(
            profileId = DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID,
            kind = ProfileKind.PORTING,
            evidence = VerifiedCombinationEvidence(
                id = "test-combo-1",
                targetBuildId = "AP3A.240905.015.A2",
                targetBuildDisplay = "G998BXXSJHZC2",
                donorBuildId = "ESSI_API36",
                vendorSku = "p3s",
                odmSku = "AUT",
                packageVerified = true,
                bootQualification = BootQualificationStatus.DEVICE_QUALIFIED,
                checks = listOf(
                    DeviceCheckResult(DeviceCheckCategory.BOOT, passed = true),
                    DeviceCheckResult(DeviceCheckCategory.WIFI, passed = true),
                ),
            ),
        )
        val stored = assertNotNull(repo.getPortingProfile(DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID))
        val recorded = stored.verifiedCombinations.first { it.id == "test-combo-1" }
        assertEquals("Package verified · Device qualified", recorded.formattedBadge())
    }
}
