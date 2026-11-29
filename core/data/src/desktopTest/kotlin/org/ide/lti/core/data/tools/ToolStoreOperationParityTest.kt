/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.tools

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.StreamEvent
import io.ltirom.tooling.core.remote.ToolExecutionRequest
import io.ltirom.tooling.core.remote.ToolExecutionResponse
import io.ltirom.tooling.core.remote.ToolListResult
import io.ltirom.tooling.core.remote.WslServerInfo
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.ToolStore
import io.ltirom.tooling.operations.ToolStoreOutputSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.setup.ToolGroupCatalog
import org.ide.lti.core.domain.setup.ToolGroupId
import org.ide.lti.core.domain.setup.ToolOutputKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Verifies `:tool:command`'s [ToolStore] operations reproduce `KotlinToolStoreAdapter` and
 * `KotlinStoreLayout` store-state scripts byte for byte before P5 migrates `core:data`.
 */
class ToolStoreOperationParityTest {
    private class RecordingTransport : RemoteTransportPort {
        val requests = mutableListOf<ToolExecutionRequest>()

        override suspend fun execute(request: ToolExecutionRequest): ToolExecutionResponse {
            requests += request
            return when {
                request.toolId == "cat" && request.arguments.any { it.contains("op-99.json") } ->
                    ToolExecutionResponse(1, "", "No such file", 1L)
                request.arguments.any { it.contains("settings.json") } -> ToolExecutionResponse(44, "", "", 1L)
                request.arguments.any { it.contains("VER_START") } -> ToolExecutionResponse(0, "ABSENT\n", "", 1L)
                else -> ToolExecutionResponse(0, "", "", 1L)
            }
        }

        override fun stream(request: ToolExecutionRequest): Flow<StreamEvent> = emptyFlow()

        override suspend fun checkHealth(): WslServerInfo? = null

        override suspend fun listTools(): ToolListResult = ToolListResult.Tools(emptyList())

        override suspend fun refreshTools(): ToolListResult = ToolListResult.Tools(emptyList())

        override suspend fun uploadFile(remotePath: String, content: ByteArray): Boolean = true

        override suspend fun downloadFile(remotePath: String): ByteArray? = null

        override suspend fun shutdown(): Boolean = true
    }

    @Test
    fun `ToolStore inspect interrupted and check match KotlinToolStoreAdapter and KotlinStoreLayout scripts`() =
        runTest {
            val transport = RecordingTransport()
            val adapter = KotlinToolStoreAdapter(
                transport = transport,
                serverDirProvider = { "/home/testuser/.ltirom/server/current" },
            )
            adapter.status(ToolGroupCatalog)
            adapter.result("op-99")

            val interruptedReq = transport.requests.first {
                it.toolId == "sh" && it.arguments.getOrNull(1)?.contains("INTERRUPTED_START") == true
            }
            assertEquals(
                ToolStore.interrupted(ToolPath("/home/testuser/LtiRomTools")).toStep().args,
                interruptedReq.arguments,
            )

            val erofsDir = "/home/testuser/LtiRomTools/bin/erofs-utils"
            val inspectReq = transport.requests.first {
                it.toolId == "sh" && it.arguments.getOrNull(1)?.contains(erofsDir) == true
            }
            assertEquals(
                ToolStore.inspect(ToolPath(erofsDir)).toStep().args,
                inspectReq.arguments,
            )

            val checkResultReq = transport.requests.first {
                it.toolId == "sh" && it.arguments.getOrNull(1)?.contains("results/op-99.json") == true
            }
            assertEquals(
                ToolStore.checkResultFile(ToolPath("/home/testuser/LtiRomTools/results/op-99.json"))
                    .toCheckStep().command.args,
                checkResultReq.arguments,
            )

            val erofsGroup = assertNotNull(ToolGroupCatalog.group(ToolGroupId("erofs-utils")))
            val versionDir = "/home/testuser/LtiRomTools/bin/erofs-utils/v1"
            val expectedNoProbe = KotlinStoreLayout.versionCheck(
                versionDir = versionDir,
                outputs = erofsGroup.outputs,
                supportFiles = erofsGroup.allSupportFiles(),
                probe = false,
            )
            val specs = erofsGroup.outputs.map {
                ToolStoreOutputSpec(
                    toolId = it.toolId,
                    file = it.file,
                    isJar = it.kind == ToolOutputKind.JAR,
                    probeArgs = it.probe.args,
                    acceptedExitCodes = it.probe.acceptedExitCodes,
                    probeSignature = it.probe.signature,
                )
            }
            assertEquals(
                expectedNoProbe,
                ToolStore.check(
                    versionDir = ToolPath(versionDir),
                    outputs = specs,
                    supportFiles = erofsGroup.allSupportFiles(),
                    probe = false,
                ).toCheckStep().command.args[1],
            )
            val expectedWithProbe = KotlinStoreLayout.versionCheck(
                versionDir = versionDir,
                outputs = erofsGroup.outputs,
                supportFiles = erofsGroup.allSupportFiles(),
                probe = true,
            )
            assertEquals(
                expectedWithProbe,
                ToolStore.check(
                    versionDir = ToolPath(versionDir),
                    outputs = specs,
                    supportFiles = erofsGroup.allSupportFiles(),
                    probe = true,
                ).toCheckStep().command.args[1],
            )
        }
}
