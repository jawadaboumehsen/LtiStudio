/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.setup.check

import io.ltirom.tooling.client.wsl.CliExecutionResult
import io.ltirom.tooling.client.wsl.WslCliExecutor
import io.ltirom.tooling.core.ToolPath
import kotlinx.coroutines.test.runTest
import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import io.ltirom.tooling.adapters.adb.ShellCommand as AdbShellCommand
import io.ltirom.tooling.adapters.adb.VersionCommand as AdbVersionCommand
import io.ltirom.tooling.adapters.df.ExecuteCommand as DfCommand
import io.ltirom.tooling.adapters.dpkgquery.ExecuteCommand as DpkgQueryCommand
import io.ltirom.tooling.adapters.fastboot.FlashCommand as FastbootFlashCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.git.LsRemoteCommand as GitLsRemoteCommand
import io.ltirom.tooling.adapters.git.LsTreeCommand as GitLsTreeCommand
import io.ltirom.tooling.adapters.git.RevParseCommand as GitRevParseCommand
import io.ltirom.tooling.adapters.java.ExecuteCommand as JavaCommand
import io.ltirom.tooling.adapters.mke2fs.ExecuteCommand as Mke2fsCommand
import io.ltirom.tooling.adapters.python3.ExecuteCommand as Python3Command
import io.ltirom.tooling.adapters.readlink.ExecuteCommand as ReadlinkCommand
import io.ltirom.tooling.adapters.sevenzz.InfoCommand as SevenZzInfoCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand

class ReadOnlyCommandsTest {

    private class RecordingCli : WslCliExecutor() {
        val executed = mutableListOf<List<String>>()

        override fun execute(
            distro: String,
            command: List<String>,
            timeoutSeconds: Long,
            charset: Charset,
            user: String?,
        ): CliExecutionResult {
            executed.add(command)
            return CliExecutionResult(0, "ok", "")
        }
    }

    @Test
    fun safeReadCommandsPassValidation() = runTest {
        val cli = RecordingCli()
        val runner = ReadOnlyCommands(cli)

        runner.run("Ubuntu", TestCommand(regularFile = "/path/to/file"))
        runner.run("Ubuntu", StatCommand(files = listOf("/path/to/file")))
        runner.run("Ubuntu", ReadlinkCommand(canonicalize = true, files = listOf("/path/to/link")))
        runner.run("Ubuntu", Sha256sumCommand(files = listOf("/path/to/file")))
        runner.run("Ubuntu", DfCommand(posixKilobytes = true, paths = listOf("/path")))

        assertEquals(5, cli.executed.size)
    }

    @Test
    fun allowedFindCommandsPass() = runTest {
        val cli = RecordingCli()
        val runner = ReadOnlyCommands(cli)

        runner.run("Ubuntu", FindCommand(rootPath = "/path", maxdepth = "1", entryType = "f", name = "*.txt"))
        assertEquals(1, cli.executed.size)
    }

    @Test
    fun forbiddenFindOptionsThrow() = runTest {
        val runner = ReadOnlyCommands(RecordingCli())

        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", FindCommand(rootPath = "/path", delete = true))
        }
        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", FindCommand(rootPath = "/path", expression = listOf("-exec", "rm", "{}", ";")))
        }

        val forbidden = listOf(
            listOf("find", "/path", "-exec", "rm", "{}", ";"),
            listOf("find", "/path", "-execdir", "rm", "{}", ";"),
            listOf("find", "/path", "-ok", "rm", "{}", ";"),
            listOf("find", "/path", "-okdir", "rm", "{}", ";"),
            listOf("find", "/path", "-delete"),
            listOf("find", "/path", "-fprint", "/tmp/out"),
            listOf("find", "/path", "-fprintf", "/tmp/out", "%p"),
            listOf("find", "/path", "-fprint0", "/tmp/out"),
            listOf("find", "/path", "-fls", "/tmp/out"),
        )

        for (cmd in forbidden) {
            assertFailsWith<IllegalArgumentException>("Expected $cmd to throw") {
                runner.validate(cmd)
            }
        }
    }

    @Test
    fun dpkgQueryRequiresDashW() = runTest {
        val runner = ReadOnlyCommands(RecordingCli())

        // -W passes
        val cli = RecordingCli()
        ReadOnlyCommands(cli).run(
            "Ubuntu",
            DpkgQueryCommand(show = true, showFormat = "\${Status}", packages = listOf("cmake")),
        )
        assertEquals(1, cli.executed.size)

        // Without -W throws
        assertFailsWith<IllegalArgumentException> {
            runner.validate(listOf("dpkg-query", "-s", "cmake"))
        }
        assertFailsWith<IllegalArgumentException> {
            runner.validate(listOf("dpkg-query", "-l", "cmake"))
        }
    }

    @Test
    fun gitAllowedSubcommandsPass() = runTest {
        val cli = RecordingCli()
        val runner = ReadOnlyCommands(cli)

        runner.run("Ubuntu", GitRevParseCommand(changeDir = "/repo", revs = listOf("HEAD")))
        runner.run("Ubuntu", GitLsTreeCommand(changeDir = "/repo", treeIsh = "HEAD"))
        runner.run("Ubuntu", GitLsRemoteCommand(repoUrl = "https://github.com/foo/bar.git"))
        runner.validate(listOf("git", "-C", "/repo", "remote", "get-url", "origin"))
        runner.validate(listOf("git", "-C", "/repo", "status", "--porcelain"))

        assertEquals(3, cli.executed.size)
    }

    @Test
    fun gitForbiddenSubcommandsAndFlagsThrow() = runTest {
        val runner = ReadOnlyCommands(RecordingCli())

        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", GitRevParseCommand(config = listOf("core.editor=echo"), revs = listOf("HEAD")))
        }

        val forbidden = listOf(
            listOf("git", "-c", "core.editor=echo", "status"),
            listOf("git", "--config-env", "foo=bar", "status"),
            listOf("git", "fetch"),
            listOf("git", "-C", "/repo", "push"),
            listOf("git", "-C", "/repo", "commit", "-m", "msg"),
            listOf("git", "-C", "/repo", "checkout", "main"),
            listOf("git", "-C", "/repo", "reset", "--hard"),
            listOf("git", "-C", "/repo", "clean", "-fdx"),
        )

        for (cmd in forbidden) {
            assertFailsWith<IllegalArgumentException>("Expected $cmd to throw") {
                runner.validate(cmd)
            }
        }
    }

    @Test
    fun catalogProbesWithExactArgsPass() = runTest {
        val cli = RecordingCli()
        val runner = ReadOnlyCommands(cli)

        runner.run("Ubuntu", AdbVersionCommand(), binaryPath = "/bin/adb")
        runner.run("Ubuntu", Mke2fsCommand(positionalArgs = listOf("-V")), binaryPath = "/bin/mke2fs")
        runner.run("Ubuntu", SevenZzInfoCommand(), binaryPath = "/bin/7zz")
        runner.validate(listOf("/bin/fastboot", "--version"))

        assertEquals(3, cli.executed.size)
    }

    @Test
    fun probesWithNonCatalogArgsThrow() = runTest {
        val runner = ReadOnlyCommands(RecordingCli())

        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", AdbShellCommand(command = listOf("rm", "-rf", "/")), binaryPath = "/bin/adb")
        }
        assertFailsWith<IllegalArgumentException> {
            runner.run(
                "Ubuntu",
                FastbootFlashCommand(imagePath = ToolPath("boot.img"), partition = "boot"),
                binaryPath = "/bin/fastboot",
            )
        }
    }

    @Test
    fun fixedFormCommandsPassAndDeviationsThrow() = runTest {
        val cli = RecordingCli()
        val runner = ReadOnlyCommands(cli)

        runner.run("Ubuntu", JavaCommand(appArgs = listOf("-version")))
        runner.run("Ubuntu", Python3Command(command = "import sys; print(sys.version)"))

        assertEquals(2, cli.executed.size)

        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", JavaCommand(jar = "malicious.jar"))
        }
        assertFailsWith<IllegalArgumentException> {
            runner.run("Ubuntu", Python3Command(module = "http.server"))
        }
    }
}
