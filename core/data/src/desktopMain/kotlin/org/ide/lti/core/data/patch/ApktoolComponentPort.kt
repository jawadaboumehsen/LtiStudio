/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.patch

import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.ToolPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.ide.lti.core.domain.plugin.ComponentPatchPort
import org.ide.lti.core.domain.plugin.DecodedComponent
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.runToEnd
import org.ide.lti.core.model.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import io.ltirom.tooling.adapters.apktool.BCommand as ApktoolBCommand
import io.ltirom.tooling.adapters.apktool.DCommand as ApktoolDCommand
import io.ltirom.tooling.adapters.apktool.IfCommandCommand as ApktoolIfCommand
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.signapk.ExecuteCommand as SignapkCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand
import io.ltirom.tooling.adapters.zipalign.AlignCommand as ZipalignCommand

/**
 * Decodes and rebuilds APKs and JARs of the work tree with apktool, in WSL through the build service, as LtiRom's
 * scripts/apktool.sh does: the firmware's framework-*.apk are installed once (tagged with the build's
 * incremental), decode uses `--no-debug-info`, a rebuild keeps the original META-INF, an APK is then signed with
 * the platform key and a JAR zip-aligned, and the component's stale oat/ and *.prof are removed.
 *
 * Paths the adapter passes are the work tree's `\\wsl.localhost\…` paths; [toLinux] maps them. Decoded trees live
 * in `apktool/` of the workspace, outside `work/`, so they never reach an image.
 */
class ApktoolComponentPort(
    private val port: PipelineExecutionPort,
    private val ws: Workspace,
    /** `ro.build.version.incremental` of the firmware: the apktool framework tag. */
    private val frameworkTag: String,
    /** The platform key pair the rebuilt APKs are signed with (`SigningPolicy.platformKeyRef`). */
    private val platformKeyRef: String,
    private val toLinux: (String) -> String,
    private val toWindows: (String) -> Path,
) : ComponentPatchPort {
    private val root = checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }
    private val frameworkDir = "$root/apktool/.framework"
    private var frameworksInstalled = false

    override suspend fun decode(componentAbsPath: String): DecodedComponent? {
        val input = toLinux(componentAbsPath)
        installFrameworks()
        val out = "$root/apktool/${input.substringAfterLast('/')}-${hash(input)}"
        runCmd(RmCommand(recursiveForce = true, endOfOptions = true, paths = listOf(out)))
        runCmd(
            ApktoolDCommand(
                noDebugInfo = true,
                framePath = ToolPath(frameworkDir),
                frameTag = frameworkTag,
                force = true,
                output = ToolPath(out),
                apkFile = ToolPath(input),
            ),
        )
        return DecodedComponent(componentPath = componentAbsPath, decodeRoot = out)
    }

    override suspend fun readMember(decoded: DecodedComponent, relPath: String): String? = withContext(Dispatchers.IO) {
        member(decoded, relPath).takeIf { Files.isRegularFile(it) }?.let { Files.readString(it) }
    }

    override suspend fun writeMember(decoded: DecodedComponent, relPath: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            val file = member(decoded, relPath)
            Files.createDirectories(file.parent)
            Files.writeString(file, content)
            true
        }

    /** One `find` in WSL: walking a decoded framework jar file by file over `\\wsl.localhost` is slow. */
    override suspend fun listMembers(decoded: DecodedComponent, prefix: String): List<String> {
        val dir = decoded.decodeRoot + if (prefix.isEmpty()) "" else "/" + prefix.trim('/')
        val listing = port.runToEnd(ws, FindCommand(rootPath = dir, entryType = "f", printfFormat = "%P\\n"))
        if (listing.exitCode != 0) return emptyList()
        val base = prefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        return listing.stdout.lines().filter { it.isNotBlank() }.map { base + it }
    }

    override suspend fun rebuild(decoded: DecodedComponent, outputAbsPath: String): Boolean {
        val dir = decoded.decodeRoot
        val output = toLinux(outputAbsPath)
        val built = "$dir/dist/rebuilt"
        // apktool drops the original signature block of a JAR otherwise (framework jars keep their META-INF).
        if (port.runToEnd(ws, TestCommand(directory = "$dir/original/META-INF")).exitCode == 0) {
            runCmd(MkdirCommand(parents = true, directories = listOf("$dir/build/apk")))
            runCmd(CpCommand(archive = true, paths = listOf("$dir/original/META-INF", "$dir/build/apk/META-INF")))
        }
        runCmd(ApktoolBCommand(framePath = ToolPath(frameworkDir), output = ToolPath(built), apkDir = ToolPath(dir)))
        if (output.endsWith(".apk")) {
            val key = "$root/$platformKeyRef"
            runCmd(SignapkCommand(positionalArgs = listOf("$key.x509.pem", "$key.pk8", built, output)))
        } else {
            runCmd(
                ZipalignCommand(
                    pageAlign = true,
                    overwrite = true,
                    alignment = 4,
                    infile = ToolPath(built),
                    outfile = ToolPath(output),
                ),
            )
        }
        val parent = output.substringBeforeLast('/')
        runCmd(RmCommand(recursiveForce = true, endOfOptions = true, paths = listOf("$parent/oat")))
        for (pattern in PROFILE_PATTERNS) {
            port.runToEnd(ws, FindCommand(rootPath = parent, maxdepth = "1", name = pattern, delete = true))
        }
        return true
    }

    override suspend fun discard(decoded: DecodedComponent) {
        port.runToEnd(ws, RmCommand(recursiveForce = true, endOfOptions = true, paths = listOf(decoded.decodeRoot)))
    }

    private suspend fun installFrameworks() {
        if (frameworksInstalled) return
        val fw = "$root/work/system/system/framework"
        val apks = port.runToEnd(ws, FindCommand(rootPath = fw, maxdepth = "1", name = "framework-*.apk"))
            .stdout.lines().filter { it.isNotBlank() }.sorted()
        runCmd(MkdirCommand(parents = true, directories = listOf(frameworkDir)))
        apks.forEach {
            runCmd(
                ApktoolIfCommand(
                    framePath = ToolPath(frameworkDir),
                    frameTag = frameworkTag,
                    apkFile = ToolPath(it),
                ),
            )
        }
        frameworksInstalled = true
    }

    private fun member(decoded: DecodedComponent, relPath: String): Path =
        toWindows(decoded.decodeRoot + "/" + relPath.trimStart('/'))

    private suspend fun runCmd(command: PureToolCommand<*>) {
        val result = port.runToEnd(ws, command)
        check(result.exitCode == 0) {
            "${command.toolId.logicalName} ${command.getArguments().firstOrNull().orEmpty()} failed " +
                "(${result.exitCode}): ${result.stderr.lines().lastOrNull { it.isNotBlank() }.orEmpty()}"
        }
    }

    private fun hash(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(4).joinToString("") { "%02x".format(it) }

    private companion object {
        val PROFILE_PATTERNS = listOf("*.prof", "*.bprof")
    }
}
