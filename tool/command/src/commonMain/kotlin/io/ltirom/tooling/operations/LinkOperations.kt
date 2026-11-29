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

/** Parsed symbolic link inventory of a partition tree produced by [Links.list]. */
data class LinkListingScan(val links: Map<String, String>, val runtimeRoots: Set<String>, val partitions: Set<String>)

/** Typed operations for inspecting symbolic links and verifying link target existence. */
object Links {
    private const val SYSTEM = "system"
    private const val LINK_FIELDS = 4

    internal const val LISTING_SCRIPT: String =
        "r=\"\$1\"; shift; for p in \"\$@\"; do [ -d \"\$r/\$p\" ] || continue; printf 'P\\t%s\\n' \"\$p\"; " +
            "find \"\$r/\$p\" -type l -printf \"L\\t\$p\\t%P\\t%l\\n\"; done; [ -d \"\$r/system\" ] && " +
            "find \"\$r/system\" -mindepth 1 -maxdepth 1 -type d -empty -printf 'E\\t%P\\n'; true"

    internal const val EXISTS_SCRIPT: String =
        "r=\"\$1\"; shift; for p in \"\$@\"; do [ -e \"\$r/\$p\" ] || printf '%s\\n' \"\$p\"; done"

    fun exists(rootDir: ToolPath, paths: List<String>): PureToolOperation<Set<String>> = Exists(rootDir, paths)

    fun list(rootDir: ToolPath, partitions: List<String>): PureToolOperation<LinkListingScan> =
        Listing(rootDir, partitions)

    internal fun parseListing(output: String): LinkListingScan {
        val links = mutableMapOf<String, String>()
        val roots = mutableSetOf<String>()
        val rows = output.lines().map { it.split('\t') }
        val partitions = rows.filter { it.size == 2 && it[0] == "P" }.map { it[1] }.toSet()
        rows.forEach { row ->
            when {
                row.size == LINK_FIELDS && row[0] == "L" -> {
                    val partition = row[1]
                    val path = row[2]
                    val target = row[3]
                    val top = path.substringBefore('/')
                    val hidden = partition == SYSTEM && top != SYSTEM && top in partitions
                    if (!hidden) {
                        val devicePath = if (partition == SYSTEM) "/$path" else "/$partition/$path"
                        links[devicePath] = target
                    }
                }

                row.size == 2 && row[0] == "E" -> roots += row[1]
            }
        }
        return LinkListingScan(links, roots, partitions)
    }

    data class Exists(val rootDir: ToolPath, val paths: List<String>) : PureToolOperation<Set<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", EXISTS_SCRIPT, "sh", rootDir.value) + paths

        override fun parseResult(result: CommandExecutionResult): Set<String> =
            result.stdout.lines().filter(String::isNotBlank).toSet()
    }

    data class Listing(val rootDir: ToolPath, val partitions: List<String>) : PureToolOperation<LinkListingScan> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LISTING_SCRIPT, "sh", rootDir.value) + partitions

        override fun parseResult(result: CommandExecutionResult): LinkListingScan = parseListing(result.stdout)
    }
}
