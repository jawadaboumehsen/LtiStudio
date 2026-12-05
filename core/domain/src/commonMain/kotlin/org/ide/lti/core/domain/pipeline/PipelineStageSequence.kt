/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline

import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.StageId

/**
 * Single canonical definition of the ROM Modding and ROM Porting pipeline sequences.
 * Directly referenced by [PipelineDefinitionRegistry] and the ROM Studio shell.
 */
object PipelineStageSequence {
    val ORDER: List<StageId> = listOf(
        StageId.FIRMWARE_ACQUISITION,
        StageId.FIRMWARE_EXTRACTION,
        StageId.WORK_TREE_ASSEMBLY,
        StageId.DEBLOAT,
        StageId.MODULE_APPLICATION,
        StageId.BUILD_FLASHABLE_ZIP,
        StageId.GENERATE_OTA_MANIFEST,
        StageId.PUBLISH_RELEASE,
    )

    val PORTING_ORDER: List<StageId> = listOf(
        StageId.FIRMWARE_ACQUISITION,
        StageId.FIRMWARE_EXTRACTION,
        StageId.PORT_COMPARE_COMPATIBILITY,
        StageId.PORT_REVIEW_PARTITION_PLAN,
        StageId.WORK_TREE_ASSEMBLY,
        StageId.PORT_ADAPT,
        StageId.PORT_VALIDATE,
        StageId.BUILD_FLASHABLE_ZIP,
        StageId.PUBLISH_RELEASE,
    )

    fun stagesFor(workflowKind: WorkspaceWorkflowKind): List<StageId> = when (workflowKind) {
        WorkspaceWorkflowKind.ROM_MODDING -> ORDER
        WorkspaceWorkflowKind.ROM_PORTING -> PORTING_ORDER
    }

    /** The stage's name as the app shows it. */
    fun label(stage: StageId, workflowKind: WorkspaceWorkflowKind = WorkspaceWorkflowKind.ROM_MODDING): String =
        when (workflowKind) {
            WorkspaceWorkflowKind.ROM_MODDING -> moddingLabel(stage)
            WorkspaceWorkflowKind.ROM_PORTING -> portingLabel(stage)
        }

    private fun moddingLabel(stage: StageId): String = when (stage) {
        StageId.FIRMWARE_ACQUISITION -> "Acquire firmware"
        StageId.FIRMWARE_EXTRACTION -> "Extract"
        StageId.PORT_COMPARE_COMPATIBILITY -> "Compare compatibility"
        StageId.PORT_REVIEW_PARTITION_PLAN -> "Review partition plan"
        StageId.WORK_TREE_ASSEMBLY -> "Assemble"
        StageId.DEBLOAT -> "Debloat"
        StageId.MODULE_APPLICATION -> "Patches & mods"
        StageId.PORT_ADAPT -> "Adapt"
        StageId.PORT_VALIDATE -> "Validate"
        StageId.BUILD_FLASHABLE_ZIP -> "Build & sign"
        StageId.GENERATE_OTA_MANIFEST -> "Release metadata"
        StageId.PUBLISH_RELEASE -> "Publish"
    }

    private fun portingLabel(stage: StageId): String = when (stage) {
        StageId.FIRMWARE_ACQUISITION -> "Select firmware"
        StageId.FIRMWARE_EXTRACTION -> "Extract both"
        StageId.PORT_COMPARE_COMPATIBILITY -> "Compare compatibility"
        StageId.PORT_REVIEW_PARTITION_PLAN -> "Review partition plan"
        StageId.WORK_TREE_ASSEMBLY -> "Assemble"
        StageId.DEBLOAT -> "Debloat"
        StageId.MODULE_APPLICATION -> "Patches & mods"
        StageId.PORT_ADAPT -> "Adapt"
        StageId.PORT_VALIDATE -> "Validate"
        StageId.BUILD_FLASHABLE_ZIP -> "Build & verify"
        StageId.GENERATE_OTA_MANIFEST -> "Release metadata"
        StageId.PUBLISH_RELEASE -> "Metadata & publish"
    }

    fun orderOf(stageId: StageId, workflowKind: WorkspaceWorkflowKind = WorkspaceWorkflowKind.ROM_MODDING): Int {
        val sequence = stagesFor(workflowKind)
        val index = sequence.indexOf(stageId)
        require(index >= 0) { "Stage $stageId is not part of $workflowKind pipeline sequence" }
        return index + 1
    }
}
