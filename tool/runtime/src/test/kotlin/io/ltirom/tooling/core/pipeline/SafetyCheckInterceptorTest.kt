package io.ltirom.tooling.core.pipeline

import io.ltirom.tooling.core.ArtifactDirection
import io.ltirom.tooling.core.ArtifactKind
import io.ltirom.tooling.core.ArtifactRequirement
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ExecutionContext
import io.ltirom.tooling.core.ToolCommand
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolResult
import io.ltirom.tooling.core.ToolRisk
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertTrue

class SafetyCheckInterceptorTest {

    private fun signApkCommand(
        args: List<String>,
        artifacts: List<ArtifactRequirement> = emptyList(),
    ): ToolCommand<String> = object : ToolCommand<String> {
        override val toolId = ToolId.SIGNAPK
        override val risk = ToolRisk.HOST_WRITE
        override fun getArguments() = args
        override val artifactRequirements = artifacts
        override fun parseResult(result: CommandExecutionResult) = result.stdout
    }

    @Test
    fun `signapk's own invocation check replaces the generic artifact check`() = runTest {
        val dir = createTempDirectory("signapk_only").toFile()
        try {
            val pub = File(dir, "test.x509.pem").apply { writeText("cert") }
            val pk8 = File(dir, "test.pk8").apply { writeText("key") }
            val input = File(dir, "in.zip").apply { writeText("zip") }
            // The generic check would refuse this missing input; signapk never ran it.
            val missing = ArtifactRequirement(
                "extra",
                ToolPath(File(dir, "missing.bin").path),
                ArtifactKind.FILE,
                ArtifactDirection.INPUT,
            )
            val cmd = signApkCommand(listOf(pub.path, pk8.path, input.path, File(dir, "out.zip").path), listOf(missing))

            cmd.validateInputArtifacts()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `without host artifact checks a missing input reaches the executor`() = runTest {
        val cmd = object : ToolCommand<String> {
            override val toolId = ToolId.AVBTOOL
            override val risk = ToolRisk.READ_ONLY
            override fun getArguments() = listOf("info_image", "--image", "/home/u/ws/boot.img")
            override val artifactRequirements = listOf(
                ArtifactRequirement("image", ToolPath("/home/u/ws/boot.img"), ArtifactKind.FILE, ArtifactDirection.INPUT),
            )
            override fun parseResult(result: CommandExecutionResult) = result.stdout
        }
        val chain = object : ExecutionChain<String> {
            override val command = cmd
            override val context = ExecutionContext()
            override suspend fun proceed(command: ToolCommand<String>, context: ExecutionContext): ToolResult<String> =
                ToolResult.Success("ran", 1L)
        }

        assertTrue(SafetyCheckInterceptor().intercept(chain) is ToolResult.Failure.ValidationFailed)
        assertTrue(SafetyCheckInterceptor(checkHostArtifacts = false).intercept(chain) is ToolResult.Success)
    }

    @Test
    fun `rejects signapk command with missing arguments`() = runTest {
        val interceptor = SafetyCheckInterceptor()
        val cmd = signApkCommand(listOf("-w", "only-one"))
        val chain = object : ExecutionChain<String> {
            override val command = cmd
            override val context = ExecutionContext()
            override suspend fun proceed(command: ToolCommand<String>, context: ExecutionContext): ToolResult<String> =
                ToolResult.Success("ok", 1L)
        }

        val result = interceptor.intercept(chain)
        assertTrue(result is ToolResult.Failure.ValidationFailed)
    }

    @Test
    fun `accepts valid signapk invocation when key and input exist`() = runTest {
        val dir = createTempDirectory("signapk_check").toFile()
        try {
            val pub = File(dir, "test.x509.pem").apply { writeText("cert") }
            val pk8 = File(dir, "test.pk8").apply { writeText("key") }
            val input = File(dir, "in.zip").apply { writeText("zip") }
            val output = File(dir, "out.zip")

            val interceptor = SafetyCheckInterceptor()
            val cmd = signApkCommand(listOf("-w", pub.path, pk8.path, input.path, output.path))
            val chain = object : ExecutionChain<String> {
                override val command = cmd
                override val context = ExecutionContext()
                override suspend fun proceed(command: ToolCommand<String>, context: ExecutionContext): ToolResult<String> =
                    ToolResult.Success("signed", 1L)
            }

            val result = interceptor.intercept(chain)
            assertTrue(result is ToolResult.Success)
        } finally {
            dir.deleteRecursively()
        }
    }
}
