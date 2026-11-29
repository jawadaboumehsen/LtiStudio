/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.patch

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
class PatchStageEditor : StageEditor {
    override val stageId: StageId = StageId.MODULE_APPLICATION
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.PATCH

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val selected = context.selectedObjectId?.value ?: "module-catalog"
        if (selected in ContentTools.ALL) {
            val tools: ContentToolsViewModel = koinViewModel { parametersOf(context.workspaceId) }
            val state by tools.state.collectAsStateWithLifecycle()
            ContentToolsPane(toolId = selected, state = state, viewModel = tools, modifier = modifier)
        } else {
            val viewModel: PatchViewModel = koinViewModel { parametersOf(context.workspaceId) }
            val loading by viewModel.settingsLoading.collectAsStateWithLifecycle()
            if (loading) {
                GlassLoadingPlaceholder("Loading patch settings…", modifier)
            } else {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val facts by viewModel.facts.collectAsStateWithLifecycle()
                val saveError by viewModel.saveError.collectAsStateWithLifecycle()
                if (selected == SCRIPTS) {
                    val checks by viewModel.scriptCheck.collectAsStateWithLifecycle()
                    ScriptsPane(
                        settings = settings,
                        onChange = viewModel::updateSettings,
                        checks = checks,
                        saveError = saveError,
                        onCheck = viewModel::checkScript,
                        modifier = modifier,
                    )
                } else {
                    val lab by viewModel.lab.collectAsStateWithLifecycle()
                    PatchEditor(
                        settings = settings,
                        facts = facts,
                        lab = lab,
                        onCheckTogether = viewModel::checkTogether,
                        onToggle = viewModel::toggle,
                        onRefresh = viewModel::refresh,
                        onOpenPlugins = context.onOpenPlugins,
                        selectedObjectId = selected,
                        saveError = saveError,
                        modifier = modifier,
                    )
                }
            }
        }
    }
}
