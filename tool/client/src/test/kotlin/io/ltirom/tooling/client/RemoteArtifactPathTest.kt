package io.ltirom.tooling.client

import io.ltirom.tooling.core.ArtifactDirection
import io.ltirom.tooling.core.ArtifactKind
import io.ltirom.tooling.core.ArtifactRequirement
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ExecutionContext
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.StreamEvent
import io.ltirom.tooling.core.remote.ToolExecutionRequest
import io.ltirom.tooling.core.remote.ToolExecutionResponse
import io.ltirom.tooling.core.remote.ToolListResult
import io.ltirom.tooling.core.remote.WslServerInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A remote command's paths name files inside WSL; the Windows disk must not be asked whether they exist. */
class RemoteArtifactPathTest {

    private class RecordingTransport : RemoteTransportPort {
        val requests = mutableListOf<ToolExecutionRequest>()

        override suspend fun execute(request: ToolExecutionRequest): ToolExecutionResponse {
            requests += request
            return ToolExecutionResponse(exitCode = 0, stdout = "ok", stderr = "", durationMs = 1L)
        }

        override fun stream(request: ToolExecutionRequest): Flow<StreamEvent> {
            requests += request
            return flowOf(StreamEvent.ExecutionFinished(exitCode = 0, durationMs = 1L))
        }

        override suspend fun checkHealth(): WslServerInfo? = null
        override suspend fun listTools(): ToolListResult = ToolListResult.Tools(emptyList())
        override suspend fun refreshTools(): ToolListResult = ToolListResult.Tools(emptyList())
        override suspend fun uploadFile(remotePath: String, content: ByteArray): Boolean = true
        override suspend fun downloadFile(remotePath: String): ByteArray? = null
        override suspend fun shutdown(): Boolean = true
    }

    /** Reads one WSL image and writes another; neither exists on this machine. */
    private val command = object : PureToolCommand<String> {
        override val toolId = ToolId.AVBTOOL
        override val risk = ToolRisk.READ_ONLY
        override fun getArguments() = listOf("info_image", "--image", IMAGE)
        override val artifactRequirements = listOf(
            ArtifactRequirement("image", ToolPath(IMAGE), ArtifactKind.FILE, ArtifactDirection.INPUT),
            ArtifactRequirement("report", ToolPath(REPORT), ArtifactKind.FILE, ArtifactDirection.OUTPUT),
        )
        override fun parseResult(result: CommandExecutionResult) = result.stdout
    }

    @Test
    fun `execute sends a command whose inputs and outputs live only in WSL`() = runTest {
        val transport = RecordingTransport()

        val stdout = RemoteWslToolRepository(transport).execute(command, ExecutionContext())

        assertEquals("ok", stdout)
        assertEquals(listOf("info_image", "--image", IMAGE), transport.requests.single().arguments)
    }

    @Test
    fun `stream sends a command whose inputs live only in WSL`() = runTest {
        val transport = RecordingTransport()

        RemoteWslToolRepository(transport).stream(command, ExecutionContext()).toList()

        assertEquals(listOf("info_image", "--image", IMAGE), transport.requests.single().arguments)
    }

    private companion object {
        const val IMAGE = "/home/u/ws/out/images/boot.img"
        const val REPORT = "/home/u/ws/out/boot.info"
    }
}
