/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.metadata

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
class MetadataStageEditor : StageEditor {
    override val stageId: StageId = StageId.GENERATE_OTA_MANIFEST
    override val descriptor: StageDescriptor = CanonicalStageDescriptors.METADATA

    @Composable
    override fun Content(context: StageEditorContext, modifier: Modifier) {
        val viewModel: MetadataViewModel = koinViewModel { parametersOf(context.workspaceId) }
        val loading by viewModel.settingsLoading.collectAsStateWithLifecycle()
        if (loading) {
            GlassLoadingPlaceholder("Loading release metadata settings…", modifier)
            return
        }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val device by viewModel.device.collectAsStateWithLifecycle()
        val manifest by viewModel.manifest.collectAsStateWithLifecycle()
        val manifestLoading by viewModel.manifestLoading.collectAsStateWithLifecycle()
        val draftLoading by viewModel.draftLoading.collectAsStateWithLifecycle()
        val saveError by viewModel.saveError.collectAsStateWithLifecycle()
        LaunchedEffect(context.workspaceId) { viewModel.refreshManifest() }

        MetadataEditor(
            settings = settings,
            target = device ?: viewModel.targetDevice,
            onChange = { viewModel.updateSettings(it) },
            selectedObjectId = context.selectedObjectId?.value ?: "release-identity",
            manifest = manifest,
            manifestLoading = manifestLoading,
            draftLoading = draftLoading,
            saveError = saveError,
            onValidate = context.onValidationRequested,
            onSave = context.onSaveRequested,
            modifier = modifier,
            onDraftChangelog = viewModel::draftChangelog,
        )
    }
}
