/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.core

import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PureToolCommandTest {

    @Test
    fun `ToolPath preserves Linux separators without host normalization`() {
        val linuxPath = ToolPath("/home/user/ws/out/images/system.img")
        assertEquals("/home/user/ws/out/images/system.img", linuxPath.value)
        assertEquals("/home/user/ws/out/images/system.img", linuxPath.toString())
    }

    @Test
    fun `toStep maps PureToolCommand into StepCommand preserving arguments and flags`() {
        val cmd = object : PureToolCommand<String> {
            override val toolId = ToolId.AVBTOOL
            override val risk = ToolRisk.HOST_WRITE
            override fun getArguments() = listOf("erase_footer", "--image", "/work/boot.img")
            override fun parseResult(result: CommandExecutionResult) = result.stdout
        }

        val step = cmd.toStep(workingDir = "/work", timeout = 5_000L, exclusive = false)
        assertEquals(
            StepCommand(
                toolId = "avbtool",
                args = listOf("erase_footer", "--image", "/work/boot.img"),
                workingDir = "/work",
                timeoutMs = 5_000L,
                exclusive = false,
            ),
            step,
        )
    }

    @Test
    fun `toStep refuses what a step cannot carry`() {
        fun command(stdin: StdinMode = StdinMode.EMPTY, exitCodes: Set<Int> = setOf(0)) =
            object : PureToolCommand<String> {
                override val toolId = ToolId.AVBTOOL
                override val risk = ToolRisk.READ_ONLY
                override val stdinMode = stdin
                override val stdinText = if (stdin == StdinMode.PIPE_TEXT) "input" else null
                override val acceptedExitCodes = exitCodes
                override fun getArguments() = listOf("version")
                override fun parseResult(result: CommandExecutionResult) = result.stdout
            }

        assertFailsWith<IllegalArgumentException> { command(stdin = StdinMode.PIPE_TEXT).toStep() }
        assertFailsWith<IllegalArgumentException> { command(exitCodes = setOf(0, 1)).toStep() }
        assertEquals("avbtool", command().toStep().toolId)
    }

    @Test
    fun `PureBinaryToolCommand preserves raw bytes when stdoutBytes is supplied`() {
        val binary = byteArrayOf(0x00, 0x7F, 0xFF.toByte(), 0x42)
        val cmd = object : PureBinaryToolCommand<ByteArray> {
            override val toolId = ToolId.ADB
            override val risk = ToolRisk.READ_ONLY
            override fun getArguments() = listOf("exec-out", "screencap")
            override fun parseBinaryResult(stdout: ByteArray, stderr: String): ByteArray = stdout
        }

        val parsed = cmd.parseResult(
            CommandExecutionResult(exitCode = 0, stdout = "", stderr = "", durationMs = 1L, stdoutBytes = binary),
        )
        assertTrue(binary.contentEquals(parsed))
    }

    @Test
    fun `ToolOutputParserRegistry registers standard parsers in commonMain`() {
        val ids = ToolOutputParserRegistry.getRegisteredIds()
        assertTrue("identity" in ids)
        assertTrue("avb-info" in ids)
        assertTrue("lp-metadata" in ids)
    }
}
