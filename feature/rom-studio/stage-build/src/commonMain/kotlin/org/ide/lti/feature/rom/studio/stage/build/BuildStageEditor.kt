/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.build

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.ide.lti.core.designsystem.component.progress.GlassLoadingPlaceholder
import org.ide.lti.core.model.run.StageId
import org.ide.lti.feature.rom.studio.api.CanonicalStageDescriptors
import org.ide.lti.feature.rom.studio.api.StageDescriptor
import org.ide.lti.feature.rom.studio.api.StageEditor
import org.ide.lti.feature.rom.studio.api.StageEditorContext
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Immutable
class BuildStageEditor : StageEditor {
    override val stageId: StageId = StageId.BUILD_FLASHABLE_ZIP
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.BUILD

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val viewModel: BuildViewModel = koinViewModel { parametersOf(context.workspaceId) }
        val loading by viewModel.settingsLoading.collectAsStateWithLifecycle()
        if (loading) {
            GlassLoadingPlaceholder("Loading build and signing settings…", modifier)
            return
        }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val device by viewModel.device.collectAsStateWithLifecycle()
        val facts by viewModel.facts.collectAsStateWithLifecycle()
        val coverage by viewModel.coverage.collectAsStateWithLifecycle()

        BuildEditor(
            settings = settings,
            target = device ?: viewModel.targetDevice,
            facts = facts,
            onChange = viewModel::updateSettings,
            onRefresh = viewModel::refresh,
            selectedObjectId = context.selectedObjectId?.value ?: "compression",
            coverage = coverage,
            onCheckCoverage = viewModel::checkCoverage,
            onFixCoverage = { viewModel.setFillInEveryBuild(true) },
            onCoverageRules = viewModel::setCoverageRules,
            modifier = modifier,
            advisor = {
                SizeAdvisorCard(
                    vm = koinViewModel<SizeAdvisorViewModel> { parametersOf(context.workspaceId) },
                    target = device ?: viewModel.targetDevice,
                    settings = settings,
                    facts = facts,
                    onUse = { p, option -> viewModel.updateSettings(option.applyTo(settings, p)) },
                )
            },
        )
    }
}
