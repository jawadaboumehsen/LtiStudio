/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.ide.lti.core.designsystem.theme.AppTheme
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.LtiTheme
import org.ide.lti.core.domain.usecase.profile.toTargetDevice
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.FirmwareTreeMetadata
import org.ide.lti.core.model.profile.PortAnalysisReport
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.PortingWorkspaceState
import org.ide.lti.core.model.profile.VintfVerdict
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.target.TargetBinding
import org.ide.lti.core.model.workspace.Workspace
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class PortingOverviewAndStudioUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun portingOverviewDisplaysPortingReadinessAndDispatchesPortStageCta() {
        val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
        val workspace = Workspace(
            id = "ws-port-ui-1",
            name = "G998B Port",
            path = "/workspaces/g998b-port",
            targetBinding = TargetBinding("ws-port-ui-1", profile.revision),
            workflowKind = WorkspaceWorkflowKind.ROM_PORTING,
            readinessSummary = "Package verified · Boot unverified",
            portingState = PortingWorkspaceState(
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
                latestReport = PortAnalysisReport(
                    profileId = profile.id,
                    profileRevision = profile.revision,
                    target = FirmwareTreeMetadata(role = PortInputRole.TARGET),
                    donor = FirmwareTreeMetadata(role = PortInputRole.DONOR),
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                    packagingAllowed = true,
                    vintfVerdict = VintfVerdict.COMPATIBLE,
                    inputFingerprint = "fp-1",
                ),
                assembledTreeDigest = "digest-1",
                packageVerified = true,
                bootQualification = BootQualificationStatus.BOOT_UNVERIFIED,
            ),
        )
        val state = WorkspaceOverviewMapper.map(
            workspace = workspace,
            targetDevice = profile.toTargetDevice(),
            draft = null,
            hasExplicitValidSource = true,
            signingVerified = false,
        )

        var dispatched: WorkspaceActionUi? = null
        composeTestRule.setContent {
            LtiTheme(appTheme = AppTheme.Dark) {
                Box(Modifier.size(GlassDimens.ReferenceWindowWidth, GlassDimens.ReferenceWindowHeight)) {
                    WorkspaceOverview(
                        state = state,
                        onAction = { dispatched = it },
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Compare & SKUs").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Partition plan").performScrollTo().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Package verified · Boot unverified")
            .onFirst()
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("OverviewCtaButton").performScrollTo().performClick()
        assertEquals(WorkspaceActionUi.OpenStage(StageId.PORT_REVIEW_PARTITION_PLAN), dispatched)
    }
}
