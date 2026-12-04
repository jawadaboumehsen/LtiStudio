/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.common

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.ide.lti.core.domain.ports.AppEnvironment
import org.ide.lti.core.domain.ports.AppEnvironmentPort
import java.awt.Desktop
import java.io.File
import java.util.concurrent.TimeUnit

private const val REVEAL_PROCESS_TIMEOUT_SECONDS = 3L

internal fun buildRevealFileCommand(
    targetPath: String,
    osName: String = System.getProperty("os.name").orEmpty(),
): List<String>? {
    val lower = osName.lowercase()
    return when {
        "win" in lower -> listOf("explorer.exe", "/select,", targetPath)
        "mac" in lower -> listOf("open", "-R", targetPath)
        "nux" in lower || "nix" in lower -> listOf(
            "dbus-send",
            "--session",
            "--dest=org.freedesktop.FileManager1",
            "--type=method_call",
            "/org/freedesktop/FileManager1",
            "org.freedesktop.FileManager1.ShowItems",
            "array:string:${File(targetPath).toURI()}",
            "string:",
        )
        else -> null
    }
}

internal fun isWindowsOs(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
    "win" in osName.lowercase()

/** The JVM's own facts; the packaged app's version is the one jpackage records. */
internal class DesktopAppEnvironment : AppEnvironmentPort {
    override fun environment(): AppEnvironment {
        val data = resolveAppDataDir("").toFile()
        return AppEnvironment(
            version = System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() },
            runtime = "${System.getProperty("java.vendor")} ${System.getProperty("java.runtime.version")}",
            operatingSystem = "${System.getProperty("os.name")} ${System.getProperty("os.version")} " +
                "(${System.getProperty("os.arch")})",
            dataDirectory = data.path,
            logsDirectory = File(data, "logs").path,
        )
    }

    override suspend fun openFolder(path: String): Boolean = withContext(Dispatchers.IO) {
        val folder = File(path)
        // A WSL path is not absolute on Windows: it would make, and open, an empty C:\home\... instead.
        val canOpen = folder.isAbsolute && Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
        canOpen && runCatching { Desktop.getDesktop().open(folder.apply { mkdirs() }) }.isSuccess
    }

    override suspend fun revealFile(path: String): Boolean = withContext(Dispatchers.IO) {
        val target = File(path)
        if (!target.isAbsolute) return@withContext false

        val existingTarget = when {
            target.exists() -> target
            target.parentFile?.exists() == true -> target.parentFile
            else -> return@withContext false
        }
        val normalized = existingTarget.absolutePath
        val command = buildRevealFileCommand(normalized)
        if (command != null) {
            val launched = runCatching {
                val process = ProcessBuilder(command).start()
                if (isWindowsOs()) {
                    // explorer.exe frequently exits with code 1 even when selecting in an existing shell window.
                    true
                } else {
                    process.waitFor(REVEAL_PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS) &&
                        process.exitValue() == 0
                }
            }.getOrDefault(false)
            if (launched) return@withContext true
        }

        val fallbackFolder = if (existingTarget.isDirectory) existingTarget else existingTarget.parentFile
        fallbackFolder != null && openExistingFolder(fallbackFolder)
    }

    private fun openExistingFolder(folder: File): Boolean {
        val canOpen = folder.exists() && folder.isDirectory && Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
        return canOpen && runCatching { Desktop.getDesktop().open(folder) }.isSuccess
    }
}
