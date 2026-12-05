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

import org.ide.lti.core.domain.pipeline.PipelineStageSequence
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId
import org.ide.lti.feature.rom.studio.api.CanonicalStageDescriptors
import org.ide.lti.feature.rom.studio.shell.registry.DefaultStageEditorRegistry
import org.ide.lti.feature.workspace.studio.porting.PortAdaptStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortCompareStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortPartitionPlanStageEditor
import org.ide.lti.feature.workspace.studio.porting.PortValidateStageEditor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PortStudioWorkflowTest {

    @Test
    fun registryAndDescriptorsSwitchBetweenModdingAndPortingSequences() {
        val moddingDescriptors = CanonicalStageDescriptors.descriptorsFor(WorkspaceWorkflowKind.ROM_MODDING)
        val portingDescriptors = CanonicalStageDescriptors.descriptorsFor(WorkspaceWorkflowKind.ROM_PORTING)

        assertEquals(8, moddingDescriptors.size)
        assertEquals(PipelineStageSequence.ORDER, moddingDescriptors.map { it.stageId })
        assertEquals(9, portingDescriptors.size)
        assertEquals(PipelineStageSequence.PORTING_ORDER, portingDescriptors.map { it.stageId })

        val registry = DefaultStageEditorRegistry(
            editors = listOf(
                PortCompareStageEditor(),
                PortPartitionPlanStageEditor(),
                PortAdaptStageEditor(),
                PortValidateStageEditor(),
            ),
            enforceFullPipeline = false,
        )
        assertNotNull(registry.editorFor(StageId.PORT_COMPARE_COMPATIBILITY))
        assertNotNull(registry.editorFor(StageId.PORT_REVIEW_PARTITION_PLAN))
        assertNotNull(registry.editorFor(StageId.PORT_ADAPT))
        assertNotNull(registry.editorFor(StageId.PORT_VALIDATE))
        assertEquals(4, registry.allEditors(WorkspaceWorkflowKind.ROM_PORTING).size)
    }
}
