/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workspace

import io.ltirom.tooling.core.toStep
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.target.TargetRegion
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.ExtractionSettings
import org.ide.lti.core.model.workspace.Workspace
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand

data class SharedExtractionEntry(
    val cacheKey: String,
    val archiveSha256: String,
    val sourceWorkspaceId: String,
    val sourceExtractedLinuxPath: String,
    val dynamicPartitions: List<String>,
    val bootPartitions: List<String>,
    val recordedAt: Instant,
)

/**
 * Coordinates cross-workspace reuse of verified stock firmware extraction trees
 * when both the input archive SHA-256 and extraction settings match (T2).
 *
 * Two workspaces using the same stock archive with different [RomModdingProfile]
 * customizations keep completely isolated settings and output trees while sharing
 * read-only extracted stock inputs safely.
 */
class SharedExtractionIndex {
    private val mutex = Mutex()
    private val entries = mutableMapOf<String, SharedExtractionEntry>()

    suspend fun record(
        archiveSha256: String,
        workspace: Workspace,
        target: TargetDevice,
        extraction: ExtractionSettings,
    ): SharedExtractionEntry? = workspace.linuxPath
        ?.takeIf { archiveSha256.isNotBlank() && extraction.reuseVerifiedExtraction }
        ?.let { root -> saveEntry(archiveSha256, workspace, root, target, extraction) }

    private suspend fun saveEntry(
        archiveSha256: String,
        workspace: Workspace,
        root: String,
        target: TargetDevice,
        extraction: ExtractionSettings,
    ): SharedExtractionEntry {
        val key = computeExtractionKey(archiveSha256, target, extraction)
        val entry = SharedExtractionEntry(
            cacheKey = key,
            archiveSha256 = archiveSha256,
            sourceWorkspaceId = workspace.id,
            sourceExtractedLinuxPath = "${root.trimEnd('/')}/firmware/extracted",
            dynamicPartitions = extraction.dynamicPartitions.ifEmpty { target.dynamicPartitions },
            bootPartitions = extraction.bootPartitions.ifEmpty { target.bootPartitions },
            recordedAt = Clock.System.now(),
        )
        mutex.withLock { entries[key] = entry }
        return entry
    }

    suspend fun findReusable(
        archiveSha256: String,
        target: TargetDevice,
        extraction: ExtractionSettings,
        excludeWorkspaceId: String? = null,
    ): SharedExtractionEntry? {
        if (archiveSha256.isBlank() || !extraction.reuseVerifiedExtraction) return null
        val key = computeExtractionKey(archiveSha256, target, extraction)
        return mutex.withLock {
            entries[key]?.takeUnless { it.sourceWorkspaceId == excludeWorkspaceId }
        }
    }

    suspend fun reuseIntoWorkspace(
        entry: SharedExtractionEntry,
        targetWorkspace: Workspace,
        execution: PipelineExecutionPort,
    ): Boolean {
        val targetRoot = targetWorkspace.linuxPath?.trimEnd('/') ?: return false
        val destExtracted = "$targetRoot/firmware/extracted"
        val result = execution.execute(
            targetWorkspace,
            CpCommand(
                recursive = true,
                force = true,
                paths = listOf("${entry.sourceExtractedLinuxPath}/.", destExtracted),
            ).toStep(targetRoot),
        )
        return result.exitCode == 0
    }

    companion object {
        fun computeExtractionKey(archiveSha256: String, target: TargetDevice, extraction: ExtractionSettings): String =
            CacheKeys.stage2ExtractionKey(archiveSha256, target, extraction)

        /**
         * Validates that a snapshot matches its pinned [RomModdingProfile] constraints
         * (partition image size budgets & region constraints).
         */
        fun validateAgainstProfile(
            profile: RomModdingProfile,
            snapshot: ConfigurationSnapshot,
            partitionSizes: Map<String, Long>,
        ): List<String> {
            val issues = mutableListOf<String>()
            profile.partitionLimitsBytes.forEach { (partition, limit) ->
                val actual = partitionSizes[partition] ?: return@forEach
                if (limit > 0L && actual > limit) {
                    issues += "Partition '$partition' ($actual B) exceeds profile limit ($limit B)."
                }
            }
            if (profile.allowedRegions.isNotEmpty()) {
                val regionMatch = profile.allowedRegions.any { allowed ->
                    val isChinaCsc = allowed.equals("CN", ignoreCase = true) ||
                        allowed.equals("CHINA", ignoreCase = true) ||
                        allowed.equals("CHC", ignoreCase = true)
                    allowed.equals(snapshot.acquisition.region.id, ignoreCase = true) ||
                        allowed.equals(snapshot.acquisition.region.name, ignoreCase = true) ||
                        (snapshot.acquisition.region == TargetRegion.GLOBAL && !isChinaCsc) ||
                        (snapshot.acquisition.region == TargetRegion.CHINA && isChinaCsc)
                }
                if (!regionMatch) {
                    val regId = snapshot.acquisition.region.id
                    issues += "Region '$regId' is outside profile allowedRegions ${profile.allowedRegions}."
                }
            }
            return issues
        }
    }
}
