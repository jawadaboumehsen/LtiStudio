package io.ltirom.tooling.codegen.spec

import io.ltirom.tooling.core.DefaultToolResolver
import io.ltirom.tooling.core.ProcessEnvironment
import io.ltirom.tooling.core.ToolBinary
import io.ltirom.tooling.core.ToolId
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class HelpCapturer(
    private val resolver: DefaultToolResolver,
    private val environment: ProcessEnvironment
) {

    data class ResolvedTarget(
        val toolId: ToolId,
        val displayPath: String,
        val sha256: String,
        val localBinary: ToolBinary? = null,
        val wslPath: String? = null
    )

    fun captureAll(outputDir: File, selectedTools: Set<ToolId> = ToolId.entries.toSet()): Map<ToolId, ResolvedTarget> {
        val stagingDir = File(outputDir.parentFile, "${outputDir.name}.staging")
        stagingDir.deleteRecursively()
        stagingDir.mkdirs()
        if (selectedTools.size != ToolId.entries.size) {
            outputDir.copyRecursively(stagingDir, overwrite = true)
            stagingDir.listFiles()
                ?.filter { file -> selectedTools.any { file.name.startsWith("tool_${it.logicalName}") } }
                ?.forEach(File::deleteRecursively)
        }
        val resolvedTargets = linkedMapOf<ToolId, ResolvedTarget>()
        var failure: Exception? = null
        for (toolId in selectedTools) {
            try {
                val target = resolveTarget(toolId)
                resolvedTargets[toolId] = target
                captureTool(toolId, target, stagingDir)
            } catch (e: Exception) {
                println("Skipping help capture for ${toolId.logicalName}: ${e.message}")
                failure = failure ?: e
            }
        }
        if (failure != null) {
            stagingDir.deleteRecursively()
            throw IllegalStateException("Help capture failed; existing fixtures were preserved", failure)
        }

        outputDir.deleteRecursively()
        check(stagingDir.renameTo(outputDir)) {
            "Could not promote staged help captures to ${outputDir.absolutePath}"
        }
        return resolvedTargets
    }

    private fun captureTool(toolId: ToolId, target: ResolvedTarget, outputDir: File) {
        println("Capturing help for tool: ${toolId.logicalName}")

        // 1. Version command (if supported)
        if (supportsVersion(toolId)) {
            val versionText = runCommand(toolId, target, listOf("--version"))
            val normalizedVersion = normalizeOutput(versionText, target.displayPath, toolId.logicalName)
            File(outputDir, "tool_${toolId.logicalName}_version.txt").writeText(normalizedVersion)
        }

        // 2. Help command (recursive for tools with discoverable command trees)
        val visited = mutableSetOf<List<String>>()
        if (toolId == ToolId.GH || toolId == ToolId.AAPT2 ||
            toolId == ToolId.MKDTBOIMG || toolId == ToolId.APKTOOL ||
            toolId == ToolId.ADB || toolId == ToolId.FASTBOOT ||
            toolId == ToolId.AVBTOOL) {
            recursiveCapture(toolId, target, outputDir, emptyList(), visited)
        } else {
            val helpText = runCommand(toolId, target, listOf("--help"))
            val normalizedHelp = normalizeOutput(helpText, target.displayPath, toolId.logicalName)
            File(outputDir, "tool_${toolId.logicalName}_help.txt").writeText(normalizedHelp)
        }
    }

    private fun recursiveCapture(
        toolId: ToolId,
        target: ResolvedTarget,
        outputDir: File,
        subcommands: List<String>,
        visited: MutableSet<List<String>>
    ) {
        if (subcommands.size > 4) return // Depth limit
        if (!visited.add(subcommands)) return

        val helpFlag = if ((toolId == ToolId.MKDTBOIMG || toolId == ToolId.APKTOOL) && subcommands.isNotEmpty()) "-h" else "--help"
        val args = subcommands + helpFlag
        val helpText = runCommand(toolId, target, args)
        val normalizedHelp = normalizeOutput(helpText, target.displayPath, toolId.logicalName)

        val suffix = if (subcommands.isEmpty()) "" else "_" + subcommands.joinToString("_")
        val helpFile = File(outputDir, "tool_${toolId.logicalName}${suffix}_help.txt")
        helpFile.writeText(normalizedHelp)

        val discovered = if ((toolId == ToolId.MKDTBOIMG || toolId == ToolId.APKTOOL || toolId == ToolId.AVBTOOL) && subcommands.isNotEmpty()) {
            emptyList()
        } else {
            discoverSubcommands(normalizedHelp, toolId)
        }
        for (sub in discovered) {
            recursiveCapture(toolId, target, outputDir, subcommands + sub, visited)
        }
    }

    private fun discoverSubcommands(helpText: String, toolId: ToolId): List<String> {
        if (toolId == ToolId.ADB || toolId == ToolId.FASTBOOT) {
            val candidates = if (toolId == ToolId.ADB) {
                setOf("devices", "help", "version", "connect", "disconnect", "pair", "forward", "reverse", "mdns",
                    "push", "pull", "sync", "shell", "emu", "install", "install-multiple", "install-multi-package",
                    "uninstall", "bugreport", "jdwp", "logcat", "disable-verity", "enable-verity", "keygen",
                    "wait-for", "get-state", "get-serialno", "get-devpath", "remount", "reboot", "sideload", "root",
                    "unroot", "usb", "tcpip", "start-server", "kill-server", "reconnect", "attach", "detach")
            } else {
                setOf("update", "flashall", "flash", "devices", "getvar", "reboot", "flashing", "erase", "format",
                    "set_active", "oem", "gsi", "wipe-super", "create-logical-partition", "delete-logical-partition",
                    "resize-logical-partition", "snapshot-update", "fetch", "boot", "flash:raw", "stage", "get_staged")
            }
            return candidates.filter { candidate ->
                val pattern = if (candidate == "wait-for") "^\\s+wait-for\\[" else "^\\s+${Regex.escape(candidate)}(?:\\s|$)"
                Regex(pattern, RegexOption.MULTILINE).containsMatchIn(helpText)
            }
        }
        val subcommands = mutableListOf<String>()
        var inActiveSection = false
        val activeSectionHeaders = setOf(
            "CORE COMMANDS",
            "GITHUB ACTIONS COMMANDS",
            "ADDITIONAL COMMANDS",
            "AVAILABLE COMMANDS",
            "SUBCOMMANDS",
            "SUBCOMMAND"
        )

        for (line in helpText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Check if section header
            if (trimmed.all { it.isUpperCase() || it.isWhitespace() || it == '-' }) {
                inActiveSection = trimmed in activeSectionHeaders
                continue
            }
            if (trimmed.trimEnd(':').uppercase() in activeSectionHeaders) {
                inActiveSection = true
                continue
            }

            // argparse-style help lists commands in a brace group, for example
            // `{create,cfg_create,dump,help}`. Do not treat option groups as commands.
            Regex("""\{([a-z0-9_-]+(?:,[a-z0-9_-]+)+)\}""")
                .find(trimmed)
                ?.groupValues
                ?.get(1)
                ?.split(',')
                ?.filter { !it.startsWith('-') }
                ?.let { subcommands.addAll(it) }

            if (inActiveSection) {
                // Parse both gh's `auth:` format and aapt2's aligned command list.
                val colonMatch = Regex("""^\s*([a-z0-9-]+):\s+""").find(line)
                val alignedMatch = Regex("""^\s{1,}([a-z][a-z0-9_-]*)(?:\s{2,}|$)""").find(line)
                val command = colonMatch?.groupValues?.get(1) ?: alignedMatch?.groupValues?.get(1)
                if (command != null && command !in subcommands) subcommands.add(command)
            }

            // Apktool documents aliases in usage rows rather than a named
            // subcommand section, e.g. `apktool d|decode [options] ...`.
            if (toolId == ToolId.APKTOOL) {
                Regex("^\\s*\\S+\\s+([a-z][a-z0-9-]*(?:\\|[a-z][a-z0-9-]*)?)\\s+(?:\\[|<)")
                    .find(line)
                    ?.groupValues
                    ?.get(1)
                    ?.split('|')
                    ?.filter { it !in subcommands }
                    ?.let { subcommands.addAll(it) }
            }

            if (toolId == ToolId.ADB && trimmed.startsWith("wait-for[")) {
                subcommands.add("wait-for")
            }
        }

        return subcommands
    }

    private fun resolveTarget(toolId: ToolId): ResolvedTarget {
        val local = runCatching { resolver.resolve(toolId) }.getOrNull()
        if (local != null) {
            return ResolvedTarget(
                toolId = toolId,
                displayPath = local.file.absolutePath,
                sha256 = sha256File(local.file),
                localBinary = local,
            )
        }
        val isWindows = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)
        if (isWindows) {
            resolveInWsl(toolId)?.let { return it }
        }
        error("Tool binary not found for '${toolId.logicalName}' in ${resolver} or WSL")
    }

    private fun resolveInWsl(toolId: ToolId): ResolvedTarget? {
        val logicalName = toolId.logicalName
        require(logicalName.matches(Regex("[A-Za-z0-9._-]+"))) { "Unsafe tool name '$logicalName'" }
        val script = listOf(
            "PATH=\"\$HOME/LtiRomTools/bin:/home/lti/LtiRomTools/bin:/usr/sbin:/sbin:\$PATH\"",
            "for p in \"\$HOME\"/LtiRomTools/bin/*/current /home/lti/LtiRomTools/bin/*/current; do",
            "  [ -e \"\$p\" ] && PATH=\"\$p:\$PATH\"",
            "done",
            "w=\$(type -P '$logicalName' 2>/dev/null)",
            "if [ -z \"\$w\" ]; then",
            "  w=\$(find \"\$HOME/LtiRomTools/bin\" /home/lti/LtiRomTools/bin -maxdepth 3 \\( -type f -o -type l \\) -name '$logicalName' 2>/dev/null | head -n 1)",
            "fi",
            "[ -n \"\$w\" ] || exit 1",
            "sha=\$(sha256sum \"\$w\" | awk '{print \$1}')",
            "printf '%s\\t%s\\n' \"\$w\" \"\$sha\"",
        ).joinToString("\n")
        val pb = ProcessBuilder("wsl.exe", "-d", "Ubuntu", "--", "bash", "-s")
        pb.redirectErrorStream(true)
        val proc = pb.start()
        proc.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(script)
            writer.write("\n")
        }
        val finished = proc.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            return null
        }
        val out = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
        if (proc.exitValue() != 0) {
            println("WSL resolve failed for $logicalName (exit=${proc.exitValue()}): $out")
            return null
        }
        val line = out.lines().lastOrNull().orEmpty()
        val parts = line.split('\t', limit = 2)
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) return null
        return ResolvedTarget(
            toolId = toolId,
            displayPath = parts[0],
            sha256 = parts[1],
            wslPath = parts[0],
        )
    }

    private fun runCommand(toolId: ToolId, target: ResolvedTarget, args: List<String>): String {
        val cmd = if (target.localBinary != null) {
            if (target.localBinary.file.name.endsWith(".jar")) {
                listOf("java", "-jar", target.localBinary.file.absolutePath) + args
            } else {
                listOf(target.localBinary.file.absolutePath) + args
            }
        } else {
            val wslExec = requireNotNull(target.wslPath) { "Missing binary path for ${toolId.logicalName}" }
            // POSIX `test --help` outputs nothing; GNU `[` is the companion `test` binary that prints `--help`.
            val execPath = if (toolId.logicalName == "test" && args == listOf("--help")) "/usr/bin/[" else wslExec
            listOf("wsl.exe", "-d", "Ubuntu", "--", "env", "GIT_PAGER=cat", "PAGER=cat", execPath) + args
        }

        val pb = ProcessBuilder(cmd)
        if (target.localBinary != null) {
            environment.applyTo(pb)
        }

        // Merge stdout and stderr for help captures as some tools output help to stderr (e.g. apktool, etc.)
        pb.redirectErrorStream(true)

        val process = pb.start()
        process.outputStream.close()
        val outputFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        val finished = process.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw IllegalStateException("Command timed out: $cmd")
        }

        return outputFuture.get(5, TimeUnit.SECONDS)
    }

    private fun supportsVersion(toolId: ToolId): Boolean {
        return toolId == ToolId.ADB || toolId == ToolId.FASTBOOT || toolId == ToolId.GH
    }

    private fun normalizeOutput(text: String, binaryPath: String, logicalName: String): String {
        val normalizedBinary = binaryPath.replace('\\', '/')
        val parentPath = File(binaryPath).parentFile?.absolutePath
        val unixParent = normalizedBinary.substringBeforeLast('/', "")
        var result = text
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .replace(binaryPath, logicalName)
            .replace(normalizedBinary, logicalName)
        if (!parentPath.isNullOrBlank()) {
            result = result.replace(parentPath, "<tools-bin>")
        }
        if (unixParent.isNotBlank()) {
            result = result.replace(unixParent, "<tools-bin>")
        }
        return result
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .trim()
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var n = input.read(buf)
            while (n != -1) {
                md.update(buf, 0, n)
                n = input.read(buf)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
