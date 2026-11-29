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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Metadata describing one expected output binary/JAR when verifying a store version via [ToolStore.check]. */
data class ToolStoreOutputSpec(
    val toolId: String,
    val file: String,
    val isJar: Boolean = false,
    val probeArgs: List<String> = emptyList(),
    val acceptedExitCodes: Set<Int> = setOf(0),
    val probeSignature: String? = null,
)

/** Raw installed version entry discovered in a tool group's store directory by [ToolStore.inspect]. */
data class ToolStoreRawVersion(val versionId: String, val rawJson: String)

/** Store-directory inventory snapshot parsed from [ToolStore.inspect]. */
data class ToolStoreGroupInspection(
    val absent: Boolean,
    val currentVersion: String?,
    val versions: List<ToolStoreRawVersion>,
)

/** Latest unfinished installation operation record discovered under `work/` by [ToolStore.interrupted]. */
data class ToolStoreInterruptedOp(val opId: String, val versionId: String, val startedAt: String)

/** Typed operations for inspecting and verifying the managed `LtiRomTools` store state. */
object ToolStore {
    private const val PROBE_SECONDS = 10
    private val CHECK_EXIT_CODES = setOf(0, 1)
    private val SIGNATURE_ESCAPE_REGEX = Regex("[^A-Za-z0-9_]")
    private val LENIENT_JSON = Json { ignoreUnknownKeys = true }

    fun inspect(groupDir: ToolPath): PureToolOperation<ToolStoreGroupInspection> = Inspect(groupDir)

    fun interrupted(baseDir: ToolPath): PureToolOperation<Map<String, ToolStoreInterruptedOp>> = Interrupted(baseDir)

    fun check(
        versionDir: ToolPath,
        outputs: List<ToolStoreOutputSpec>,
        supportFiles: List<String> = emptyList(),
        probe: Boolean = true,
    ): PureToolOperation<Boolean> = Check(
        versionDir = versionDir,
        outputs = outputs,
        supportFiles = supportFiles,
        probe = probe,
    )

    fun checkResultFile(resultFile: ToolPath): PureToolOperation<Boolean> = CheckResultFile(resultFile)

    internal fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    internal fun validateRelativePath(path: String) {
        require(path.isNotBlank() && !path.startsWith("/") && !path.startsWith("\\") && !path.contains("..")) {
            "Invalid or escaping relative path: $path"
        }
    }

    internal fun inspectScript(groupDir: String): String = buildString {
        val qGroupDir = shellQuote(groupDir)
        appendLine("if [ ! -d $qGroupDir ]; then echo 'ABSENT'; exit 0; fi")
        appendLine("curr=\$(readlink $qGroupDir/current 2>/dev/null || echo '')")
        appendLine("echo \"CURRENT=\$curr\"")
        appendLine("for d in $qGroupDir/*; do")
        appendLine("  if [ -d \"\$d\" ] && [ ! -L \"\$d\" ]; then")
        appendLine("    b=\$(basename \"\$d\")")
        appendLine("    if [ \"\$b\" != 'current' ] && [ \"\$b\" != 'previous' ]; then")
        appendLine("      if [ -f \"\$d/version.json\" ]; then")
        appendLine("        echo \"VER_START=\$b\"")
        appendLine("        cat \"\$d/version.json\"")
        appendLine("        echo 'VER_END'")
        appendLine("      fi")
        appendLine("    fi")
        appendLine("  fi")
        appendLine("done")
    }

    internal fun interruptedScript(baseDir: String): String = buildString {
        appendLine("if [ -d " + shellQuote("$baseDir/work") + " ]; then")
        appendLine("  for d in " + shellQuote("$baseDir/work") + "/*; do")
        appendLine("    if [ -d \"\$d\" ] && [ -f \"\$d/op.json\" ]; then")
        appendLine("      opId=\$(basename \"\$d\")")
        appendLine("      if [ ! -f " + shellQuote("$baseDir/results") + "/\"\$opId.json\" ]; then")
        appendLine("        echo \"INTERRUPTED_START=\$opId\"")
        appendLine("        cat \"\$d/op.json\"")
        appendLine("        echo 'INTERRUPTED_END'")
        appendLine("      fi")
        appendLine("    fi")
        appendLine("  done")
        appendLine("fi")
    }

    internal fun checkScript(
        versionDir: String,
        outputs: List<ToolStoreOutputSpec>,
        supportFiles: List<String>,
        probe: Boolean,
    ): String {
        val files = outputs.joinToString(" && ") {
            validateRelativePath(it.file)
            val flag = if (it.isJar) "-r" else "-x"
            val qFile = shellQuote("$versionDir/${it.file}")
            "[ -s $qFile ] && [ $flag $qFile ]"
        }
        val support = supportFiles.joinToString(" && ") { "[ -e ${shellQuote("$versionDir/$it")} ]" }
        val probes = if (probe) probeChecks(versionDir, outputs) else ""
        return listOf(files, support, probes).filter { it.isNotBlank() }.joinToString(" && ").ifBlank { "true" }
    }

    private fun probeChecks(versionDir: String, outputs: List<ToolStoreOutputSpec>): String {
        if (outputs.isEmpty()) return "true"
        return buildString {
            append("{ pids=''; ")
            for (out in outputs) {
                val file = shellQuote("$versionDir/${out.file}")
                val launcher = if (out.isJar) "java -jar $file" else file
                val args = out.probeArgs.joinToString(" ") { shellQuote(it) }
                val accepted = out.acceptedExitCodes.joinToString("|")
                val signature = shellQuote(out.probeSignature ?: defaultSignature(out.toolId))
                append("(t=\$(mktemp) || exit 1; ")
                append("timeout $PROBE_SECONDS $launcher $args </dev/null >\"\$t\" 2>&1; rc=\$?; ok=1; ")
                append("case \$rc in $accepted) head -c 16384 \"\$t\" | grep -Eiq $signature && ok=0;; esac; ")
                append("rm -f \"\$t\"; exit \$ok) & ")
                append("pids=\"\$pids \$!\"; ")
            }
            append("ok=0; for pid in \$pids; do wait \$pid || ok=1; done; [ \$ok = 0 ]; }")
        }
    }

    private fun defaultSignature(toolId: String): String =
        "usage|version|help|options|" + toolId.replace(SIGNATURE_ESCAPE_REGEX, ".")

    internal fun parseInspect(output: String): ToolStoreGroupInspection {
        if (output.trim() == "ABSENT") {
            return ToolStoreGroupInspection(absent = true, currentVersion = null, versions = emptyList())
        }
        val lines = output.lines()
        val current = lines.firstOrNull { it.startsWith("CURRENT=") }
            ?.substringAfter("CURRENT=")
            ?.trim()
            ?.ifBlank { null }
        val versions = extractRawVersionBlocks(lines).map { (verId, json) -> ToolStoreRawVersion(verId, json) }
        return ToolStoreGroupInspection(absent = false, currentVersion = current, versions = versions)
    }

    private fun extractRawVersionBlocks(lines: List<String>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx]
            if (line.startsWith("VER_START=")) {
                val verId = line.substringAfter("VER_START=").trim()
                idx++
                if (verId == "current" || verId == "previous") continue
                val jsonSb = StringBuilder()
                while (idx < lines.size && lines[idx] != "VER_END") {
                    jsonSb.appendLine(lines[idx])
                    idx++
                }
                result.add(verId to jsonSb.toString().trim())
            }
            idx++
        }
        return result
    }

    internal fun parseInterrupted(output: String): Map<String, ToolStoreInterruptedOp> {
        val result = mutableMapOf<String, MutableList<ToolStoreInterruptedOp>>()
        val lines = output.lines()
        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx]
            if (line.startsWith("INTERRUPTED_START=")) {
                val opId = line.substringAfter("INTERRUPTED_START=").trim()
                idx++
                val jsonSb = StringBuilder()
                while (idx < lines.size && lines[idx] != "INTERRUPTED_END") {
                    jsonSb.appendLine(lines[idx])
                    idx++
                }
                parseInterruptedBlock(opId, jsonSb.toString().trim(), result)
            }
            idx++
        }
        return result.mapValues { (_, ops) -> ops.maxBy { it.startedAt } }
    }

    private fun parseInterruptedBlock(
        opId: String,
        jsonStr: String,
        sink: MutableMap<String, MutableList<ToolStoreInterruptedOp>>,
    ) {
        val parsed = runCatching { LENIENT_JSON.parseToJsonElement(jsonStr).jsonObject }.getOrNull() ?: return
        val grp = parsed["group"]?.jsonPrimitive?.contentOrNull
        val ver = parsed["versionId"]?.jsonPrimitive?.contentOrNull
        val startedAt = parsed["startedAt"]?.jsonPrimitive?.contentOrNull ?: ""
        if (!grp.isNullOrBlank() && !ver.isNullOrBlank()) {
            sink.getOrPut(grp) { mutableListOf() }.add(ToolStoreInterruptedOp(opId, ver, startedAt))
        }
    }

    data class Inspect(val groupDir: ToolPath) : PureToolOperation<ToolStoreGroupInspection> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", inspectScript(groupDir.value))

        override fun parseResult(result: CommandExecutionResult): ToolStoreGroupInspection = parseInspect(result.stdout)
    }

    data class Interrupted(val baseDir: ToolPath) : PureToolOperation<Map<String, ToolStoreInterruptedOp>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", interruptedScript(baseDir.value))

        override fun parseResult(result: CommandExecutionResult): Map<String, ToolStoreInterruptedOp> =
            parseInterrupted(result.stdout)
    }

    data class Check(
        val versionDir: ToolPath,
        val outputs: List<ToolStoreOutputSpec>,
        val supportFiles: List<String> = emptyList(),
        val probe: Boolean = true,
    ) : PureToolOperation<Boolean> {
        private val script: String = checkScript(versionDir.value, outputs, supportFiles, probe)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = CHECK_EXIT_CODES

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class CheckResultFile(val resultFile: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = CHECK_EXIT_CODES

        override fun getArguments(): List<String> = listOf("-c", "[ -f " + shellQuote(resultFile.value) + " ]")

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }
}
