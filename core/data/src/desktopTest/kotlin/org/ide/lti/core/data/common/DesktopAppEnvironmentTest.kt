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

import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopAppEnvironmentTest {
    @Test
    fun buildRevealFileCommandMatchesPlatformConventions() {
        assertEquals(
            listOf("explorer.exe", "/select,", """C:\Users\dev\my dir\rom.zip"""),
            buildRevealFileCommand("""C:\Users\dev\my dir\rom.zip""", "Windows 11"),
        )
        assertEquals(
            listOf("open", "-R", "/Users/dev/rom.zip"),
            buildRevealFileCommand("/Users/dev/rom.zip", "Mac OS X"),
        )
        val linuxCmd = buildRevealFileCommand("/home/dev/rom.zip", "Linux")
        assertEquals("dbus-send", linuxCmd?.firstOrNull())
    }

    @Test
    fun revealFileRejectsMissingOrRelativePathsWithoutCreatingDirectories() = runTest {
        val env = DesktopAppEnvironment()
        assertFalse(env.revealFile("relative/path/rom.zip"))

        val missingDir = Files.createTempDirectory("lti-reveal-test").toFile()
        missingDir.deleteRecursively()
        val missingFile = File(missingDir, "nonexistent/rom.zip")
        assertFalse(env.revealFile(missingFile.absolutePath))
        assertFalse(missingFile.exists())
        assertFalse(missingFile.parentFile.exists())
    }
}
