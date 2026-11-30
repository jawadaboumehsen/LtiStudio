package io.ltirom.tooling.client

import io.ltirom.tooling.adapters.avbtool.ExtractPublicKeyCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand
import io.ltirom.tooling.adapters.test.ExecuteCommand as TestCommand
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.ExecutionContext
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolExitException
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolOperationExitException
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunCancelResponse
import io.ltirom.tooling.core.remote.RunHandle
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.core.remote.RunStatus
import io.ltirom.tooling.core.remote.RunStatusValue
import io.ltirom.tooling.core.remote.SequencedStreamEvent
import io.ltirom.tooling.core.remote.StartRunRequest
import io.ltirom.tooling.core.remote.StreamEvent
import io.ltirom.tooling.core.remote.ToolExecutionRequest
import io.ltirom.tooling.core.remote.ToolExecutionResponse
import io.ltirom.tooling.core.remote.ToolListResult
import io.ltirom.tooling.core.remote.WslServerInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemoteToolRunAdapterTest {
    private class RecordingTransport(
        private val nextResponse: (ToolExecutionRequest) -> ToolExecutionResponse = {
            ToolExecutionResponse(0, "", "", 1L)
        },
    ) : RemoteTransportPort {
        val executedRequests = mutableListOf<ToolExecutionRequest>()
        val streamedRequests = mutableListOf<ToolExecutionRequest>()
        val startedRuns = mutableListOf<StartRunRequest>()
        var cancelledExecution: Pair<String, String>? = null
        var cancelledRun: Pair<String, String>? = null

        override suspend fun execute(request: ToolExecutionRequest): ToolExecutionResponse {
            executedRequests += request
            return nextResponse(request)
        }

        override fun stream(request: ToolExecutionRequest): Flow<StreamEvent> {
            streamedRequests += request
            return flowOf(StreamEvent.OutputChunk("chunk"), StreamEvent.ExecutionFinished(0, 5L))
        }

        override suspend fun startRun(request: StartRunRequest): RunHandle {
            startedRuns += request
            return RunHandle("run-1", RunStatusValue.RUNNING, 100L)
        }

        override fun attachRun(runId: String, fromSeq: Long): Flow<SequencedStreamEvent> =
            flowOf(SequencedStreamEvent(fromSeq, StreamEvent.ExecutionFinished(0, 5L)))

        override suspend fun getRun(runId: String): RunStatus = RunStatus(
            runId = runId,
            status = RunStatusValue.COMPLETED,
            exitCode = 0,
            startedAtEpochMs = 100L,
            endedAtEpochMs = 110L,
            lastSeq = 1L,
        )

        override suspend fun cancel(executionId: String, signal: String): Boolean {
            cancelledExecution = executionId to signal
            return true
        }

        override suspend fun cancelRun(runId: String, signal: String): RunCancelResponse {
            cancelledRun = runId to signal
            return RunCancelResponse(accepted = true, status = RunStatusValue.CANCELLING)
        }

        override suspend fun checkHealth(): WslServerInfo? = null

        override suspend fun listTools(): ToolListResult = ToolListResult.Tools(emptyList())

        override suspend fun refreshTools(): ToolListResult = ToolListResult.Tools(emptyList())

        override suspend fun uploadFile(remotePath: String, content: ByteArray): Boolean = true

        override suspend fun downloadFile(remotePath: String): ByteArray? = null

        override suspend fun shutdown(): Boolean = true
    }

    private class SampleOp(
        private val exitCodes: Set<Int> = setOf(0),
    ) : PureToolOperation<String> {
        override val toolName: String get() = "sh"
        override val risk: ToolRisk get() = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> get() = exitCodes
        override val pinnedToolArguments: Map<Int, ToolId> get() = mapOf(2 to ToolId.FIND)

        override fun getArguments(): List<String> = listOf("-c", "echo \$1", "find")

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }

    @Test
    fun `execute command parses accepted output and honors executablePath`() = runTest {
        val transport = RecordingTransport {
            ToolExecutionResponse(exitCode = 0, stdout = "ok", stderr = "", durationMs = 2L)
        }
        val adapter = RemoteToolRunAdapter(transport)

        val result = adapter.execute(
            TestCommand(executable = "/bin/tool"),
            CommandRunOptions(workingDirectory = "/work", purpose = RunPurpose.SETUP),
        )
        assertTrue(result)

        adapter.execute(
            ExtractPublicKeyCommand(key = "/k.pem", output = "/k.pub"),
            CommandRunOptions(executablePath = "/home/u/bin/avbtool", purpose = RunPurpose.SETUP),
        )

        assertEquals("test", transport.executedRequests[0].toolId)
        assertEquals(listOf("-x", "/bin/tool"), transport.executedRequests[0].arguments)
        assertEquals(RunPurpose.SETUP, transport.executedRequests[0].purpose)
        assertEquals("/home/u/bin/avbtool", transport.executedRequests[1].toolId)
    }

    @Test
    fun `execute command throws ToolExitException on rejected exit code`() = runTest {
        val transport = RecordingTransport { ToolExecutionResponse(1, "", "denied", 1L) }
        val adapter = RemoteToolRunAdapter(transport)

        assertFailsWith<ToolExitException> {
            adapter.execute(StatCommand(format = "%s", files = listOf("/missing")))
        }
    }

    @Test
    fun `execute operation resolves pinned tools and throws ToolOperationExitException`() = runTest {
        val okTransport = RecordingTransport { ToolExecutionResponse(0, "done\n", "", 3L) }
        val okAdapter = RemoteToolRunAdapter(okTransport)

        val out = okAdapter.execute(
            SampleOp(),
            CommandRunOptions(
                workingDirectory = "/w",
                pinnedTools = mapOf("find" to "/pinned/find"),
            ),
        )
        assertEquals("done", out)
        assertEquals(listOf("-c", "echo \$1", "/pinned/find"), okTransport.executedRequests.single().arguments)

        val failAdapter = RemoteToolRunAdapter(
            RecordingTransport { ToolExecutionResponse(2, "", "boom", 3L) },
        )
        assertFailsWith<ToolOperationExitException> {
            failAdapter.execute(SampleOp())
        }
        val raw = failAdapter.executeRaw(SampleOp())
        assertEquals(2, raw.exitCode)
    }

    @Test
    fun `step runs, streaming, and cancellation delegate through transport`() = runTest {
        val transport = RecordingTransport { ToolExecutionResponse(0, "123", "", 4L) }
        val adapter = RemoteToolRunAdapter(transport)
        val step = StepCommand(toolId = "df", args = listOf("-B1", "/w"), workingDir = "/w", timeoutMs = 5000L)

        val stepRes = adapter.executeStep(step, environment = mapOf("A" to "1"), purpose = RunPurpose.SETUP)
        assertEquals("123", stepRes.stdout)
        assertFalse(transport.executedRequests.single().streamOutput)
        assertEquals(RunPurpose.SETUP, transport.executedRequests.single().purpose)

        val events = adapter.stream(SampleOp()).toList()
        assertEquals(2, events.size)
        assertTrue(transport.streamedRequests.single().streamOutput)

        val handle = adapter.startRun(step, idempotencyKey = "k-1", workspaceLock = "/w")
        assertEquals("run-1", handle.runId)
        assertEquals("/w", transport.startedRuns.single().workspaceLock)

        assertTrue(adapter.cancelExecution("exec-1"))
        assertEquals("exec-1" to "SIGTERM", transport.cancelledExecution)
        assertEquals(true, adapter.cancelRun("run-1")?.accepted)
        assertEquals("run-1" to "SIGTERM", transport.cancelledRun)
        assertEquals(1, adapter.attachRun("run-1", 3L).toList().size)
        assertEquals(RunStatusValue.COMPLETED, adapter.getRun("run-1")?.status)
    }
}
