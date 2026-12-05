/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio.di

import org.ide.lti.feature.rom.studio.api.StageEditor
import org.ide.lti.feature.rom.studio.api.StageEditorRegistry
import org.ide.lti.feature.rom.studio.shell.registry.DefaultStageEditorRegistry
import org.ide.lti.feature.workspace.studio.PreflightViewModel
import org.ide.lti.feature.workspace.studio.StudioViewModel
import org.ide.lti.feature.workspace.studio.components.WorkspaceStorageViewModel
import org.ide.lti.feature.workspace.studio.porting.PortAdaptStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortCompareStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortPartitionPlanStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortValidateStageEditor
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

val romStudioShellModule: Module = module {
    single<StageEditor>(named("port-compare")) {
        PortCompareStageEditor(
            workspaceRepository = getOrNull(),
            workspaceManager = getOrNull(),
            profileRepository = getOrNull(),
            treeInspector = getOrNull(),
            portAnalyzer = getOrNull(),
            settingsStore = getOrNull(),
        )
    }
    single<StageEditor>(named("port-partition-plan")) {
        PortPartitionPlanStageEditor(
            workspaceRepository = getOrNull(),
            workspaceManager = getOrNull(),
            profileRepository = getOrNull(),
        )
    }
    single<StageEditor>(named("port-adapt")) {
        PortAdaptStageEditor(
            workspaceRepository = getOrNull(),
            workspaceManager = getOrNull(),
            profileRepository = getOrNull(),
            assemblyExecutor = getOrNull(),
        )
    }
    single<StageEditor>(named("port-validate")) {
        PortValidateStageEditor(
            workspaceRepository = getOrNull(),
            workspaceManager = getOrNull(),
            profileRepository = getOrNull(),
            treeInspector = getOrNull(),
            portAnalyzer = getOrNull(),
            settingsStore = getOrNull(),
            recordDeviceQualification = getOrNull(),
        )
    }

    single<StageEditorRegistry> {
        DefaultStageEditorRegistry(
            editors = getAll(),
            enforceFullPipeline = false,
        )
    }

    viewModel { params ->
        PreflightViewModel(
            workspaceId = params.getOrNull<String>() ?: "",
            preflight = getOrNull(),
            settings = getOrNull(),
            samePhone = getOrNull(),
            upgrade = getOrNull(),
            nextBuild = getOrNull(),
            runs = getOrNull(),
        )
    }
    viewModel { params ->
        WorkspaceStorageViewModel(workspaceId = params.getOrNull<String>() ?: "", storage = getOrNull())
    }
    viewModel { params ->
        StudioViewModel(
            studioPresentationStore = get(),
            stageEditorRegistry = get(),
            initialWorkspaceId = params.getOrNull<String>() ?: "",
            workspaceManager = getOrNull(),
            workspaceDeviceRepository = getOrNull(),
            settingsStore = getOrNull(),
            observeRuns = getOrNull(),
            restore = getOrNull(),
            adoptProfileRevision = getOrNull(),
        )
    }
}

val romStudioModule: Module get() = romStudioShellModule
