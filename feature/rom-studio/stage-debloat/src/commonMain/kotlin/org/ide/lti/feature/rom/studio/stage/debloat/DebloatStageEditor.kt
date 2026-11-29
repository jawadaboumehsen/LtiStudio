/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.debloat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
class DebloatStageEditor : StageEditor {
    override val stageId: StageId = StageId.DEBLOAT
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.DEBLOAT

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val viewModel: DebloatViewModel = koinViewModel { parametersOf(context.workspaceId) }
        val loading by viewModel.settingsLoading.collectAsStateWithLifecycle()
        if (loading) {
            GlassLoadingPlaceholder("Loading Debloat settings…", modifier)
            return
        }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val facts by viewModel.facts.collectAsStateWithLifecycle()
        val actions = remember(viewModel) {
            DebloatActions(
                restore = viewModel::restore,
                restoreAll = viewModel::restoreAll,
                importList = viewModel::importList,
                exportList = viewModel::exportList,
                savePreset = viewModel::savePreset,
                applyPreset = viewModel::applyPreset,
                deletePreset = viewModel::deletePreset,
                applyDevicePicks = viewModel::applyDevicePicks,
                dismiss = viewModel::dismissMessage,
            )
        }

        DebloatEditor(
            settings = settings,
            facts = facts,
            onChange = viewModel::updateSettings,
            onToggle = viewModel::toggleRemoval,
            onUnpick = viewModel::unpick,
            onRefresh = viewModel::refresh,
            selectedObjectId = context.selectedObjectId?.value ?: "inventory",
            goalShort = { short ->
                CompressionGoalCard(koinViewModel { parametersOf(context.workspaceId) }, short)
            },
            actions = actions,
            modifier = modifier,
        )
    }
}
