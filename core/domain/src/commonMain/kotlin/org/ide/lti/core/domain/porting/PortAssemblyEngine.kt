/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.porting

import kotlinx.serialization.Serializable
import org.ide.lti.core.model.profile.AdaptationStep
import org.ide.lti.core.model.profile.PartitionPlanRow
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SystemExtLayoutRule

@Serializable
data class PortAssemblyRequest(
    val profile: RomPortingProfile,
    val partitionPlan: List<PartitionPlanRow>,
    val targetExtractedDir: String,
    val donorExtractedDir: String,
    val workDir: String,
    val selectedVendorSku: String,
    val selectedOdmSku: String,
    val disabledAdaptationIds: Set<String> = emptySet(),
    /** Optional hook ID used in tests or validation dry-runs to simulate a mid-step failure for rollback checks. */
    val failAtAdaptationId: String? = null,
    val wslDistro: String? = null,
)

@Serializable
data class SymlinkRecord(val linkRelativePath: String, val target: String)

@Serializable
data class AppliedAdaptationRecord(
    val stepId: String,
    val stepName: String,
    val layer: String,
    val affectedPartitions: List<String>,
    val changesSummary: String,
)

@Serializable
data class PortAssemblyReceipt(
    val profileId: String,
    val profileRevision: Int,
    val systemExtLayout: SystemExtLayoutRule,
    val copiedPartitions: List<String>,
    val foldedSystemExt: Boolean,
    val mergedSidecarLines: Int,
    val preservedSymlinks: List<SymlinkRecord>,
    val appliedAdaptations: List<AppliedAdaptationRecord>,
    val affectedPartitions: List<String>,
    val assembledTreeDigest: String,
)

/**
 * Transactional port assembly and native adaptation executor (T4).
 *
 * Builds the fresh port work tree in a staging folder from read-only extracted
 * target and donor inputs, handles folded vs separate `system_ext` layouts,
 * preserves metadata/SELinux sidecars & symlinks, runs native profile adaptations
 * in layer order, and atomically promotes to `work/` (rolling back cleanly on failure).
 */
interface PortAssemblyExecutorPort {
    suspend fun assembleAndAdapt(request: PortAssemblyRequest): Result<PortAssemblyReceipt>
}

/**
 * Pure sidecar prefix/merge helpers and native adaptation rules derived from the
 * `p3s -> exynos2100 -> essi` recipe without calling any external repository scripts.
 */
object PortAssemblyPlanner {

    fun orderedAdaptations(profile: RomPortingProfile, disabledIds: Set<String> = emptySet()): List<AdaptationStep> =
        profile.adaptations
            .filter { it.enabled && (it.required || it.id !in disabledIds) }
            .sortedWith(compareBy({ it.layer.ordinal }, { it.orderIndex }))

    /**
     * Rewrites donor `file_context-system_ext` lines so paths fold cleanly under
     * `/system/system_ext` or `/system/system/system_ext` while preserving SELinux labels.
     */
    fun rewriteFoldedSystemExtFileContexts(lines: List<String>): List<String> = lines.mapNotNull { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
        when {
            trimmed.startsWith("/system_ext") -> "/system$trimmed"
            trimmed.startsWith("^/system_ext") -> "^/system${trimmed.removePrefix("^")}"
            else -> trimmed
        }
    }

    /**
     * Merges donor `fs_config-system_ext` entries into `system/system/system_ext` format cleanly.
     */
    fun rewriteFoldedSystemExtFsConfig(lines: List<String>): List<String> = lines.mapNotNull { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
        when {
            trimmed.startsWith("system_ext/") -> "system/system/$trimmed"
            trimmed.startsWith("system_ext ") -> "system/system/$trimmed"
            trimmed.startsWith("/system_ext/") -> "system/system$trimmed"
            else -> trimmed
        }
    }

    /**
     * Merges audio/acoustics properties from donor `vendor/build.prop` into target
     * `vendor/build.prop` lines without duplicating existing keys.
     */
    fun mergeVendorAudioProperties(targetVendorProps: List<String>, donorVendorProps: List<String>): List<String> {
        val existingKeys = targetVendorProps.mapNotNull { line ->
            line.substringBefore('=', "").trim().takeIf { it.isNotEmpty() && !it.startsWith("#") }
        }.toMutableSet()
        val audioPrefixes = listOf(
            "ro.config.media_vol_steps",
            "ro.config.vc_call_vol_steps",
            "af.",
            "audio.",
            "ro.vendor.audio.",
            "persist.vendor.audio.",
        )
        val donorAdditions = donorVendorProps.filter { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || '=' !in trimmed) return@filter false
            val key = trimmed.substringBefore('=').trim()
            key !in existingKeys && audioPrefixes.any { prefix -> key.startsWith(prefix) }
        }
        return if (donorAdditions.isEmpty()) {
            targetVendorProps
        } else {
            targetVendorProps + listOf("", "# Merged donor audio properties (LtiRom Studio)") + donorAdditions
        }
    }
}
