package io.ltirom.tooling.core

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PureToolCommandBridgeTest {

    @Test
    fun `File toToolPath preserves absolute path`() {
        val file = File("sample.img")
        assertEquals(ToolPath(file.absolutePath), file.toToolPath())
    }

    @Test
    fun `PureToolCommand asToolCommand delegates arguments and validates ToolPath artifacts`() {
        val dir = createTempDirectory("artifact_bridge").toFile()
        try {
            val missing = File(dir, "missing.img")
            val pure = object : PureToolCommand<String> {
                override val toolId = ToolId.AVBTOOL
                override val risk = ToolRisk.READ_ONLY
                override val artifactRequirements = listOf(
                    ArtifactRequirement(
                        name = "image",
                        path = missing.toToolPath(),
                        kind = ArtifactKind.FILE,
                        direction = ArtifactDirection.INPUT,
                    ),
                )
                override fun getArguments() = listOf("info_image", "--image", missing.absolutePath)
                override fun parseResult(result: CommandExecutionResult) = result.stdout
            }

            val wrapped = pure.asToolCommand()
            assertEquals(ToolId.AVBTOOL, wrapped.toolId)
            assertEquals(pure.getArguments(), wrapped.getArguments())
            assertTrue(wrapped.operationToken().startsWith("lti-confirm-"))
            assertFailsWith<ToolArtifactException> {
                wrapped.validateInputArtifacts()
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
