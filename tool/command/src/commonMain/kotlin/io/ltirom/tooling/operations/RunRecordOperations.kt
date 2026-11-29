/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Parsed contents of a run's `records/<runId>/` directory produced by [RunRecord.read]. */
data class RunRecordSnapshot(
    val present: Boolean,
    val modulesPlanJson: String?,
    val debloatResultJson: String?,
    val deviceCheckJson: String?,
    val certificateSha256: String?,
    val avbKeySha256: String?,
) {
    companion object {
        val EMPTY: RunRecordSnapshot = RunRecordSnapshot(
            present = false,
            modulesPlanJson = null,
            debloatResultJson = null,
            deviceCheckJson = null,
            certificateSha256 = null,
            avbKeySha256 = null,
        )
    }
}

/** Typed operations for persisting and reading run receipts under `records/<runId>/`. */
object RunRecord {
    internal const val READ_SCRIPT: String = """cd "$1" || exit 1
d="$2"
[ -d "${'$'}d" ] && [ ! -L "${'$'}d" ] || exit 0
[ -f "${'$'}d/keys.tsv" ] && printf 'record\tyes\n'
for f in modules-plan.json debloat-result.json device-check.json; do
  [ -f "${'$'}d/${'$'}f" ] && printf '%s\t%s\n' "${'$'}f" "${'$'}(tr -d '\n\r' < "${'$'}d/${'$'}f")"
done
[ -f "${'$'}d/keys.tsv" ] && cat "${'$'}d/keys.tsv"
exit 0"""

    internal const val WRITE_SCRIPT: String = """cd "$1" || exit 1
d="$2"; t="${'$'}d.partial"
[ -L records ] && exit 1
[ -d "${'$'}d" ] && exit 0
mkdir -p records && rm -rf "${'$'}t" && mkdir "${'$'}t" || exit 1
keep() { if [ -f "${'$'}1" ] && [ ! -L "${'$'}1" ]; then cp -- "${'$'}1" "${'$'}t/${'$'}2" || exit 1; fi; }
if [ "$3" = 1 ]; then keep work/modules/plan.json modules-plan.json; fi
if [ "$4" = 1 ]; then keep work/debloat/result.json debloat-result.json; fi
cert="$5"; avb="$6"; : > "${'$'}t/keys.tsv" || exit 1
if [ -f "${'$'}cert" ]; then
  f=${'$'}(openssl x509 -in "${'$'}cert" -noout -fingerprint -sha256 2>/dev/null) &&
    printf 'cert\t%s\n' "${'$'}{f#*=}" >> "${'$'}t/keys.tsv"
fi
if [ -f "${'$'}avb" ]; then
  k=${'$'}(openssl pkey -in "${'$'}avb" -pubout -outform DER 2>/dev/null | sha256sum | cut -d' ' -f1) &&
    [ "${'$'}k" != e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855 ] &&
    printf 'avb\t%s\n' "${'$'}k" >> "${'$'}t/keys.tsv"
fi
mv -T "${'$'}t" "${'$'}d""""

    internal const val DEVICE_CHECKS_SCRIPT: String = """cd "$1" || exit 1
[ -d records ] && [ ! -L records ] || exit 0
for f in records/*/device-check.json; do
  [ -f "${'$'}f" ] && [ ! -L "${'$'}f" ] && [ ! -L "${'$'}{f%/*}" ] || continue
  r=${'$'}{f#records/}; printf '%s\t%s\n' "${'$'}{r%%/*}" "${'$'}(tr -d '\n\r' < "${'$'}f")"
done
exit 0"""

    fun read(workspaceRoot: ToolPath, recordDir: String): PureToolOperation<RunRecordSnapshot> =
        Read(workspaceRoot, recordDir)

    fun write(
        workspaceRoot: ToolPath,
        recordDir: String,
        includeModulesPlan: Boolean,
        includeDebloatResult: Boolean,
        platformCertPath: ToolPath? = null,
        avbKeyPath: ToolPath? = null,
    ): PureToolOperation<Unit> = Write(
        workspaceRoot = workspaceRoot,
        recordDir = recordDir,
        includeModulesPlan = includeModulesPlan,
        includeDebloatResult = includeDebloatResult,
        platformCertPath = platformCertPath,
        avbKeyPath = avbKeyPath,
    )

    fun deviceChecks(workspaceRoot: ToolPath): PureToolOperation<Map<String, String>> = DeviceChecks(workspaceRoot)

    internal fun parseReadOutput(text: String): RunRecordSnapshot {
        val rows = text.lines().mapNotNull { line ->
            line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
        }.toMap()
        val deviceCheckJson = rows["device-check.json"]?.takeIf { it.isNotBlank() }
        if (rows["record"] != "yes") {
            return RunRecordSnapshot.EMPTY.copy(deviceCheckJson = deviceCheckJson)
        }
        return RunRecordSnapshot(
            present = true,
            modulesPlanJson = rows["modules-plan.json"]?.takeIf { it.isNotBlank() },
            debloatResultJson = rows["debloat-result.json"]?.takeIf { it.isNotBlank() },
            deviceCheckJson = deviceCheckJson,
            certificateSha256 = rows["cert"]?.takeIf { it.isNotBlank() },
            avbKeySha256 = rows["avb"]?.takeIf { it.isNotBlank() },
        )
    }

    internal fun parseDeviceChecksOutput(text: String): Map<String, String> = text.lines().mapNotNull { line ->
        val parts = line.split('\t', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val runId = parts[0].takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val payload = parts[1].takeIf { it.isNotBlank() } ?: return@mapNotNull null
        runId to payload
    }.toMap()

    data class Read(val workspaceRoot: ToolPath, val recordDir: String) : PureToolOperation<RunRecordSnapshot> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", READ_SCRIPT, "sh", workspaceRoot.value, recordDir)

        override fun parseResult(result: CommandExecutionResult): RunRecordSnapshot = parseReadOutput(result.stdout)
    }

    data class Write(
        val workspaceRoot: ToolPath,
        val recordDir: String,
        val includeModulesPlan: Boolean,
        val includeDebloatResult: Boolean,
        val platformCertPath: ToolPath? = null,
        val avbKeyPath: ToolPath? = null,
    ) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(
            "-c",
            WRITE_SCRIPT,
            "sh",
            workspaceRoot.value,
            recordDir,
            if (includeModulesPlan) "1" else "0",
            if (includeDebloatResult) "1" else "0",
            platformCertPath?.value.orEmpty(),
            avbKeyPath?.value.orEmpty(),
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class DeviceChecks(val workspaceRoot: ToolPath) : PureToolOperation<Map<String, String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", DEVICE_CHECKS_SCRIPT, "sh", workspaceRoot.value)

        override fun parseResult(result: CommandExecutionResult): Map<String, String> =
            parseDeviceChecksOutput(result.stdout)
    }
}
