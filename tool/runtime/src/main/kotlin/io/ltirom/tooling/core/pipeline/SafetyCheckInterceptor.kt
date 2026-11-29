package io.ltirom.tooling.core.pipeline

import io.ltirom.tooling.core.ToolSafetyPolicy
import io.ltirom.tooling.core.ToolResult
import kotlinx.coroutines.CancellationException

/**
 * Single Responsibility: Enforces tool safety constraints and validates input/output artifacts.
 *
 * [checkHostArtifacts] is false where the command runs on another machine (the WSL service): its paths name that
 * machine's files, which this host's disk cannot confirm or deny.
 */
class SafetyCheckInterceptor(
    private val safetyPolicy: ToolSafetyPolicy = ToolSafetyPolicy(),
    private val checkHostArtifacts: Boolean = true,
) : ToolExecutionInterceptor {

    override suspend fun <R> intercept(chain: ExecutionChain<R>): ToolResult<R> {
        return try {
            safetyPolicy.checkSafety(chain.command, chain.context)
            if (checkHostArtifacts) chain.command.validateInputArtifacts()
            val result = chain.proceed(chain.command, chain.context)
            if (checkHostArtifacts && result is ToolResult.Success) {
                chain.command.validateOutputArtifacts()
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult.Failure.ValidationFailed(e.message ?: "Safety validation failed", e)
        }
    }
}
