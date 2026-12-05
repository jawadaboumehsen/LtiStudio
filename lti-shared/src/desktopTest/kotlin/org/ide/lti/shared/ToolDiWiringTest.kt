/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.shared

import io.ltirom.tooling.adapters.adb.DevicesUseCase
import io.ltirom.tooling.adapters.avbtool.ExtractPublicKeyUseCase
import io.ltirom.tooling.core.ToolMetadataRegistry
import org.ide.lti.core.domain.porting.FirmwareTreeInspectorPort
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.domain.porting.PortAssemblyExecutorPort
import org.ide.lti.core.domain.porting.PortingBuildGateUseCase
import org.ide.lti.core.domain.porting.PortingWorkspaceCoordinator
import org.ide.lti.core.domain.porting.RecordDeviceQualificationUseCase
import org.ide.lti.core.domain.porting.VerifyPortPackageUseCase
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.usecase.profile.AdoptProfileRevisionUseCase
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.feature.configuration.ProfilesLibraryViewModel
import org.ide.lti.feature.rom.studio.api.StageEditorRegistry
import org.ide.lti.feature.workspace.creation.CreateWorkspaceViewModel
import org.ide.lti.feature.workspace.panels.run.BuildRunViewModel
import org.ide.lti.feature.workspace.studio.StudioViewModel
import org.ide.lti.shared.di.koinConfiguration
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ToolDiWiringTest {

    @Test
    fun testToolAdapterFamiliesResolvableFromKoin() {
        val application = koinConfiguration()

        try {
            val koin = application.koin
            assertNotNull(koin.getOrNull<DevicesUseCase>(), "adb DevicesUseCase must be resolvable from Koin")
            assertNotNull(
                koin.getOrNull<ExtractPublicKeyUseCase>(),
                "avbtool ExtractPublicKeyUseCase must be resolvable from Koin",
            )
            assertNotNull(koin.getOrNull<ToolMetadataRegistry>(), "ToolMetadataRegistry must be resolvable from Koin")
        } finally {
            application.close()
        }
    }

    @Test
    fun testRomStudioStageEditorsAndViewModelResolvableFromKoin() {
        val application = koinConfiguration()

        try {
            val koin = application.koin
            val registry = koin.getOrNull<StageEditorRegistry>()
            assertNotNull(registry, "StageEditorRegistry must be resolvable from Koin")
            assertEquals(8, registry.allEditors().size, "All 8 stage editors must be registered in Koin")

            val viewModel = koin.getOrNull<StudioViewModel>()
            assertNotNull(viewModel, "StudioViewModel must be resolvable from Koin")
            assertEquals(8, viewModel.shellState.value.pipelineItems.size, "Shell state must have 8 pipeline items")

            assertEquals(
                9,
                registry.allEditors(WorkspaceWorkflowKind.ROM_PORTING).size,
                "All 9 porting stage editors must be registered in Koin",
            )
            assertNotNull(koin.getOrNull<RomProfileRepository>(), "RomProfileRepository must be resolvable")
            assertNotNull(koin.getOrNull<PortAnalyzer>(), "PortAnalyzer must be resolvable")
            assertNotNull(koin.getOrNull<FirmwareTreeInspectorPort>(), "FirmwareTreeInspectorPort must be resolvable")
            assertNotNull(koin.getOrNull<PortAssemblyExecutorPort>(), "PortAssemblyExecutorPort must be resolvable")
            assertNotNull(koin.getOrNull<PortingWorkspaceCoordinator>(), "PortingWorkspaceCoordinator must resolve")
            assertNotNull(koin.getOrNull<PortingBuildGateUseCase>(), "PortingBuildGateUseCase must resolve")
            assertNotNull(koin.getOrNull<VerifyPortPackageUseCase>(), "VerifyPortPackageUseCase must resolve")
            assertNotNull(koin.getOrNull<RecordDeviceQualificationUseCase>(), "RecordDeviceQualification must resolve")
            assertNotNull(koin.getOrNull<AdoptProfileRevisionUseCase>(), "AdoptProfileRevisionUseCase must resolve")
            assertNotNull(koin.getOrNull<ProfilesLibraryViewModel>(), "ProfilesLibraryViewModel must resolve")
            assertNotNull(koin.getOrNull<CreateWorkspaceViewModel>(), "CreateWorkspaceViewModel must resolve")
            assertNotNull(koin.getOrNull<BuildRunViewModel>(), "BuildRunViewModel must resolve")
        } finally {
            application.close()
        }
    }
}
