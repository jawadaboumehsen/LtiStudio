/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.tools

import io.ltirom.tooling.client.RemoteToolRunAdapter
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.RemoteCancellationUnconfirmedException
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.operations.AndroidToolsOutputCopySpec
import io.ltirom.tooling.operations.ReleaseExtractSpec
import io.ltirom.tooling.operations.ToolBuild
import kotlinx.coroutines.CancellationException
import org.ide.lti.core.domain.setup.RecipeConfig
import org.ide.lti.core.domain.setup.ToolOutput
import org.ide.lti.core.domain.tools.ResolvedSource
import org.ide.lti.core.domain.tools.ToolError
import io.ltirom.tooling.adapters.cmake.ExecuteCommand as CmakeCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand

class KotlinRecipeRunner(
    transport: RemoteTransportPort,
    private val commandRunner: RemoteCommandRunner = RemoteCommandRunner(transport),
    private val toolRun: ToolRunPort = RemoteToolRunAdapter(transport),
) {
    @Suppress("CyclomaticComplexMethod")
    suspend fun executeRecipe(
        srcDir: String,
        outDir: String,
        source: ResolvedSource,
        recipe: RecipeConfig,
        outputs: List<ToolOutput>,
        supportFiles: List<String>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ): Result<Unit> = try {
        when (recipe) {
            is RecipeConfig.AndroidTools ->
                runAndroidTools(
                    srcDir,
                    outDir,
                    recipe,
                    outputs,
                    supportFiles,
                    onLog,
                    groupId,
                )

            is RecipeConfig.CMake -> runCmake(srcDir, outDir, recipe, outputs, supportFiles, onLog, groupId)

            // Once its AOSP projects and the app's build files are in place, a plain CMake build of those files.
            is RecipeConfig.AospCMake -> {
                AospSources { op, accepted ->
                    runOp(op, srcDir, onLog, acceptedExitCodes = accepted)
                }.prepare(srcDir, recipe)
                val cmake = RecipeConfig.CMake(sourceSubdir = AospSources.BUNDLED_DIR, revision = recipe.revision)
                runCmake(srcDir, outDir, cmake, outputs, supportFiles, onLog, groupId)
            }

            is RecipeConfig.Autotools -> runAutotools(srcDir, outDir, recipe, outputs, supportFiles, onLog, groupId)

            is RecipeConfig.GradleJar -> runGradleJar(srcDir, outDir, recipe, outputs, onLog, groupId)

            is RecipeConfig.ScriptCopy -> runScriptCopy(srcDir, outDir, recipe, outputs, onLog)

            is RecipeConfig.Release ->
                runRelease(
                    srcDir,
                    outDir,
                    source as ResolvedSource.Release,
                    outputs,
                    onLog,
                    groupId,
                )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RemoteCancellationUnconfirmedException) {
        throw e
    } catch (e: ToolErrorException) {
        val msg = e.toolError.message
        if (isConnectionLostMessage(msg) && e.toolError !is ToolError.ConnectionLost) {
            Result.failure(ToolErrorException(ToolError.ConnectionLost(msg)))
        } else {
            Result.failure(e)
        }
    } catch (e: Exception) {
        val isAdmissionRequired = e is io.ltirom.tooling.client.resilience.CommandAdmissionException
        val isConnLost =
            e is io.ltirom.tooling.core.ToolingException ||
                e is java.net.ConnectException ||
                e is java.nio.channels.ClosedChannelException ||
                e is java.io.IOException ||
                isConnectionLostMessage(e.message)
        val err =
            when {
                isAdmissionRequired -> ToolError.AdmissionRequired(e.message ?: "Command admission is closed")
                isConnLost -> ToolError.ConnectionLost(e.message ?: "Connection lost")
                else -> ToolError.BuildFailed(e.message ?: "Build failed")
            }
        Result.failure(ToolErrorException(err))
    }

    private fun isConnectionLostMessage(msg: String?): Boolean {
        if (msg == null) return false
        return msg.contains("Failed to execute command on remote daemon", ignoreCase = true) ||
            msg.contains("Stream closed without ExecutionFinished", ignoreCase = true) ||
            msg.contains("Stream error on remote daemon", ignoreCase = true) ||
            msg.contains("Connection refused", ignoreCase = true) ||
            msg.contains("Broken pipe", ignoreCase = true) ||
            msg.contains("Connection reset", ignoreCase = true) ||
            msg.contains("Connection lost", ignoreCase = true) ||
            msg.contains("socket closed", ignoreCase = true)
    }

    private suspend fun runCmd(
        command: PureToolCommand<*>,
        workDir: String,
        onLog: suspend (String) -> Unit,
        acceptedExitCodes: Set<Int> = setOf(0),
        env: Map<String, String> = emptyMap(),
    ): Int = executeLogged(
        toolLabel = command.toolId.logicalName,
        args = command.getArguments(),
        acceptedExitCodes = acceptedExitCodes,
        onLog = onLog,
    ) {
        toolRun.executeRaw(
            command,
            CommandRunOptions(
                workingDirectory = workDir,
                environment = env,
                timeoutMs = RECIPE_CMD_TIMEOUT_MS,
                purpose = RunPurpose.SETUP,
            ),
        )
    }

    private suspend fun runOp(
        operation: PureToolOperation<*>,
        workDir: String,
        onLog: suspend (String) -> Unit,
        acceptedExitCodes: Set<Int> = setOf(0),
        env: Map<String, String> = emptyMap(),
    ): Int = executeLogged(
        toolLabel = operation.toolName,
        args = operation.getArguments(),
        acceptedExitCodes = acceptedExitCodes,
        onLog = onLog,
    ) {
        toolRun.executeRaw(
            operation,
            CommandRunOptions(
                workingDirectory = workDir,
                environment = env,
                timeoutMs = RECIPE_CMD_TIMEOUT_MS,
                purpose = RunPurpose.SETUP,
            ),
        )
    }

    @Suppress("ThrowsCount")
    private suspend fun executeLogged(
        toolLabel: String,
        args: List<String>,
        acceptedExitCodes: Set<Int>,
        onLog: suspend (String) -> Unit,
        invoke: suspend () -> io.ltirom.tooling.core.CommandExecutionResult,
    ): Int {
        onLog("Executing: $toolLabel ${args.joinToString(" ")}")
        val res = invoke()
        if (res.stdout.isNotBlank()) onLog(res.stdout)
        if (res.stderr.isNotBlank()) onLog(res.stderr)
        if (res.exitCode !in acceptedExitCodes) {
            val cmdPreview = "$toolLabel ${args.take(3).joinToString(" ")}"
            val errDetail = res.stderr.ifBlank { res.stdout }
            @Suppress("ComplexCondition")
            if (res.exitCode == 127 ||
                errDetail.contains("command not found", ignoreCase = true) ||
                errDetail.contains("$toolLabel: not found", ignoreCase = true) ||
                (errDetail.startsWith("$toolLabel: ") && errDetail.contains("not found", ignoreCase = true))
            ) {
                throw ToolErrorException(ToolError.MissingPackages(listOf(toolLabel)))
            }
            if (isConnectionLostMessage(errDetail)) {
                throw ToolErrorException(ToolError.ConnectionLost(errDetail))
            }
            throw ToolErrorException(
                ToolError.BuildFailed("Command '$cmdPreview' failed with exit ${res.exitCode}: $errDetail"),
            )
        }
        return res.exitCode
    }

    @Suppress("LongMethod")
    private suspend fun runAndroidTools(
        srcDir: String,
        outDir: String,
        recipe: RecipeConfig.AndroidTools,
        outputs: List<ToolOutput>,
        supportFiles: List<String>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ) {
        val buildDir = "$srcDir/build"
        runCmd(MkdirCommand(parents = true, directories = listOf(buildDir)), srcDir, onLog)
        val confCmd = CmakeCommand(
            sourceDir = srcDir,
            buildDir = buildDir,
            defines = listOf(
                "CMAKE_BUILD_TYPE=Release",
                "CMAKE_C_COMPILER=clang",
                "CMAKE_CXX_COMPILER=clang++",
                "ANDROID_TOOLS_USE_BUNDLED_FMT=ON",
                "ANDROID_TOOLS_USE_BUNDLED_LIBUSB=ON",
                "ANDROID_TOOLS_PATCH_VENDOR=${if (recipe.patchVendor) "ON" else "OFF"}",
            ),
            positionalArgs = recipe.cmakeArgs,
        )

        val gitEnv =
            if (recipe.gitIdentity) {
                mapOf(
                    "GIT_COMMITTER_NAME" to "LtiRom Studio",
                    "GIT_COMMITTER_EMAIL" to "studio@ltirom.local",
                    "GIT_AUTHOR_NAME" to "LtiRom Studio",
                    "GIT_AUTHOR_EMAIL" to "studio@ltirom.local",
                )
            } else {
                emptyMap()
            }

        runCmd(confCmd, srcDir, onLog, env = gitEnv)

        var buildExit = 0
        val streamEnv = if (groupId != null) gitEnv + ("LTI_TOOL_GROUP" to groupId) else gitEnv
        commandRunner.stream(
            operation = ToolBuild.cmakeBuild(ToolPath(buildDir)),
            category = CommandCategory.BUILD,
            cwd = srcDir,
            env = streamEnv,
            onFinished = { buildExit = it },
        ).collect { line ->
            onLog(line)
        }
        if (buildExit != 0) {
            throw ToolErrorException(
                ToolError.BuildFailed("cmake --build failed with exit $buildExit"),
            )
        }

        runCmd(MkdirCommand(parents = true, directories = listOf(outDir)), srcDir, onLog)
        for (out in outputs) {
            KotlinStoreLayout.validateRelativePath(out.file)
            val candidateNames =
                buildList {
                    add(out.file)
                    add("${out.file}.py")
                    add("${out.file}.sh")
                    out.aliasOf?.let {
                        add(it)
                        add("$it.py")
                        add("$it.sh")
                    }
                    for (a in out.aliases.keys) {
                        add(a)
                        add("$a.py")
                        add("$a.sh")
                    }
                    for (a in out.aliases.values) {
                        add(a)
                        add("$a.py")
                        add("$a.sh")
                    }
                    if (out.file == "mke2fs") {
                        add("mke2fs.android")
                    }
                }.distinct()

            runOp(
                ToolBuild.copyAndroidToolsOutput(
                    AndroidToolsOutputCopySpec(
                        srcDir = ToolPath(srcDir),
                        buildDir = ToolPath(buildDir),
                        outDir = ToolPath(outDir),
                        outFile = out.file,
                        candidateNames = candidateNames,
                    ),
                ),
                srcDir,
                onLog,
            )
        }

        for (sfile in supportFiles) {
            KotlinStoreLayout.validateRelativePath(sfile)
            val trimmed = sfile.trimEnd('/')
            runOp(
                ToolBuild.copyAndroidToolsSupportFile(ToolPath(srcDir), ToolPath(outDir), trimmed),
                srcDir,
                onLog,
            )
        }
    }

    private suspend fun runCmake(
        srcDir: String,
        outDir: String,
        recipe: RecipeConfig.CMake,
        outputs: List<ToolOutput>,
        supportFiles: List<String>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ) {
        val hasSubdir = !recipe.sourceSubdir.isNullOrBlank() && recipe.sourceSubdir != "."
        val sourcePath = if (hasSubdir) "$srcDir/${recipe.sourceSubdir}" else srcDir
        val buildPath = "$srcDir/${recipe.buildSubdir}"
        runCmd(MkdirCommand(parents = true, directories = listOf(buildPath)), srcDir, onLog)
        val confCmd = CmakeCommand(
            sourceDir = sourcePath,
            buildDir = buildPath,
            defines = listOf(
                "CMAKE_BUILD_TYPE=Release",
                "CMAKE_C_COMPILER=clang",
                "CMAKE_CXX_COMPILER=clang++",
            ),
            positionalArgs = recipe.cmakeArgs,
        )
        runCmd(confCmd, srcDir, onLog)

        var buildExit = 0
        val streamEnv = if (groupId != null) mapOf("LTI_TOOL_GROUP" to groupId) else emptyMap()
        commandRunner.stream(
            operation = ToolBuild.cmakeBuild(ToolPath(buildPath)),
            category = CommandCategory.BUILD,
            cwd = srcDir,
            env = streamEnv,
            onFinished = { buildExit = it },
        ).collect { line ->
            onLog(line)
        }
        if (buildExit != 0) {
            throw ToolErrorException(
                ToolError.BuildFailed("cmake --build failed with exit $buildExit"),
            )
        }

        copyOutputs(buildPath, srcDir, outDir, outputs, supportFiles, onLog)
    }

    /** Each output from [searchRoot] (its path, else the first file of that name) into [outDir], then support files. */
    private suspend fun copyOutputs(
        searchRoot: String,
        srcDir: String,
        outDir: String,
        outputs: List<ToolOutput>,
        supportFiles: List<String>,
        onLog: suspend (String) -> Unit,
    ) {
        runCmd(MkdirCommand(parents = true, directories = listOf(outDir)), srcDir, onLog)
        for (out in outputs) {
            KotlinStoreLayout.validateRelativePath(out.file)
            runOp(
                ToolBuild.copyBuildOutput(
                    searchRoot = ToolPath(searchRoot),
                    outDir = ToolPath(outDir),
                    outFile = out.file,
                    aliasOf = out.aliasOf,
                ),
                srcDir,
                onLog,
            )
        }

        for (sfile in supportFiles) {
            KotlinStoreLayout.validateRelativePath(sfile)
            runOp(
                ToolBuild.copySupportFileIfExists(ToolPath(srcDir), ToolPath(outDir), sfile),
                srcDir,
                onLog,
            )
        }
    }

    private suspend fun runAutotools(
        srcDir: String,
        outDir: String,
        recipe: RecipeConfig.Autotools,
        outputs: List<ToolOutput>,
        supportFiles: List<String>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ) {
        var buildExit = 0
        commandRunner.stream(
            operation = ToolBuild.autotoolsBuild(recipe.autogen, recipe.configureArgs, recipe.make),
            category = CommandCategory.BUILD,
            cwd = srcDir,
            env = if (groupId != null) mapOf("LTI_TOOL_GROUP" to groupId) else emptyMap(),
            onFinished = { buildExit = it },
        ).collect { line -> onLog(line) }
        if (buildExit != 0) {
            throw ToolErrorException(ToolError.BuildFailed("configure/make failed with exit $buildExit"))
        }
        copyOutputs(srcDir, srcDir, outDir, outputs, supportFiles, onLog)
    }

    private suspend fun runGradleJar(
        srcDir: String,
        outDir: String,
        recipe: RecipeConfig.GradleJar,
        outputs: List<ToolOutput>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ) {
        val useWrapper = toolRun.executeRaw(
            TestCommand(executable = "$srcDir/gradlew"),
            CommandRunOptions(workingDirectory = srcDir),
        ).exitCode == 0
        val cmd = if (useWrapper) "./gradlew" else "gradle"
        var gradleExit = 0
        val streamEnv = if (groupId != null) mapOf("LTI_TOOL_GROUP" to groupId) else emptyMap()
        commandRunner.stream(
            operation = ToolBuild.gradleBuild(useWrapper, recipe.task),
            category = CommandCategory.GRADLE,
            cwd = srcDir,
            env = streamEnv,
            onFinished = { gradleExit = it },
        ).collect { line ->
            onLog(line)
        }
        if (gradleExit != 0) {
            throw ToolErrorException(
                ToolError.BuildFailed("$cmd ${recipe.task} failed with exit $gradleExit"),
            )
        }

        runCmd(MkdirCommand(parents = true, directories = listOf(outDir)), srcDir, onLog)
        val targetJar = if (recipe.outputPath.isNotBlank()) "$srcDir/${recipe.outputPath}" else ""
        for (out in outputs) {
            KotlinStoreLayout.validateRelativePath(out.file)
            runOp(
                ToolBuild.copyGradleOutput(
                    srcDir = ToolPath(srcDir),
                    outDir = ToolPath(outDir),
                    targetJar = targetJar,
                    outFile = out.file,
                ),
                srcDir,
                onLog,
            )
        }
    }

    private suspend fun runScriptCopy(
        srcDir: String,
        outDir: String,
        recipe: RecipeConfig.ScriptCopy,
        @Suppress("UnusedParameter") outputs: List<ToolOutput>,
        onLog: suspend (String) -> Unit,
    ) {
        runCmd(MkdirCommand(parents = true, directories = listOf(outDir)), srcDir, onLog)
        for (file in recipe.files) {
            KotlinStoreLayout.validateRelativePath(file)
            runOp(
                ToolBuild.copyScriptOutput(ToolPath(srcDir), ToolPath(outDir), file),
                srcDir,
                onLog,
            )
        }
    }

    @Suppress("ThrowsCount")
    private suspend fun runRelease(
        srcDir: String,
        outDir: String,
        source: ResolvedSource.Release,
        outputs: List<ToolOutput>,
        onLog: suspend (String) -> Unit,
        groupId: String? = null,
    ) {
        val archivePath = "$srcDir/archive.download"
        onLog("Downloading release archive from ${source.url}")
        var curlExit = 0
        val streamEnv = if (groupId != null) mapOf("LTI_TOOL_GROUP" to groupId) else emptyMap()
        commandRunner.stream(
            operation = ToolBuild.downloadReleaseArchive(source.url, ToolPath(archivePath)),
            category = CommandCategory.NETWORK,
            cwd = srcDir,
            env = streamEnv,
            onFinished = { curlExit = it },
        ).collect { line ->
            onLog(line)
        }
        if (curlExit != 0) {
            throw ToolErrorException(
                ToolError.BuildFailed("Download failed from ${source.url} with exit $curlExit"),
            )
        }

        if (source.sha256.isNotBlank()) {
            val shaRes = commandRunner.execute(
                command = Sha256sumCommand(files = listOf(archivePath)),
                category = CommandCategory.SHORT,
                cwd = srcDir,
            ).getOrElse { throw it }
            val actualSha = shaRes.stdout.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            if (shaRes.exitCode != 0 || !actualSha.equals(source.sha256.trim(), ignoreCase = true)) {
                throw ToolErrorException(
                    ToolError.ChecksumMismatch("Release archive SHA-256 mismatch for ${source.url}"),
                )
            }
        }

        commandRunner.execute(MkdirCommand(parents = true, directories = listOf(outDir)), cwd = srcDir)
        val member = source.member
        if (member.isNotBlank()) {
            KotlinStoreLayout.validateRelativePath(member)
        }
        val fallbackFile = outputs.firstOrNull()?.file ?: "tool"
        val extractRes = commandRunner.execute(
            ToolBuild.extractReleaseArchive(
                ReleaseExtractSpec(
                    archivePath = ToolPath(archivePath),
                    outDir = ToolPath(outDir),
                    member = member,
                    fallbackFile = fallbackFile,
                ),
            ),
            cwd = srcDir,
        ).getOrElse { throw it }
        if (extractRes.exitCode != 0) {
            val errDetail = extractRes.stderr.ifBlank { extractRes.stdout }
            val msg = "Extraction failed with exit ${extractRes.exitCode}: $errDetail"
            throw ToolErrorException(ToolError.BuildFailed(msg))
        }

        for (out in outputs) {
            KotlinStoreLayout.validateRelativePath(out.file)
            val dest = "$outDir/${out.file}"
            val moveRes = commandRunner.execute(
                ToolBuild.moveReleaseOutput(ToolPath(outDir), member, ToolPath(dest)),
                cwd = outDir,
            ).getOrElse { throw it }
            if (moveRes.exitCode != 0) {
                val errDetail = moveRes.stderr.ifBlank { moveRes.stdout }
                throw ToolErrorException(ToolError.BuildFailed("Failed to setup output ${out.file}: $errDetail"))
            }
        }
    }

    private companion object {
        const val RECIPE_CMD_TIMEOUT_MS = 600_000L
    }
}
