package io.ltirom.tooling.client

import io.ltirom.tooling.adapters.avbtool.ExtractPublicKeyCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand
import io.ltirom.tooling.client.wsl.CliExecutionResult
import io.ltirom.tooling.client.wsl.WslCliExecutor
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ExecutionContext
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolExitException
import io.ltirom.tooling.core.ToolOperationExitException
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.asToolCommand
import kotlinx.coroutines.test.runTest
import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalWslToolRepositoryTest {
    private class FakeCliExecutor(
        private val responder: (String, List<String>) -> CliExecutionResult = { _, _ ->
            CliExecutionResult(0, "", "")
        },
    ) : WslCliExecutor() {
        val calls = mutableListOf<Pair<String, List<String>>>()

        override fun execute(
            distro: String,
            command: List<String>,
            timeoutSeconds: Long,
            charset: Charset,
            user: String?,
            stdin: String?,
        ): CliExecutionResult {
            calls += distro to command
            return responder(distro, command)
        }
    }

    private object SampleCheckOp : PureToolOperation<String> {
        override val toolName: String get() = "sh"
        override val risk: ToolRisk get() = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", "echo hi")

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }

    @Test
    fun `execute runs typed command and respects acceptedExitCodes and binaryPath`() = runTest {
        val cli = FakeCliExecutor { _, cmd ->
            when {
                cmd.first() == "test" && cmd[2] == "/present" -> CliExecutionResult(0, "", "")
                cmd.first() == "test" -> CliExecutionResult(1, "", "")
                cmd.first().endsWith("/avbtool") -> CliExecutionResult(0, "", "")
                else -> CliExecutionResult(1, "", "err")
            }
        }
        val repo = LocalWslToolRepository(cli = cli, defaultDistro = { "Ubuntu" })

        assertTrue(repo.execute("Ubuntu", TestCommand(exists = "/present")))
        assertFalse(repo.execute("Ubuntu", TestCommand(exists = "/missing")))

        repo.execute(
            distro = "Ubuntu",
            command = ExtractPublicKeyCommand(key = "/k.pem", output = "/k.pub"),
            binaryPath = "/home/u/bin/avbtool",
        )
        assertEquals(
            "Ubuntu" to listOf("/home/u/bin/avbtool", "extract_public_key", "--key", "/k.pem", "--output", "/k.pub"),
            cli.calls.last(),
        )

        val viaRepo = repo.execute(TestCommand(exists = "/present").asToolCommand(), ExecutionContext())
        assertTrue(viaRepo)
    }

    @Test
    fun `execute throws typed exit exceptions when command or operation fails`() = runTest {
        val cli = FakeCliExecutor { _, _ -> CliExecutionResult(2, "", "failed") }
        val repo = LocalWslToolRepository(cli = cli)

        assertFailsWith<ToolExitException> {
            repo.execute("Ubuntu", StatCommand(files = listOf("/bad")))
        }
        assertFailsWith<ToolOperationExitException> {
            repo.execute("Ubuntu", SampleCheckOp)
        }

        val raw = repo.executeRaw("Ubuntu", SampleCheckOp)
        assertEquals(2, raw.exitCode)
        assertEquals("failed", raw.stderr)
    }
}
