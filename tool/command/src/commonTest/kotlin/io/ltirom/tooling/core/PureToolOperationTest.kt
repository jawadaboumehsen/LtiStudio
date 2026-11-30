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

import io.ltirom.tooling.operations.Avb
import io.ltirom.tooling.operations.F2fs
import io.ltirom.tooling.operations.Kernel
import io.ltirom.tooling.operations.Mounts
import io.ltirom.tooling.operations.ProjectScript
import io.ltirom.tooling.operations.ToolStore
import io.ltirom.tooling.operations.Vintf
import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PureToolOperationTest {
    @Test
    fun `toStep converts PureToolOperation cleanly and enforces exit zero and empty stdin`() {
        val op = object : PureToolOperation<String> {
            override val risk = ToolRisk.READ_ONLY
            override fun getArguments() = listOf("-c", "echo ok", "sh")
            override fun parseResult(result: CommandExecutionResult) = result.stdout.trim()
        }
        assertEquals(
            StepCommand("sh", listOf("-c", "echo ok", "sh"), "/ws", 5_000L, false),
            op.toStep(workingDir = "/ws", timeout = 5_000L, exclusive = false),
        )

        val checkOnly = object : PureToolOperation<Boolean> {
            override val risk = ToolRisk.READ_ONLY
            override val acceptedExitCodes = setOf(0, 1)
            override fun getArguments() = listOf("-c", "[ -f /x ]")
            override fun parseResult(result: CommandExecutionResult) = result.exitCode == 0
        }
        assertFailsWith<IllegalArgumentException> { checkOnly.toStep("/ws") }
        val checkStep = checkOnly.toCheckStep("/ws", timeout = 2_000L, exclusive = true)
        assertEquals(setOf(0, 1), checkStep.acceptedExitCodes)
        assertEquals("sh", checkStep.command.toolId)

        val piped = object : PureToolOperation<Unit> {
            override val risk = ToolRisk.READ_ONLY
            override val stdinMode = StdinMode.PIPE_TEXT
            override val stdinText = "hi"
            override fun getArguments() = listOf("-c", "cat")
            override fun parseResult(result: CommandExecutionResult) = Unit
        }
        assertFailsWith<IllegalArgumentException> { piped.toStep("/ws") }
        assertFailsWith<IllegalArgumentException> { piped.toCheckStep("/ws") }
    }

    @Test
    fun `ToolStore check rejects non-zero toStep while toCheckStep and parser handle 0 and 1`() {
        val checkOp = ToolStore.check(versionDir = ToolPath("/tools/bin/avbtool/v1"), outputs = emptyList())
        assertFailsWith<IllegalArgumentException> { checkOp.toStep() }
        assertEquals(setOf(0, 1), checkOp.toCheckStep().acceptedExitCodes)
        assertTrue(checkOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertFalse(checkOp.parseResult(CommandExecutionResult(1, "", "", 1L)))
    }

    @Test
    fun `toStep puts pinned tool binaries into script arguments`() {
        val pinned = mapOf(
            "avbtool" to "/home/u/LtiRomTools/bin/avbtool/v1/avbtool",
            "unpack_bootimg" to "/home/u/LtiRomTools/bin/boot/v2/unpack_bootimg",
            "mkdtboimg" to "/home/u/LtiRomTools/bin/dtbo/v1/mkdtboimg",
            "checkvintf" to "/home/u/LtiRomTools/bin/vintf/v1/checkvintf",
            "fsck.erofs" to "/home/u/LtiRomTools/bin/erofs/v1/fsck.erofs",
            "dump.f2fs" to "/home/u/LtiRomTools/bin/f2fs/v1/dump.f2fs",
        )

        val avbStep = Avb.eraseFooterIfPresent(ToolPath("/ws/out/images/system.img"))
            .toStep("/ws", pinnedTools = pinned)
        assertEquals(pinned["avbtool"], avbStep.args[3])

        val mountStep = Mounts.table(ToolPath("/ws")).toStep("/ws", pinnedTools = pinned)
        assertEquals(pinned["unpack_bootimg"], mountStep.args[4])
        assertEquals(pinned["mkdtboimg"], mountStep.args[5])

        val kernelStep = Kernel.facts(ToolPath("/ws/work/kernel/boot.img")).toStep("/ws", pinnedTools = pinned)
        assertEquals(pinned["unpack_bootimg"], kernelStep.args[4])

        val vintfStep = Vintf.check(ToolPath("/ws/work"), listOf("system", "vendor"))
            .toStep("/ws", pinnedTools = pinned)
        assertEquals(pinned["checkvintf"], vintfStep.args[4])
        assertEquals(pinned["unpack_bootimg"], vintfStep.args[5])
        assertEquals(pinned["fsck.erofs"], vintfStep.args[6])

        val f2fsStep = F2fs.readback(ToolPath("/ws/out/images/vendor.img"), ToolPath("/ws/out/verify/vendor"))
            .toStep("/ws", pinnedTools = pinned)
        assertEquals("fakeroot", f2fsStep.toolId)
        assertEquals(pinned["dump.f2fs"], f2fsStep.args[4])

        val checkScript = ProjectScript.check(ToolPath("/ws/scripts/debrand.sh"))
        assertEquals(ToolRisk.READ_ONLY, checkScript.risk)
        assertEquals(StepCommand("sh", listOf("-n", "/ws/scripts/debrand.sh"), "/ws"), checkScript.toStep("/ws"))

        val runScript = ProjectScript.run(ToolPath("/ws/scripts/debrand.sh"), listOf("/ws/work", "/ws"))
        assertEquals(ToolRisk.HOST_WRITE, runScript.risk)
        assertEquals(
            StepCommand("sh", listOf("/ws/scripts/debrand.sh", "/ws/work", "/ws"), "/ws/work"),
            runScript.toStep("/ws/work"),
        )
    }
}
