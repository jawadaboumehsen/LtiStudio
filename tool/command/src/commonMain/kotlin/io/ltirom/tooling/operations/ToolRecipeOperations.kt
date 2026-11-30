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
import io.ltirom.tooling.operations.ToolStore.validateRelativePath

/** Typed operations for fetching pinned AOSP tool sources and writing build manifests. */
object Aosp {
    internal const val FETCH_PROJECT_SCRIPT: String = """d="$1"; url="$2"; c="$3"
rm -rf "${'$'}d" && mkdir -p "${'$'}d" && cd "${'$'}d" || exit 1
git init -q && git fetch -q --depth 1 "${'$'}url" "${'$'}c" &&
  git -c advice.detachedHead=false checkout -q FETCH_HEAD || exit 1
[ "${'$'}(git rev-parse HEAD)" = "${'$'}c" ] || { echo "${'$'}url is not at ${'$'}c" >&2; exit 5; }"""

    internal const val WRITE_FILE_SCRIPT: String =
        """mkdir -p "${'$'}(dirname "$1")" && printf '%s' "$2" | base64 -d > "$1""""

    fun fetchProject(projectDir: ToolPath, repoUrl: String, commit: String): PureToolOperation<Unit> =
        FetchProject(projectDir, repoUrl, commit)

    fun writeBase64File(filePath: ToolPath, base64Content: String): PureToolOperation<Unit> =
        WriteBase64File(filePath, base64Content)

    data class FetchProject(val projectDir: ToolPath, val repoUrl: String, val commit: String) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", FETCH_PROJECT_SCRIPT, "sh", projectDir.value, repoUrl, commit)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class WriteBase64File(val filePath: ToolPath, val base64Content: String) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", WRITE_FILE_SCRIPT, "sh", filePath.value, base64Content)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}

/** Parameters for [ToolBuild.copyAndroidToolsOutput]. */
data class AndroidToolsOutputCopySpec(
    val srcDir: ToolPath,
    val buildDir: ToolPath,
    val outDir: ToolPath,
    val outFile: String,
    val candidateNames: List<String>,
)

/** Parameters for [ToolBuild.extractReleaseArchive]. */
data class ReleaseExtractSpec(
    val archivePath: ToolPath,
    val outDir: ToolPath,
    val member: String,
    val fallbackFile: String,
)

/** Typed build-recipe operations used when compiling or unpacking managed tools in `LtiRomTools`. */
object ToolBuild {
    fun cmakeBuild(buildDir: ToolPath): PureToolOperation<Unit> = CmakeBuild(buildDir)

    fun copyAndroidToolsOutput(spec: AndroidToolsOutputCopySpec): PureToolOperation<Unit> = CopyAndroidToolsOutput(spec)

    fun copyAndroidToolsSupportFile(srcDir: ToolPath, outDir: ToolPath, trimmedPath: String): PureToolOperation<Unit> =
        CopyAndroidToolsSupportFile(srcDir, outDir, trimmedPath)

    fun autotoolsBuild(
        autogen: Boolean,
        configureArgs: List<String>,
        makeTargets: List<String>,
    ): PureToolOperation<Unit> = AutotoolsBuild(autogen, configureArgs, makeTargets)

    fun copyBuildOutput(
        searchRoot: ToolPath,
        outDir: ToolPath,
        outFile: String,
        aliasOf: String?,
    ): PureToolOperation<Unit> = CopyBuildOutput(searchRoot, outDir, outFile, aliasOf)

    fun copySupportFileIfExists(srcDir: ToolPath, outDir: ToolPath, relativePath: String): PureToolOperation<Unit> =
        CopySupportFileIfExists(srcDir, outDir, relativePath)

    fun gradleBuild(useWrapper: Boolean, task: String): PureToolOperation<Unit> = GradleBuild(useWrapper, task)

    fun copyGradleOutput(
        srcDir: ToolPath,
        outDir: ToolPath,
        targetJar: String,
        outFile: String,
    ): PureToolOperation<Unit> = CopyGradleOutput(srcDir, outDir, targetJar, outFile)

    fun copyScriptOutput(srcDir: ToolPath, outDir: ToolPath, relativeFile: String): PureToolOperation<Unit> =
        CopyScriptOutput(srcDir, outDir, relativeFile)

    fun downloadReleaseArchive(url: String, archivePath: ToolPath): PureToolOperation<Unit> =
        DownloadReleaseArchive(url, archivePath)

    fun extractReleaseArchive(spec: ReleaseExtractSpec): PureToolOperation<Unit> = ExtractReleaseArchive(spec)

    fun moveReleaseOutput(outDir: ToolPath, member: String, destFile: ToolPath): PureToolOperation<Unit> =
        MoveReleaseOutput(outDir, member, destFile)

    internal fun androidToolsOutputCopyScript(spec: AndroidToolsOutputCopySpec): String {
        validateRelativePath(spec.outFile)
        val qDestination = shellQuote("${spec.outDir.value}/${spec.outFile}")
        return buildString {
            appendLine("file=\"\"")
            appendLine("buildDir=" + shellQuote(spec.buildDir.value))
            appendLine("srcDir=" + shellQuote(spec.srcDir.value))
            for (cand in spec.candidateNames) {
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$buildDir/$cand\" ]; then file=\"\$buildDir/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$buildDir/vendor/$cand\" ]; then " +
                        "file=\"\$buildDir/vendor/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/$cand\" ]; then file=\"\$srcDir/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/avb/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/avb/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/mkbootimg/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/mkbootimg/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/extras/ext4_utils/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/extras/ext4_utils/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/extras/f2fs_utils/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/extras/f2fs_utils/$cand\"; fi",
                )
                appendLine(
                    "if [ -z \"\$file\" ] && [ -f \"\$srcDir/vendor/libufdt/utils/src/$cand\" ]; then " +
                        "file=\"\$srcDir/vendor/libufdt/utils/src/$cand\"; fi",
                )
            }
            appendLine("if [ -z \"\$file\" ]; then")
            for (cand in spec.candidateNames) {
                val qCand = shellQuote(cand)
                appendLine(
                    "  if [ -z \"\$file\" ]; then file=\$(find \"\$buildDir\" -type f -name $qCand " +
                        "2>/dev/null | head -n 1); fi",
                )
            }
            appendLine("fi")
            appendLine("if [ -z \"\$file\" ]; then")
            for (cand in spec.candidateNames) {
                val qCand = shellQuote(cand)
                appendLine(
                    "  if [ -z \"\$file\" ]; then file=\$(find \"\$srcDir\" -maxdepth 8 -type f -name " +
                        "$qCand 2>/dev/null | head -n 1); fi",
                )
            }
            appendLine("fi")
            appendLine("if [ -n \"\$file\" ] && [ -f \"\$file\" ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDestination)\"")
            appendLine("  cp -a \"\$file\" $qDestination")
            appendLine("  chmod 755 $qDestination")
            appendLine("fi")
        }
    }

    internal fun gradleScript(useWrapper: Boolean, task: String): String {
        val cmd = if (useWrapper) "./gradlew" else "gradle"
        return buildString {
            appendLine(
                "jdk=\"\$(dirname \"\$(dirname \"\$(readlink -f \"\$(which javac 2>/dev/null)\" 2>/dev/null)\" " +
                    "2>/dev/null)\" 2>/dev/null)\"",
            )
            appendLine("if [ -z \"\$jdk\" ] || [ ! -d \"\$jdk\" ]; then")
            appendLine("  jdk=\$(find /usr/lib/jvm -maxdepth 1 -name '*openjdk*' -type d 2>/dev/null | head -n 1)")
            appendLine("fi")
            appendLine("if [ -n \"\$jdk\" ] && [ -d \"\$jdk\" ]; then")
            appendLine("  export JAVA_HOME=\"\$jdk\"")
            appendLine("  export PATH=\"\$JAVA_HOME/bin:\$PATH\"")
            appendLine("fi")
            appendLine("$cmd $task --no-daemon")
        }
    }

    data class CmakeBuild(val buildDir: ToolPath) : PureToolOperation<Unit> {
        private val script: String = "cmake --build ${shellQuote(buildDir.value)} -j\$(nproc)"

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyAndroidToolsOutput(val spec: AndroidToolsOutputCopySpec) : PureToolOperation<Unit> {
        private val script: String = androidToolsOutputCopyScript(spec)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyAndroidToolsSupportFile(val srcDir: ToolPath, val outDir: ToolPath, val trimmedPath: String) :
        PureToolOperation<Unit> {
        private val script: String = buildString {
            val qSource = shellQuote("${srcDir.value}/$trimmedPath")
            val qDestination = shellQuote("${outDir.value}/$trimmedPath")
            val qVendorSource = shellQuote("${srcDir.value}/vendor/mkbootimg/$trimmedPath")
            appendLine("if [ -e $qSource ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDestination)\"")
            appendLine("  cp -r $qSource $qDestination")
            appendLine("elif [ -e $qVendorSource ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDestination)\"")
            appendLine("  cp -r $qVendorSource $qDestination")
            appendLine("fi")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class AutotoolsBuild(val autogen: Boolean, val configureArgs: List<String>, val makeTargets: List<String>) :
        PureToolOperation<Unit> {
        private val script: String = run {
            val configure = (listOf("./configure", "CC=clang") + configureArgs).joinToString(" ") { shellQuote(it) }
            val autogenCmd = if (autogen) listOf("./autogen.sh") else emptyList()
            (autogenCmd + configure + makeTargets.map { "make -j\$(nproc) $it".trim() }).joinToString(" && ")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyBuildOutput(
        val searchRoot: ToolPath,
        val outDir: ToolPath,
        val outFile: String,
        val aliasOf: String?,
    ) : PureToolOperation<Unit> {
        private val script: String = buildString {
            validateRelativePath(outFile)
            val qOutFile = shellQuote(outFile)
            val qDestination = shellQuote("${outDir.value}/$outFile")
            appendLine("file=" + shellQuote("${searchRoot.value}/$outFile"))
            appendLine("if [ ! -f \"\$file\" ]; then")
            appendLine("  file=\$(find " + shellQuote(searchRoot.value) + " -type f -name $qOutFile | head -n 1)")
            appendLine("fi")
            if (aliasOf != null) {
                val qAlias = shellQuote(aliasOf)
                appendLine("if [ ! -f \"\$file\" ]; then")
                appendLine("  file=\$(find " + shellQuote(searchRoot.value) + " -type f -name $qAlias | head -n 1)")
                appendLine("fi")
            }
            appendLine("if [ -n \"\$file\" ] && [ -f \"\$file\" ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDestination)\"")
            appendLine("  cp -a \"\$file\" $qDestination")
            appendLine("  chmod 755 $qDestination")
            appendLine("fi")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopySupportFileIfExists(val srcDir: ToolPath, val outDir: ToolPath, val relativePath: String) :
        PureToolOperation<Unit> {
        private val script: String = run {
            validateRelativePath(relativePath)
            val qSource = shellQuote("${srcDir.value}/$relativePath")
            val qDestination = shellQuote("${outDir.value}/$relativePath")
            "if [ -e $qSource ]; then cp -r $qSource $qDestination; fi"
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class GradleBuild(val useWrapper: Boolean, val task: String) : PureToolOperation<Unit> {
        private val script: String = gradleScript(useWrapper, task)

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyGradleOutput(
        val srcDir: ToolPath,
        val outDir: ToolPath,
        val targetJar: String,
        val outFile: String,
    ) : PureToolOperation<Unit> {
        private val script: String = buildString {
            validateRelativePath(outFile)
            val qDestination = shellQuote("${outDir.value}/$outFile")
            appendLine("jar=" + shellQuote(targetJar))
            appendLine("if [ ! -f \"\$jar\" ]; then")
            appendLine(
                "  jar=\$(find " + shellQuote(srcDir.value) +
                    " -path \"*/build/libs/*.jar\" ! -name \"*-sources.jar\" ! -name \"*-javadoc.jar\" " +
                    "2>/dev/null | head -n 1)",
            )
            appendLine("fi")
            appendLine("if [ -n \"\$jar\" ] && [ -f \"\$jar\" ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDestination)\"")
            appendLine("  cp -a \"\$jar\" $qDestination")
            appendLine("fi")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CopyScriptOutput(val srcDir: ToolPath, val outDir: ToolPath, val relativeFile: String) :
        PureToolOperation<Unit> {
        private val script: String = buildString {
            validateRelativePath(relativeFile)
            val qFile = shellQuote(relativeFile)
            appendLine("if [ ! -e '${srcDir.value}/'$qFile ]; then exit 1; fi")
            appendLine("mkdir -p \"\$(dirname '${outDir.value}/'$qFile)\"")
            appendLine("cp -a '${srcDir.value}/'$qFile '${outDir.value}/'$qFile")
            appendLine("chmod 755 '${outDir.value}/'$qFile")
            appendLine("sed -i '1s|^#!/usr/bin/env python\$|#!/usr/bin/env python3|' '${outDir.value}/'$qFile")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class DownloadReleaseArchive(val url: String, val archivePath: ToolPath) : PureToolOperation<Unit> {
        private val script: String = "curl -fsSL --retry 3 ${shellQuote(url)} -o ${shellQuote(archivePath.value)}"

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ExtractReleaseArchive(val spec: ReleaseExtractSpec) : PureToolOperation<Unit> {
        private val script: String = buildString {
            if (spec.member.isNotBlank()) validateRelativePath(spec.member)
            val qArchive = shellQuote(spec.archivePath.value)
            val qOutDir = shellQuote(spec.outDir.value)
            val qMember = shellQuote(spec.member)
            val qFallbackFile = shellQuote(spec.fallbackFile)
            appendLine("if tar -tf $qArchive >/dev/null 2>&1; then")
            appendLine("  tar -xf $qArchive -C $qOutDir $qMember")
            appendLine("elif unzip -t $qArchive >/dev/null 2>&1; then")
            appendLine("  unzip -q -o $qArchive $qMember -d $qOutDir")
            appendLine("else")
            appendLine("  cp -a $qArchive $qOutDir/$qFallbackFile")
            appendLine("fi")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class MoveReleaseOutput(val outDir: ToolPath, val member: String, val destFile: ToolPath) :
        PureToolOperation<Unit> {
        private val script: String = buildString {
            val qOutDir = shellQuote(outDir.value)
            val qMember = shellQuote(member)
            val qDest = shellQuote(destFile.value)
            appendLine("if [ -f $qOutDir/$qMember ] && [ $qOutDir/$qMember != $qDest ]; then")
            appendLine("  mkdir -p \"\$(dirname $qDest)\"")
            appendLine("  mv $qOutDir/$qMember $qDest")
            appendLine("fi")
            appendLine("chmod 755 $qDest")
        }

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
