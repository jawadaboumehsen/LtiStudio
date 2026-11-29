/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.core.toStep
import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ToolStoreAndHelperOperationsGoldenTest {
    private val base = "/home/user/LtiRomTools"

    @Test
    fun `ToolStore inspect interrupted and check match scripts byte for byte`() {
        val groupDir = ToolPath("$base/bin/avbtool")
        val inspectOp = ToolStore.inspect(groupDir)
        val expectedInspect = """
if [ ! -d '/home/user/LtiRomTools/bin/avbtool' ]; then echo 'ABSENT'; exit 0; fi
curr=${'$'}(readlink '/home/user/LtiRomTools/bin/avbtool'/current 2>/dev/null || echo '')
echo "CURRENT=${'$'}curr"
for d in '/home/user/LtiRomTools/bin/avbtool'/*; do
  if [ -d "${'$'}d" ] && [ ! -L "${'$'}d" ]; then
    b=${'$'}(basename "${'$'}d")
    if [ "${'$'}b" != 'current' ] && [ "${'$'}b" != 'previous' ]; then
      if [ -f "${'$'}d/version.json" ]; then
        echo "VER_START=${'$'}b"
        cat "${'$'}d/version.json"
        echo 'VER_END'
      fi
    fi
  fi
done
        """.trimIndent() + "\n"
        assertEquals(StepCommand("sh", listOf("-c", expectedInspect)), inspectOp.toStep())

        val absent = inspectOp.parseResult(CommandExecutionResult(0, "ABSENT\n", "", 1L))
        assertTrue(absent.absent)
        val present = inspectOp.parseResult(
            CommandExecutionResult(0, "CURRENT=v1\nVER_START=v1\n{\"id\":\"v1\"}\nVER_END\n", "", 1L),
        )
        assertFalse(present.absent)
        assertEquals("v1", present.currentVersion)
        assertEquals(listOf(ToolStoreRawVersion("v1", "{\"id\":\"v1\"}")), present.versions)

        val interruptedOp = ToolStore.interrupted(ToolPath(base))
        val expectedInterrupted = """
if [ -d '/home/user/LtiRomTools/work' ]; then
  for d in '/home/user/LtiRomTools/work'/*; do
    if [ -d "${'$'}d" ] && [ -f "${'$'}d/op.json" ]; then
      opId=${'$'}(basename "${'$'}d")
      if [ ! -f '/home/user/LtiRomTools/results'/"${'$'}opId.json" ]; then
        echo "INTERRUPTED_START=${'$'}opId"
        cat "${'$'}d/op.json"
        echo 'INTERRUPTED_END'
      fi
    fi
  done
fi
        """.trimIndent() + "\n"
        assertEquals(StepCommand("sh", listOf("-c", expectedInterrupted)), interruptedOp.toStep())
        val parsedInterrupted = interruptedOp.parseResult(
            CommandExecutionResult(
                0,
                "INTERRUPTED_START=op1\n" +
                    "{\"group\":\"avbtool\",\"versionId\":\"v1\",\"startedAt\":\"2026-01-01T00:00:00Z\"}\n" +
                    "INTERRUPTED_END\nINTERRUPTED_START=op2\n" +
                    "{\"group\":\"avbtool\",\"versionId\":\"v2\",\"startedAt\":\"2026-02-01T00:00:00Z\"}\n" +
                    "INTERRUPTED_END\n",
                "",
                1L,
            ),
        )
        assertEquals(ToolStoreInterruptedOp("op2", "v2", "2026-02-01T00:00:00Z"), parsedInterrupted["avbtool"])

        val checkOp = ToolStore.check(
            versionDir = ToolPath("$base/bin/avbtool/v1"),
            outputs = listOf(ToolStoreOutputSpec("avbtool", "avbtool", probeArgs = listOf("version"))),
            supportFiles = listOf("lib/helper.py"),
            probe = true,
        )
        val expectedCheck = "[ -s '/home/user/LtiRomTools/bin/avbtool/v1/avbtool' ] && " +
            "[ -x '/home/user/LtiRomTools/bin/avbtool/v1/avbtool' ] && " +
            "[ -e '/home/user/LtiRomTools/bin/avbtool/v1/lib/helper.py' ] && " +
            "{ pids=''; (t=\$(mktemp) || exit 1; timeout 10 " +
            "'/home/user/LtiRomTools/bin/avbtool/v1/avbtool' 'version' " +
            "</dev/null >\"\$t\" 2>&1; rc=\$?; ok=1; case \$rc in 0) head -c 16384 \"\$t\" | grep -Eiq " +
            "'usage|version|help|options|avbtool' && ok=0;; esac; rm -f \"\$t\"; exit \$ok) & " +
            "pids=\"\$pids \$!\"; ok=0; for pid in \$pids; do wait \$pid || ok=1; done; [ \$ok = 0 ]; }"
        assertEquals(listOf("-c", expectedCheck), checkOp.toCheckStep().command.args)

        val resultFileOp = ToolStore.checkResultFile(ToolPath("$base/results/op1.json"))
        assertEquals(
            listOf("-c", "[ -f '/home/user/LtiRomTools/results/op1.json' ]"),
            resultFileOp.toCheckStep().command.args,
        )
        assertTrue(resultFileOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertFalse(resultFileOp.parseResult(CommandExecutionResult(1, "", "", 1L)))
    }

    @Test
    fun `Kernel Package WorkTree Archive and Odin writeMd5 match scripts and parsers`() {
        val kernelOp = Kernel.facts(ToolPath("/ws/work/kernel/boot.img"))
        val kernelParsed = assertNotNull(
            kernelOp.parseResult(CommandExecutionResult(0, "version 6.6.92\nCONFIG_EROFS_FS=y\n", "", 1L)),
        )
        assertEquals("6.6.92", kernelParsed.version)
        assertEquals(mapOf("CONFIG_EROFS_FS" to "y"), kernelParsed.config)

        val pkgSum = Package.checksum(ToolPath("/ws/out/package"), "rom.zip")
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    "cd \"\$1\" && sha256sum \"\$2\" | tee \"\$2.sha256\"",
                    "sh",
                    "/ws/out/package",
                    "rom.zip",
                ),
                "/ws",
            ),
            pkgSum.toStep("/ws"),
        )
        assertEquals("abc123", pkgSum.parseResult(CommandExecutionResult(0, "abc123  rom.zip\n", "", 1L)))

        val mentionsOp = Package.mentions(ToolPath("/ws/work"))
        val mentions = mentionsOp.parseResult(
            CommandExecutionResult(0, "system/etc/permissions/a.xml\tcom.a\nsystem/etc/permissions/b.xml\t!\n", "", 1L),
        )
        assertEquals(PackageMentionEntry(setOf("com.a"), declares = false), mentions["system/etc/permissions/a.xml"])
        assertEquals(PackageMentionEntry(emptySet(), declares = true), mentions["system/etc/permissions/b.xml"])

        val workFpOp = WorkTree.fingerprint(ToolPath("/ws/work"))
        assertEquals("f00d", workFpOp.parseResult(CommandExecutionResult(0, "f00d\n", "", 1L)))

        val decompOp = Archive.decompress(ArchiveStreamTool.XZ, ToolPath("/ws/a.img.xz"), ToolPath("/ws/raw/a.img"))
        assertEquals(
            listOf("-c", "xz -dc \"\$1\" > \"\$2\"", "sh", "/ws/a.img.xz", "/ws/raw/a.img"),
            decompOp.toStep("/ws").args,
        )

        val odinWriteOp = Odin.writeMd5(ToolPath("/ws/out/package"), "AP_rom.tar")
        assertEquals(
            listOf(
                "-c",
                "cd \"\$1\" && cp -f \"\$2\" \"\$2.part\" && md5sum \"\$2\" >> \"\$2.part\" && mv -f \"\$2.part\" \"\$2.md5\"",
                "sh",
                "/ws/out/package",
                "AP_rom.tar",
            ),
            odinWriteOp.toStep("/ws").args,
        )
    }
}
