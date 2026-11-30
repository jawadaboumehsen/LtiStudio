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

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.RunRecordSnapshot
import org.ide.lti.core.domain.debloat.DebloatDecision
import org.ide.lti.core.domain.pipeline.stages.AppliedModulePlan
import org.ide.lti.core.domain.pipeline.stages.ChangelogDraft
import org.ide.lti.core.domain.pipeline.stages.DebloatStage
import org.ide.lti.core.domain.workbench.DeviceCheckResult
import org.ide.lti.core.domain.workbench.WorkbenchRunner
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import io.ltirom.tooling.operations.RunRecord as RunRecordOp

/**
 * What a succeeded run did, kept in `records/<runId>/` of its workspace so it can be read later without today's
 * work/: the mod plan it applied, the apps Debloat removed, and the fingerprints of the signing keys it was built
 * with. The settings, scripts, mod versions and firmware hash are already in the run's snapshot. Each receipt is
 * there only when its stage was part of the run; a run without a record (older ones) reads as [EMPTY].
 */
data class RunRecord(
    val plan: AppliedModulePlan?,
    val debloat: DebloatDecision?,
    /** SHA-256 of the platform certificate the build signed with, when Build was part of the run. */
    val certificate: String?,
    /** SHA-256 of the AVB public key (DER) the build signed with, when Build was part of the run. */
    val avbKey: String?,
    /** False for a run that left no record. */
    val present: Boolean,
    /** The newest check of a phone running this build ([DeviceTest]); null when none was made. */
    val deviceCheck: DeviceCheckResult? = null,
) {
    companion object {
        val EMPTY: RunRecord = RunRecord(null, null, null, null, present = false)

        /** The folder of [runId]'s record, relative to the workspace. */
        fun dir(runId: String): String = "records/$runId"

        /** The record of [runId] in [workspaceId], read through [runner]; [EMPTY] when it has none. */
        suspend fun read(runner: WorkbenchRunner, workspaceId: String, runId: String): RunRecord =
            fromSnapshot(runner.read(workspaceId) { run(RunRecordOp.read(ToolPath(abs(".")), dir(runId))) })

        /** The newest phone check of every run in [workspaceId] that has one, by run id, in one read. */
        suspend fun deviceChecks(runner: WorkbenchRunner, workspaceId: String): Map<String, DeviceCheckResult> =
            runner.read(workspaceId) { run(RunRecordOp.deviceChecks(ToolPath(abs(".")))) }
                .mapNotNull { (runId, json) ->
                    runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<DeviceCheckResult>(json) }
                        .getOrNull()
                        ?.let { runId to it }
                }
                .toMap()

        private fun fromSnapshot(snapshot: RunRecordSnapshot): RunRecord {
            val deviceCheck = snapshot.deviceCheckJson?.let { json ->
                runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<DeviceCheckResult>(json) }
                    .getOrNull()
            }
            if (!snapshot.present) return EMPTY.copy(deviceCheck = deviceCheck)
            return RunRecord(
                plan = snapshot.modulesPlanJson?.let { json ->
                    runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<AppliedModulePlan>(json) }
                        .getOrNull()
                },
                debloat = snapshot.debloatResultJson?.let(DebloatStage::parseResult),
                certificate = snapshot.certificateSha256,
                avbKey = snapshot.avbKeySha256,
                present = true,
                deviceCheck = deviceCheck,
            )
        }

        /** What `RunRecord.deviceChecks` printed: `<runId>\t<check JSON>` rows; an unreadable check is left out. */
        fun parseDeviceChecks(text: String): Map<String, DeviceCheckResult> = text.lines().mapNotNull { line ->
            val parts = line.split('\t', limit = 2).takeIf { it.size == 2 }
            val check = parts?.let { (_, json) ->
                runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<DeviceCheckResult>(json) }
                    .getOrNull()
            }
            check?.let { parts[0] to it }
        }.toMap()

        /** What `RunRecord.read` printed: `<name>\t<one line of JSON or a fingerprint>` rows. */
        fun parse(text: String): RunRecord {
            val rows = text.lines().mapNotNull { line ->
                line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
            }.toMap()
            val deviceCheck = rows[DEVICE_CHECK]?.let { json ->
                runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<DeviceCheckResult>(json) }
                    .getOrNull()
            }
            if (rows["record"] != "yes") return EMPTY.copy(deviceCheck = deviceCheck)
            return RunRecord(
                plan = rows[PLAN]?.let { json ->
                    runCatching { ConfigurationSnapshot.canonicalJson.decodeFromString<AppliedModulePlan>(json) }
                        .getOrNull()
                },
                debloat = rows[DEBLOAT]?.let(DebloatStage::parseResult),
                certificate = rows["cert"]?.takeIf { it.isNotBlank() },
                avbKey = rows["avb"]?.takeIf { it.isNotBlank() },
                present = true,
                deviceCheck = deviceCheck,
            )
        }

        private const val PLAN = "modules-plan.json"
        private const val DEBLOAT = "debloat-result.json"
        private const val DEVICE_CHECK = "device-check.json"
    }

    /** The changelog of this run: its mods, removed apps and system changes from [snapshot]. */
    fun changes(snapshot: ConfigurationSnapshot?): String = ChangelogDraft.of(plan, debloat, snapshot)
}
