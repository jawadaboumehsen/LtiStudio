/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength", "TooManyFunctions")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.operations.ToolStore.shellQuote
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MISSING_FILE_EXIT = 44
private val BOOL_CHECK_EXITS = setOf(0, 1)
private val CONTAINMENT_EXITS = setOf(0, 1, 2)
private val REMOVE_EXITS = setOf(0, 2, 3)
private val READ_OR_MISSING_EXITS = setOf(0, MISSING_FILE_EXIT)

/** Result of [ToolStoreOps.initWorkspace]. */
data class ToolStoreInitOutput(val deletedPaths: List<String>, val legacyBinMovedTo: String?)

/** Parameters for [ToolStoreOps.prepWorkspace]. */
data class ToolStorePrepSpec(
    val baseDir: ToolPath,
    val group: String,
    val opId: String,
    val workDir: ToolPath,
    val srcDir: ToolPath,
    val outDir: ToolPath,
    val opJsonPayload: String,
)

/** Parameters for [ToolStoreOps.switchVersion]. */
data class ToolStoreSwitchSpec(
    val targetVerDir: ToolPath,
    val groupDir: ToolPath,
    val versionId: String,
    val outputs: List<ToolStoreOutputSpec>,
    val supportFiles: List<String>,
    val hasGroupDef: Boolean,
    val toolsDDir: String = "~/.ltirom/tools.d",
)

/** Parameters for [ToolStoreOps.prepareGitWorktree]. */
data class ToolStoreGitWorktreeSpec(
    val baseDir: ToolPath,
    val mirrorDir: ToolPath,
    val submoduleCacheDir: ToolPath,
    val repoUrl: String,
    val commit: String,
    val srcDir: ToolPath,
    val submodules: Map<String, String> = emptyMap(),
)

/** Typed lifecycle, persistence, git-mirror, and symlink-switching operations for `LtiRomTools`. */
object ToolStoreOps {
    fun initWorkspace(
        baseDir: ToolPath,
        groupIds: List<String>,
        legacyOutputNames: List<String>,
    ): PureToolOperation<ToolStoreInitOutput> = InitWorkspace(baseDir, groupIds, legacyOutputNames)

    fun prepWorkspace(spec: ToolStorePrepSpec): PureToolOperation<Unit> = PrepWorkspace(spec)

    fun writeVersionMetadata(outDir: ToolPath, versionJson: String): PureToolOperation<Unit> =
        WriteVersionMetadata(outDir, versionJson)

    fun writeResultFile(baseDir: ToolPath, opId: String, jsonPayload: String): PureToolOperation<Unit> =
        WriteResultFile(baseDir, opId, jsonPayload)

    fun readFileOrMissing(path: ToolPath): PureToolOperation<String?> = ReadFileOrMissing(path)

    fun writeBase64Atomic(
        baseDir: ToolPath,
        tmpPrefix: ToolPath,
        targetFile: ToolPath,
        base64Content: String,
    ): PureToolOperation<Unit> = WriteBase64Atomic(baseDir, tmpPrefix, targetFile, base64Content)

    fun checkContainment(targetDir: ToolPath, groupDir: ToolPath): PureToolOperation<Boolean> =
        CheckContainment(targetDir, groupDir)

    fun publish(
        groupDir: ToolPath,
        targetDir: ToolPath,
        outDir: ToolPath,
        workDir: ToolPath? = null,
    ): PureToolOperation<Unit> = Publish(groupDir, targetDir, outDir, workDir)

    fun switchVersion(spec: ToolStoreSwitchSpec): PureToolOperation<Unit> = SwitchVersion(spec)

    fun removeVersion(groupDir: ToolPath, targetDir: ToolPath, versionId: String): PureToolOperation<Boolean> =
        RemoveVersion(groupDir, targetDir, versionId)

    fun checkPackageInstalled(pkg: String): PureToolOperation<Boolean> = CheckPackageInstalled(pkg)

    fun mirrorGitRepo(
        baseDir: ToolPath,
        mirrorDir: ToolPath,
        repoUrl: String,
        lenientFetch: Boolean,
    ): PureToolOperation<Unit> = MirrorGitRepo(baseDir, mirrorDir, repoUrl, lenientFetch)

    fun prepareGitWorktree(spec: ToolStoreGitWorktreeSpec): PureToolOperation<Unit> = PrepareGitWorktree(spec)

    fun gitLsTreePathExists(mirrorDir: ToolPath, commit: String, path: String): PureToolOperation<Boolean> =
        GitLsTreePathExists(mirrorDir, commit, path)

    internal fun initScript(baseDir: String, groupIds: List<String>, legacyOutputNames: List<String>): String =
        buildString {
            val qBase = shellQuote(baseDir)
            appendLine("set -e")
            appendLine("mkdir -p $qBase/src $qBase/work $qBase/results")
            appendLine("for old in $qBase/bin.old-*; do")
            appendLine("  if [ -e \"\$old\" ] || [ -L \"\$old\" ]; then")
            appendLine("    rm -rf \"\$old\"")
            appendLine("    echo \"DELETED=\$old\"")
            appendLine("  fi")
            appendLine("done")
            appendLine("mkdir -p $qBase/bin")
            for (groupId in groupIds) {
                appendLine(
                    "rm -rf $qBase/src/${shellQuote(groupId)} $qBase/src/${shellQuote("$groupId-modules")}",
                )
            }
            for (legacyName in legacyOutputNames) {
                val qName = shellQuote(legacyName)
                appendLine("if [ -f $qBase/bin/$qName ] || [ -L $qBase/bin/$qName ]; then")
                appendLine("  rm -f $qBase/bin/$qName")
                appendLine("  echo \"DELETED=$baseDir/bin/$legacyName\"")
                appendLine("fi")
            }
        }

    internal fun mirrorScript(baseDir: String, mirrorDir: String, repoUrl: String, lenientFetch: Boolean): String {
        val qMirror = shellQuote(mirrorDir)
        val qRepo = shellQuote(repoUrl)
        val refspecs = "'+refs/heads/*:refs/heads/*' '+refs/tags/*:refs/tags/*'"
        return buildString {
            appendLine("set -e")
            appendLine("export GIT_HTTP_LOW_SPEED_LIMIT=1000 GIT_HTTP_LOW_SPEED_TIME=120")
            appendLine("mkdir -p " + shellQuote("$baseDir/src"))
            appendLine("if [ ! -d $qMirror ]; then")
            appendLine("  git clone --mirror --filter=blob:none $qRepo $qMirror")
            appendLine("fi")
            appendLine("git --git-dir=$qMirror remote set-url origin $qRepo")
            appendLine(
                "git --git-dir=$qMirror fetch origin $refspecs" + if (lenientFetch) " 2>/dev/null || true" else "",
            )
        }
    }

    internal fun gitPrepScript(spec: ToolStoreGitWorktreeSpec): String {
        val qMirror = shellQuote(spec.mirrorDir.value)
        val qCommit = shellQuote(spec.commit)
        val qSrcDir = shellQuote(spec.srcDir.value)
        return buildString {
            append(mirrorScript(spec.baseDir.value, spec.mirrorDir.value, spec.repoUrl, lenientFetch = true))
            appendLine("rm -rf $qSrcDir")
            appendLine("git --git-dir=$qMirror worktree prune")
            appendLine("git --git-dir=$qMirror -c advice.detachedHead=false worktree add --detach $qSrcDir $qCommit")
            appendLine("cd $qSrcDir")
            appendLine("if [ -f .gitmodules ]; then")
            appendLine("  cache=" + shellQuote(spec.submoduleCacheDir.value))
            appendLine("  mods=\"\$(git rev-parse --absolute-git-dir)/modules\"")
            appendLine(
                "  git config -f .gitmodules --get-regexp '^submodule\\..*\\.path\$' | while read -r key path; do",
            )
            appendLine("    name=\${key#submodule.}; name=\${name%.path}")
            appendLine("    if [ -d \"\$cache/\$name\" ] && [ ! -d \"\$mods/\$name\" ]; then")
            appendLine("      mkdir -p \"\$(dirname \"\$mods/\$name\")\"; cp -a \"\$cache/\$name\" \"\$mods/\$name\"")
            appendLine("    fi")
            appendLine("    git submodule init -- \"\$path\"")
            appendLine("    git submodule sync -- \"\$path\"")
            appendLine("    git submodule update --depth 1 -- \"\$path\"")
            appendLine("    mkdir -p \"\$(dirname \"\$cache/\$name\")\"; rm -rf \"\$cache/\$name.tmp\"")
            appendLine("    cp -a \"\$mods/\$name\" \"\$cache/\$name.tmp\"; rm -rf \"\$cache/\$name\"")
            appendLine("    mv \"\$cache/\$name.tmp\" \"\$cache/\$name\"")
            appendLine("  done")
            appendLine("  git submodule sync --recursive")
            appendLine("  git submodule update --init --recursive --depth 1")
            appendLine("fi")
            for ((subPath, expectedSha) in spec.submodules) {
                val qSub = shellQuote(subPath)
                val qExpected = shellQuote(expectedSha)
                appendLine("if [ ! -d $qSub ]; then")
                appendLine("  echo \"Submodule $subPath was not checked out\" >&2")
                appendLine("  exit 5")
                appendLine("fi")
                appendLine("actualSha=\$(git -C $qSub rev-parse HEAD)")
                appendLine("if [ \"\$actualSha\" != $qExpected ]; then")
                appendLine("  echo \"Submodule $subPath checkout mismatch: expected $qExpected got \$actualSha\" >&2")
                appendLine("  exit 5")
                appendLine("fi")
            }
        }
    }

    internal fun publishScript(groupDir: String, targetDir: String, outDir: String, workDir: String?): String =
        buildString {
            val qGroup = shellQuote(groupDir)
            val qTarget = shellQuote(targetDir)
            val qOut = shellQuote(outDir)
            appendLine("set -e")
            appendLine("mkdir -p $qGroup")
            if (workDir != null) {
                val qOld = shellQuote("$workDir/old")
                val targetTmp = "$targetDir.tmp"
                val qTargetTmp = shellQuote(targetTmp)
                appendLine("ver_name=\$(basename $qTarget)")
                appendLine("is_current=0")
                appendLine("cur_link=\$(readlink $qGroup/current 2>/dev/null || echo '')")
                appendLine(
                    "if [ \"\$cur_link\" = \"\$ver_name\" ] || [ \"\$cur_link\" = $qTarget ] || " +
                        "[ \"\$(realpath $qGroup/current 2>/dev/null)\" = " +
                        "\"\$(realpath $qTarget 2>/dev/null)\" ]; then",
                )
                appendLine("  is_current=1")
                appendLine("fi")
                appendLine(
                    "trap 'status=\$?; if [ \$status -ne 0 ]; then if [ ! -d $qTarget ] && [ -d $qOld ]; then " +
                        "mv -T $qOld $qTarget 2>/dev/null || true; fi; if [ -d $qTarget ] && " +
                        "[ \"\$is_current\" = \"1\" ]; then ln -sfn \"\$ver_name\" $qGroup/current.tmp && " +
                        "mv -T $qGroup/current.tmp $qGroup/current 2>/dev/null || true; fi; fi' EXIT",
                )
                appendLine("mv -T $qOut $qTargetTmp")
                appendLine("if [ \"\$is_current\" = \"1\" ]; then")
                appendLine("  ln -sfn \"\$(basename $qTargetTmp)\" $qGroup/current.tmp")
                appendLine("  mv -T $qGroup/current.tmp $qGroup/current")
                appendLine("fi")
                appendLine("if [ -e $qTarget ] || [ -L $qTarget ]; then")
                appendLine("  mv -T $qTarget $qOld")
                appendLine("fi")
                appendLine("mv -T $qTargetTmp $qTarget")
                appendLine("if [ \"\$is_current\" = \"1\" ]; then")
                appendLine("  ln -sfn \"\$ver_name\" $qGroup/current.tmp")
                appendLine("  mv -T $qGroup/current.tmp $qGroup/current")
                appendLine("fi")
                appendLine("trap - EXIT")
            } else {
                appendLine("if [ -e $qTarget ] || [ -L $qTarget ]; then exit 3; fi")
                appendLine("mv -T -n $qOut $qTarget")
                appendLine("if [ -e $qOut ]; then exit 3; fi")
            }
        }

    internal fun switchScript(spec: ToolStoreSwitchSpec): String = buildString {
        val qTargetVerDir = shellQuote(spec.targetVerDir.value)
        val groupDir = spec.groupDir.value
        val qGroupDir = shellQuote(groupDir)
        val qVersionId = shellQuote(spec.versionId)
        val checkOuts = ToolStore.checkScript(spec.targetVerDir.value, spec.outputs, spec.supportFiles, probe = false)
        val toolsDDir = spec.toolsDDir
        appendLine("set -e")
        appendLine("if [ ! -d $qTargetVerDir ] || [ -L $qTargetVerDir ]; then exit 1; fi")
        appendLine("real=\$(realpath -m $qTargetVerDir 2>/dev/null || echo '')")
        appendLine("case \"\$real\" in")
        appendLine("  $qGroupDir/*) ;;")
        appendLine("  *) exit 3 ;;")
        appendLine("esac")
        appendLine("if ! ($checkOuts); then exit 4; fi")
        appendLine("mkdir -p $toolsDDir")
        if (spec.hasGroupDef) {
            for (out in spec.outputs) {
                val toolPath = "$groupDir/current/${out.file}"
                val manifestJson = buildJsonObject {
                    put("name", out.toolId)
                    put("executable", toolPath)
                    put("owner", "ltirom-tools")
                }.toString()
                val qOutJson = shellQuote(out.toolId + ".json")
                appendLine("cat << 'EOF' > $toolsDDir/$qOutJson.tmp.\$\$")
                appendLine(manifestJson)
                appendLine("EOF")
            }
        }
        appendLine("prev=\$(readlink $qGroupDir/current 2>/dev/null || echo '')")
        appendLine("swapped=")
        appendLine(
            "restore() { status=\$?; if [ \$status -ne 0 ] && [ -n \"\$swapped\" ]; then " +
                "if [ -n \"\$prev\" ]; then ln -sfn \"\$prev\" $qGroupDir/current.tmp && " +
                "mv -T $qGroupDir/current.tmp $qGroupDir/current; else rm -f $qGroupDir/current; fi; fi; " +
                "rm -f $toolsDDir/*.tmp.\$\$ 2>/dev/null; exit \$status; }",
        )
        appendLine("trap restore EXIT")
        appendLine("ln -sfn $qVersionId $qGroupDir/current.tmp")
        appendLine("mv -T $qGroupDir/current.tmp $qGroupDir/current")
        appendLine("swapped=1")
        if (spec.hasGroupDef) {
            for (out in spec.outputs) {
                val qOutJson = shellQuote(out.toolId + ".json")
                appendLine("mv $toolsDDir/$qOutJson.tmp.\$\$ $toolsDDir/$qOutJson")
                appendLine("if [ \"\$HOME/.ltirom/tools.d\" != \"\$(realpath -m $toolsDDir 2>/dev/null)\" ]; then")
                appendLine("  mkdir -p \"\$HOME/.ltirom/tools.d\" 2>/dev/null || true")
                appendLine("  cp $toolsDDir/$qOutJson \$HOME/.ltirom/tools.d/$qOutJson 2>/dev/null || true")
                appendLine("fi")
            }
        }
    }

    internal fun removeScript(groupDir: String, targetDir: String, versionId: String): String = buildString {
        val qGroup = shellQuote(groupDir)
        val qTarget = shellQuote(targetDir)
        val qVersion = shellQuote(versionId)
        appendLine("curr=\$(readlink $qGroup/current 2>/dev/null || echo '')")
        appendLine("if [ \"\$curr\" = $qVersion ]; then exit 2; fi")
        appendLine("if [ -L $qTarget ]; then exit 3; fi")
        appendLine("real=\$(realpath -m $qTarget 2>/dev/null || echo '')")
        appendLine("case \"\$real\" in")
        appendLine("  $qGroup/*)")
        appendLine("    if [ -d $qTarget ]; then")
        appendLine("      rm -rf $qTarget")
        appendLine("    fi")
        appendLine("    ;;")
        appendLine("  *) exit 3 ;;")
        appendLine("esac")
    }

    internal fun containmentScript(targetDir: String, groupDir: String): String = buildString {
        val qTarget = shellQuote(targetDir)
        val qGroup = shellQuote(groupDir)
        appendLine("if [ ! -d $qTarget ] || [ -L $qTarget ]; then exit 1; fi")
        appendLine("real=\$(realpath -m $qTarget 2>/dev/null || echo '')")
        appendLine("case \"\$real\" in $qGroup/*) ;; *) exit 2 ;; esac")
    }

    internal fun prepWorkspaceScript(spec: ToolStorePrepSpec): String = buildString {
        val qWork = shellQuote("${spec.baseDir.value}/work")
        val qOpId = shellQuote(spec.opId)
        val qGroup = shellQuote(spec.group)
        val qWorkDir = shellQuote(spec.workDir.value)
        val qSrcDir = shellQuote(spec.srcDir.value)
        val qOutDir = shellQuote(spec.outDir.value)
        appendLine("set -e")
        appendLine("if [ -d $qWork ]; then")
        appendLine("  for d in $qWork/*; do")
        appendLine("    if [ -d \"\$d\" ] && [ \"\$(basename \"\$d\")\" != $qOpId ]; then")
        appendLine("      if [ -f \"\$d/op.json\" ]; then")
        appendLine(
            "        grp=\$(grep -o '\"group\":\"[^\"]*\"' \"\$d/op.json\" 2>/dev/null | cut -d'\"' -f4 || echo '')",
        )
        appendLine("        if [ \"\$grp\" = $qGroup ]; then")
        appendLine("          rm -rf \"\$d\"")
        appendLine("        fi")
        appendLine("      fi")
        appendLine("    fi")
        appendLine("  done")
        appendLine("fi")
        appendLine("rm -rf $qWorkDir")
        appendLine("mkdir -p $qWorkDir $qSrcDir $qOutDir")
        appendLine("cat << 'EOF' > " + shellQuote("${spec.workDir.value}/op.json.tmp"))
        appendLine(spec.opJsonPayload)
        appendLine("EOF")
        appendLine(
            "mv " + shellQuote("${spec.workDir.value}/op.json.tmp") + " " + shellQuote("${spec.workDir.value}/op.json"),
        )
    }

    internal fun packageCheckScript(pkg: String): String {
        val q = shellQuote(pkg)
        return "command -v $q >/dev/null 2>&1 || " +
            "dpkg-query -W -f='\${Status}' $q 2>/dev/null | grep -Eq ' ok installed\$'"
    }

    data class InitWorkspace(val baseDir: ToolPath, val groupIds: List<String>, val legacyOutputNames: List<String>) :
        PureToolOperation<ToolStoreInitOutput> {
        private val script: String = initScript(baseDir.value, groupIds, legacyOutputNames)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): ToolStoreInitOutput {
            val lines = result.stdout.lines()
            val deleted = lines.filter { it.startsWith("DELETED=") }
                .map { it.substringAfter("DELETED=").trim() }
                .filter { it.isNotBlank() }
            val moved = lines.firstOrNull { it.startsWith("LEGACY_MOVED=") }
                ?.substringAfter("LEGACY_MOVED=")
                ?.trim()
                ?.ifBlank { null }
            return ToolStoreInitOutput(deletedPaths = deleted, legacyBinMovedTo = moved)
        }
    }

    data class PrepWorkspace(val spec: ToolStorePrepSpec) : PureToolOperation<Unit> {
        private val script: String = prepWorkspaceScript(spec)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class WriteVersionMetadata(val outDir: ToolPath, val versionJson: String) : PureToolOperation<Unit> {
        private val script: String = buildString {
            appendLine("set -e")
            appendLine("cat << 'EOF' > " + shellQuote("${outDir.value}/version.json.tmp"))
            appendLine(versionJson)
            appendLine("EOF")
            appendLine(
                "mv " + shellQuote("${outDir.value}/version.json.tmp") +
                    " " + shellQuote("${outDir.value}/version.json"),
            )
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class WriteResultFile(val baseDir: ToolPath, val opId: String, val jsonPayload: String) :
        PureToolOperation<Unit> {
        private val script: String = buildString {
            appendLine("set -e")
            appendLine("mkdir -p " + shellQuote("${baseDir.value}/results"))
            val qTmp = shellQuote("${baseDir.value}/results/$opId.json.tmp")
            val qDest = shellQuote("${baseDir.value}/results/$opId.json")
            appendLine("cat << 'EOF' > $qTmp")
            appendLine(jsonPayload)
            appendLine("EOF")
            appendLine("mv $qTmp $qDest")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ReadFileOrMissing(val path: ToolPath) : PureToolOperation<String?> {
        private val qPath: String = shellQuote(path.value)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = READ_OR_MISSING_EXITS

        override fun getArguments(): List<String> = listOf(
            "-c",
            "if [ -f $qPath ]; then cat $qPath; else exit $MISSING_FILE_EXIT; fi",
        )

        override fun parseResult(result: CommandExecutionResult): String? =
            if (result.exitCode == MISSING_FILE_EXIT) null else result.stdout
    }

    data class WriteBase64Atomic(
        val baseDir: ToolPath,
        val tmpPrefix: ToolPath,
        val targetFile: ToolPath,
        val base64Content: String,
    ) : PureToolOperation<Unit> {
        private val script: String = """
mkdir -p ${shellQuote(baseDir.value)} && \
echo '$base64Content' | base64 -d > ${shellQuote(tmpPrefix.value)}${'$'}${'$'} && \
mv -T ${shellQuote(tmpPrefix.value)}${'$'}${'$'} ${shellQuote(targetFile.value)}
        """.trimIndent()

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CheckContainment(val targetDir: ToolPath, val groupDir: ToolPath) : PureToolOperation<Boolean> {
        private val script: String = containmentScript(targetDir.value, groupDir.value)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = CONTAINMENT_EXITS

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class Publish(
        val groupDir: ToolPath,
        val targetDir: ToolPath,
        val outDir: ToolPath,
        val workDir: ToolPath? = null,
    ) : PureToolOperation<Unit> {
        private val script: String = publishScript(groupDir.value, targetDir.value, outDir.value, workDir?.value)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class SwitchVersion(val spec: ToolStoreSwitchSpec) : PureToolOperation<Unit> {
        private val script: String = switchScript(spec)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class RemoveVersion(val groupDir: ToolPath, val targetDir: ToolPath, val versionId: String) :
        PureToolOperation<Boolean> {
        private val script: String = removeScript(groupDir.value, targetDir.value, versionId)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val acceptedExitCodes: Set<Int> = REMOVE_EXITS

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class CheckPackageInstalled(val pkg: String) : PureToolOperation<Boolean> {
        private val script: String = packageCheckScript(pkg)

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_CHECK_EXITS

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class MirrorGitRepo(
        val baseDir: ToolPath,
        val mirrorDir: ToolPath,
        val repoUrl: String,
        val lenientFetch: Boolean,
    ) : PureToolOperation<Unit> {
        private val script: String = mirrorScript(baseDir.value, mirrorDir.value, repoUrl, lenientFetch)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class PrepareGitWorktree(val spec: ToolStoreGitWorktreeSpec) : PureToolOperation<Unit> {
        private val script: String = gitPrepScript(spec)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class GitLsTreePathExists(val mirrorDir: ToolPath, val commit: String, val path: String) :
        PureToolOperation<Boolean> {
        private val script: String =
            "test -n \"\$(git --git-dir=${shellQuote(mirrorDir.value)} " +
                "ls-tree ${shellQuote(commit)} -- ${shellQuote(path)})\""

        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_CHECK_EXITS

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }
}
