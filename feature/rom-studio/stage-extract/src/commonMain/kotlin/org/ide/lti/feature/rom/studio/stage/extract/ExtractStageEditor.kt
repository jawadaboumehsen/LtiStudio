/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.extract

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
class ExtractStageEditor : StageEditor {
    override val stageId: StageId = StageId.FIRMWARE_EXTRACTION
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.EXTRACT

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val viewModel: ExtractViewModel = koinViewModel { parametersOf(context.workspaceId) }
        val loading by viewModel.settingsLoading.collectAsStateWithLifecycle()
        if (loading) {
            GlassLoadingPlaceholder("Loading extraction settings…", modifier)
            return
        }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val device by viewModel.device.collectAsStateWithLifecycle()
        val facts by viewModel.facts.collectAsStateWithLifecycle()
        val archiveActions = remember(viewModel) {
            ArchiveActions(
                pickArchive = viewModel::openArchive,
                enter = viewModel::enter,
                up = viewModel::up,
                toggle = viewModel::toggleMember,
                copyOut = viewModel::copyOutSelected,
            )
        }
        LaunchedEffect(context.workspaceId) { viewModel.refreshFacts() }

        ExtractEditor(
            settings = settings,
            target = device ?: viewModel.targetDevice,
            onChange = { viewModel.updateSettings(it) },
            selectedObjectId = context.selectedObjectId?.value ?: "archive-layout",
            facts = facts,
            onValidate = context.onValidationRequested,
            onSave = context.onSaveRequested,
            onReplace = viewModel::replacePartition,
            onUseStock = viewModel::useStockImage,
            onReextract = viewModel::reextract,
            archiveActions = archiveActions,
            modifier = modifier,
        )
    }
}
