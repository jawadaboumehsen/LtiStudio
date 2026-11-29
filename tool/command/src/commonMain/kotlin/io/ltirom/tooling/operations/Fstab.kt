/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Typed discovery operations for locating Android fstab files in an assembled `work/` tree. */
object Fstab {
    internal const val FIND_FSTABS: String =
        "cd \"\$1\" && find . -path './*/etc/fstab*' -type f | sed 's#^\\./##' || true"

    internal const val FIND_DATA_FSTABS: String =
        "cd \"\$1\" && grep -rlE '^[^#[:space:]]+[[:space:]]+/data[[:space:]]' --include='fstab*' . " +
            "| sed 's#^\\./##' || true"

    internal const val FIND_VERIFIED_FSTABS: String =
        "cd \"\$1\" && grep -rlE '[[:space:],](avb|avb_keys|verify|verifyatboot)([=,[:space:]]|$)' " +
            "--include='fstab*' . | sed 's#^\\./##' || true"

    fun find(workDir: ToolPath): PureToolOperation<List<String>> = Find(workDir)

    fun findData(workDir: ToolPath): PureToolOperation<List<String>> = FindData(workDir)

    fun findVerified(workDir: ToolPath): PureToolOperation<List<String>> = FindVerified(workDir)

    internal fun parseLines(output: String): List<String> = output.lines().map(String::trim).filter(String::isNotEmpty)

    data class Find(val workDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FIND_FSTABS, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> = parseLines(result.stdout)
    }

    data class FindData(val workDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FIND_DATA_FSTABS, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> = parseLines(result.stdout)
    }

    data class FindVerified(val workDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FIND_VERIFIED_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> = parseLines(result.stdout)
    }

    internal const val FIND_VERIFIED_SCRIPT: String = FIND_VERIFIED_FSTABS
}
