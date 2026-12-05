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

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.ide.lti.core.model.workspace.RecentProject
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.core.model.workspace.WorkspaceManifest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RomProfileSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun legacyWorkspaceJsonDefaultsToRomModding() {
        val legacyWorkspaceJson = """
            {
              "id": "ws-legacy",
              "name": "Legacy Astra",
              "path": "C:/Workspaces/Legacy",
              "type": "LOCAL",
              "layoutVersion": 1
            }
        """.trimIndent()
        val workspace = json.decodeFromString<Workspace>(legacyWorkspaceJson)
        assertEquals(WorkspaceWorkflowKind.ROM_MODDING, workspace.workflowKind)
        assertNull(workspace.profileRef)
        assertNull(workspace.portingState)

        val legacyRecentJson = """
            {
              "workspaceId": "ws-legacy",
              "name": "Legacy Astra",
              "path": "C:/Workspaces/Legacy",
              "lastOpened": "2026-01-01T00:00:00Z"
            }
        """.trimIndent()
        val recent = json.decodeFromString<RecentProject>(legacyRecentJson)
        assertEquals(WorkspaceWorkflowKind.ROM_MODDING, recent.workflowKind)
        assertNull(recent.profileRef)

        val legacyManifestJson = """
            {
              "id": "ws-legacy",
              "layoutVersion": 1,
              "targetBinding": { "profileId": "PQ84P01", "profileRevision": 1 },
              "createdAt": "2026-01-01T00:00:00Z",
              "appVersion": "1.0.0"
            }
        """.trimIndent()
        val manifest = json.decodeFromString<WorkspaceManifest>(legacyManifestJson)
        assertEquals(WorkspaceWorkflowKind.ROM_MODDING, manifest.workflowKind)
        assertNull(manifest.profileRef)
    }

    @Test
    fun p3sEssiPortingProfileRoundTripsWithExpectedRecipe() {
        val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        val encoded = json.encodeToString(profile)
        val decoded = json.decodeFromString<RomPortingProfile>(encoded)

        assertEquals(profile.id, decoded.id)
        assertEquals("0c2ea1d6", decoded.referenceCommit)
        assertEquals("p3s -> exynos2100 -> essi", decoded.unicaConfigSummary)
        assertEquals("SM-G998B", decoded.targetModel)
        assertEquals("SM-S901B", decoded.donorModel)
        assertEquals(35, decoded.supportedTargetBuilds.single().apiLevel)
        assertEquals(36, decoded.supportedDonorBuilds.single().apiLevel)
        assertEquals(SystemExtLayoutRule.FOLD_INTO_SYSTEM, decoded.systemExtLayout)
        assertTrue(decoded.adaptations.first().layer == AdaptationLayer.HARDWARE_FAMILY)
        assertFalse(decoded.verifiedCombinations.single().packageVerified)
        assertEquals(BootQualificationStatus.BOOT_UNVERIFIED, decoded.verifiedCombinations.single().bootQualification)
    }

    @Test
    fun packageVerifiedBadgeRemainsBootUnverifiedUntilDeviceCheck() {
        val state = PortingWorkspaceState(packageVerified = true)
        assertEquals("Package verified · Boot unverified", state.statusBadge())

        val qualified = VerifiedCombinationEvidence(
            id = "ev-1",
            targetBuildId = "AP3A.240905.015.A2",
            targetBuildDisplay = "G998BXXSJHZC2",
            donorBuildId = "ESSI_API36",
            vendorSku = "p3s",
            odmSku = "AUT",
            packageVerified = true,
            bootQualification = BootQualificationStatus.DEVICE_QUALIFIED,
        )
        assertEquals("Package verified · Device qualified", qualified.formattedBadge())
    }
}
