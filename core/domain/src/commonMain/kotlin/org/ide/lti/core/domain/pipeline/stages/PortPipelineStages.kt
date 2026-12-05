/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline.stages

import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.StageDefinition
import org.ide.lti.core.model.run.StageId

/**
 * Porting stage 3: read-only compatibility analysis comparing target and donor firmware
 * identities, ABI, system_ext layout, VINTF SKU evidence, kernel/dlkm, and super budget.
 */
class PortCompareCompatibilityStage : StageDefinition {
    override val id: StageId = StageId.PORT_COMPARE_COMPATIBILITY
    override val requiredToolIds: Set<String> = emptySet()

    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String {
        val port = ctx.workspace.portingState
        val raw = listOf(
            CacheKeys.PIPELINE_VERSION,
            previousStageCacheKey,
            ctx.workspace.profileRef?.let { "${it.profileId}@${it.revision}" }.orEmpty(),
            port?.donorArchivePath.orEmpty(),
            port?.donorExtractedPath.orEmpty(),
            port?.targetExtractedPath.orEmpty(),
            port?.selectedVendorSku.orEmpty(),
            port?.selectedOdmSku.orEmpty(),
            port?.latestReport?.inputFingerprint.orEmpty(),
        ).joinToString("|")
        return CacheKeys.sha256(raw)
    }

    override fun outputs(ctx: StageContext): List<String> = emptyList()

    override fun plan(ctx: StageContext): List<PipelineStep> = emptyList()
}

/**
 * Porting stage 4: per-output partition plan verification requiring resolved rules for every
 * output partition before tree assembly begins.
 */
class PortReviewPartitionPlanStage : StageDefinition {
    override val id: StageId = StageId.PORT_REVIEW_PARTITION_PLAN
    override val requiredToolIds: Set<String> = emptySet()

    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String {
        val plan = ctx.workspace.portingState?.approvedPartitionPlan.orEmpty()
        val planKey = plan.joinToString(";") {
            "${it.partition}:${it.origin}:${it.mountPath}:${it.filesystem}:${it.metadataSource}:${it.resolved}"
        }
        return CacheKeys.sha256("${CacheKeys.PIPELINE_VERSION}|$previousStageCacheKey|$planKey")
    }

    override fun outputs(ctx: StageContext): List<String> = emptyList()

    override fun plan(ctx: StageContext): List<PipelineStep> = emptyList()
}

/**
 * Porting stage 6: ordered native hardware-family, target-device, and framework adaptations
 * applied after fresh port work-tree assembly.
 */
class PortAdaptStage : StageDefinition {
    override val id: StageId = StageId.PORT_ADAPT
    override val requiredToolIds: Set<String> = emptySet()

    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String {
        val port = ctx.workspace.portingState
        val disabled = port?.disabledAdaptationIds?.sorted()?.joinToString(",").orEmpty()
        val digest = port?.assembledTreeDigest.orEmpty()
        return CacheKeys.sha256(
            "${CacheKeys.PIPELINE_VERSION}|$previousStageCacheKey|" +
                "${ctx.workspace.profileRef?.revision ?: 0}|$disabled|$digest|" +
                ctx.snapshot.customization.digestKey(),
        )
    }

    override fun outputs(ctx: StageContext): List<String> = emptyList()

    override fun plan(ctx: StageContext): List<PipelineStep> = emptyList()
}

/**
 * Porting stage 7: pre-packaging validation against selected vendor and ODM SKUs,
 * VINTF compatibility, filesystem metadata, and partition byte budgets.
 */
class PortValidateStage : StageDefinition {
    override val id: StageId = StageId.PORT_VALIDATE
    override val requiredToolIds: Set<String> = emptySet()

    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String {
        val port = ctx.workspace.portingState
        val reportFingerprint = port?.latestReport?.inputFingerprint.orEmpty()
        return CacheKeys.sha256(
            "${CacheKeys.PIPELINE_VERSION}|$previousStageCacheKey|" +
                "${port?.selectedVendorSku.orEmpty()}|${port?.selectedOdmSku.orEmpty()}|$reportFingerprint",
        )
    }

    override fun outputs(ctx: StageContext): List<String> = emptyList()

    override fun plan(ctx: StageContext): List<PipelineStep> = emptyList()
}

private fun org.ide.lti.core.model.workspace.CustomizationSettings.digestKey(): String =
    enabledPackages.sorted().joinToString(",") + ":" + scripts.count { it.enabled }
