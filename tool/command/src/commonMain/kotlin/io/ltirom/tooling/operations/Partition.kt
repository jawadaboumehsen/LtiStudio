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

/** Typed operations for partition comparison, reflink copying, tree edits, and stale companion cleanup. */
object Partition {
    internal const val UNCHANGED_SCRIPT: String = """
        t=${'$'}(mktemp -d); trap 'rm -rf "${'$'}t"' EXIT
        list() {
          cd "${'$'}1" 2>/dev/null || { echo "(cannot read ${'$'}1)"; return; }
          find . -mindepth 1 -printf '%P\t%y\t%s\t%m\t%l\n' || echo "(cannot list ${'$'}1)"
          f=${'$'}(mktemp) && m=${'$'}(mktemp) || { echo "(no temporary file)"; return; }
          find . -type f -print0 > "${'$'}f" || echo "(cannot list ${'$'}1)"
          xargs -0 -r -P8 -n64 md5sum < "${'$'}f" > "${'$'}m" || echo "(cannot read every file of ${'$'}1)"
          sed -E 's#^([0-9a-f]+)  \./(.*)${'$'}#\2\tmd5 \1#' "${'$'}m"
          rm -f "${'$'}f" "${'$'}m"
        }
        (list "$1" | LC_ALL=C sort) > "${'$'}t/a"
        (list "$2" | LC_ALL=C sort) > "${'$'}t/b"
        diff "${'$'}t/a" "${'$'}t/b" | sed -n 's/^[<>] //p' | cut -f1 | LC_ALL=C sort -u | head -n 20
        cmp -s "$3" "$4" || echo "(owners and modes: fs_config)"
        cmp -s "$5" "$6" || echo "(SELinux labels: file_context)"
        exit 0
    """

    internal const val COPY_STOCK_SCRIPT: String = "rm -f \"\$2\" && cp --reflink=auto \"\$1\" \"\$2\""

    internal const val EDIT_TREE_SCRIPT: String = """
        set -e
        p="$1"; s="$1/$2"; n="$3"
        if [ ! -e "${'$'}s" ] && [ ! -L "${'$'}s" ]; then
          echo "TREE_EDIT_MISSING: $2 is no longer in the work tree. Remove this change in Assemble > Image browser." >&2
          exit 3
        fi
        base=$(realpath -m "${'$'}p")
        case "$(realpath -m "$(dirname "${'$'}s")")/" in
          "${'$'}base"/*) ;;
          *) echo "TREE_EDIT_OUTSIDE: a folder on the way to $2 leads out of the partition." >&2; exit 3 ;;
        esac
        if [ -z "${'$'}n" ]; then rm -rf "${'$'}s"; exit 0; fi
        d="$(dirname "${'$'}s")/${'$'}n"
        if [ -e "${'$'}d" ] || [ -L "${'$'}d" ]; then
          echo "TREE_EDIT_TAKEN: ${'$'}n already exists next to $2. Pick another name in Assemble > Image browser." >&2
          exit 3
        fi
        mv -T "${'$'}s" "${'$'}d"
    """

    internal const val STALE_COMPANIONS_SCRIPT: String = """
d=${'$'}(dirname "$1"); b=${'$'}(basename "$1"); n=${'$'}{b%.*}; mode="$2"
act() { if [ "${'$'}mode" = list ]; then printf '%s\n' "${'$'}1"; else rm -rf -- "${'$'}1"; fi; }
if [ -z "${'$'}(find "${'$'}d" -maxdepth 1 -type f \( -name '*.apk' -o -name '*.jar' \) ! -name "${'$'}b" | head -n 1)" ]; then
  [ -e "${'$'}d/oat" ] && act "${'$'}d/oat"
  find "${'$'}d" -maxdepth 1 \( -name '*.prof' -o -name '*.bprof' \) | while IFS= read -r t; do act "${'$'}t"; done
else
  for t in "${'$'}d"/oat/*/"${'$'}n".odex "${'$'}d"/oat/*/"${'$'}n".vdex "${'$'}d"/oat/*/"${'$'}n".art \
    "${'$'}d/${'$'}n.prof" "${'$'}d/${'$'}b.prof" "${'$'}d/${'$'}n.bprof" "${'$'}d/${'$'}b.bprof"; do
    [ -e "${'$'}t" ] && act "${'$'}t"
  done
fi
exit 0"""

    fun unchanged(
        workTree: ToolPath,
        stockTree: ToolPath,
        workFsConfig: ToolPath,
        stockFsConfig: ToolPath,
        workFileContext: ToolPath,
        stockFileContext: ToolPath,
    ): PureToolOperation<List<String>> = Unchanged(
        workTree = workTree,
        stockTree = stockTree,
        workFsConfig = workFsConfig,
        stockFsConfig = stockFsConfig,
        workFileContext = workFileContext,
        stockFileContext = stockFileContext,
    )

    fun copyStock(stockImage: ToolPath, destImage: ToolPath): PureToolOperation<Unit> =
        CopyStock(stockImage = stockImage, destImage = destImage)

    fun editTree(partitionDir: ToolPath, relativePath: String, renameTo: String? = null): PureToolOperation<Unit> =
        EditTree(partitionDir = partitionDir, relativePath = relativePath, renameTo = renameTo)

    fun cleanStaleCompanions(packagePath: ToolPath, remove: Boolean = true): PureToolOperation<List<String>> =
        CleanStaleCompanions(packagePath = packagePath, remove = remove)

    data class Unchanged(
        val workTree: ToolPath,
        val stockTree: ToolPath,
        val workFsConfig: ToolPath,
        val stockFsConfig: ToolPath,
        val workFileContext: ToolPath,
        val stockFileContext: ToolPath,
    ) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf(
            "-c",
            UNCHANGED_SCRIPT,
            "sh",
            workTree.value,
            stockTree.value,
            workFsConfig.value,
            stockFsConfig.value,
            workFileContext.value,
            stockFileContext.value,
        )

        override fun parseResult(result: CommandExecutionResult): List<String> =
            result.stdout.lines().map(String::trim).filter(String::isNotEmpty)
    }

    data class CopyStock(val stockImage: ToolPath, val destImage: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", COPY_STOCK_SCRIPT, "sh", stockImage.value, destImage.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class EditTree(val partitionDir: ToolPath, val relativePath: String, val renameTo: String? = null) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", EDIT_TREE_SCRIPT, "sh", partitionDir.value, relativePath) + listOfNotNull(renameTo)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CleanStaleCompanions(val packagePath: ToolPath, val remove: Boolean = true) :
        PureToolOperation<List<String>> {
        override val risk: ToolRisk = if (remove) ToolRisk.HOST_WRITE else ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf(
            "-c",
            STALE_COMPANIONS_SCRIPT,
            "sh",
            packagePath.value,
            if (remove) "remove" else "list",
        )

        override fun parseResult(result: CommandExecutionResult): List<String> =
            result.stdout.lines().filter(String::isNotBlank)
    }
}
