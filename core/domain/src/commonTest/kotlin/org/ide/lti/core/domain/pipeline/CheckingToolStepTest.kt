/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline

import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.core.toStep
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.ports.StepStatus
import org.ide.lti.core.domain.repository.run.InMemoryRunRepository
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.RunState
import org.ide.lti.core.model.run.StageOutcome
import org.ide.lti.core.model.run.StageState
import org.ide.lti.core.model.run.StageStep
import org.ide.lti.core.model.run.StepState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class CheckingToolStepTest {

    private val fixture = PipelineFixture()
    private val ws = fixture.workspace.linuxPath!!

    private fun runOrchestrator(
        port: SimulatedExecutionPort,
        repo: InMemoryRunRepository,
        stage: StageDefinition,
    ): PipelineOrchestrator {
        val registry = PipelineDefinitionRegistry(
            DefaultPipelineStages.all.associateBy { it.id } + (stage.id to stage),
        )
        return PipelineOrchestrator(
            port,
            repo,
            FakeVendoredFiles(true),
            registry = registry,
            toolStore = PipelinePinnedToolStore(),
            hostSteps = CoveredWorkTree,
        )
    }

    @Test
    fun allFourCheckingToolsBuildPipelineCheckStepsWhileToStepStillRefuses() {
        val commands: List<PureToolCommand<*>> = listOf(
            io.ltirom.tooling.adapters.test.ExecuteCommand(regularFile = "$ws/archive.zip"),
            io.ltirom.tooling.adapters.cmp.ExecuteCommand(quiet = true, file1 = "$ws/a", file2 = "$ws/b"),
            io.ltirom.tooling.adapters.grep.ExecuteCommand(
                onlyMatching = true,
                pattern = "diff",
                files = listOf("$ws/transfer.list"),
            ),
            io.ltirom.tooling.adapters.pgrep.ExecuteCommand(newest = true, full = true, pattern = "gh"),
        )
        for (cmd in commands) {
            assertFailsWith<IllegalArgumentException> { cmd.toStep(ws) }
            val step = PipelineStep.Tool(
                check = cmd.toCheckStep(ws),
                label = "check ${cmd.toolId.logicalName}",
                resultKey = "check.${cmd.toolId.logicalName}",
            )
            assertEquals(setOf(0, 1), step.acceptedExitCodes)
            assertEquals(cmd.toolId.logicalName, step.command.toolId)
            assertEquals(cmd.getArguments(), step.command.args)
        }
    }

    @Test
    fun checkingToolStepAcceptsExitZeroAndOneAndFailsOnHigherCodes() = runTest {
        val original = DefaultPipelineStages.all.first()
        val grepCmd = io.ltirom.tooling.adapters.grep.ExecuteCommand(
            onlyMatching = true,
            pattern = "diff",
            files = listOf("$ws/transfer.list"),
        )
        val stage = object : StageDefinition by original {
            override fun outputs(ctx: StageContext): List<String> = emptyList()
            override fun plan(ctx: StageContext): List<PipelineStep> = listOf(
                PipelineStep.Tool(
                    check = grepCmd.toCheckStep(ws),
                    label = "check transfer ops",
                    resultKey = "check.ops",
                ),
            )
        }

        val repo1 = InMemoryRunRepository()
        val port1 = SimulatedExecutionPort(ws).apply {
            exitCodes["grep"] = 1
            stdoutOverrides["grep"] = "0"
        }
        val events1 = runOrchestrator(port1, repo1, stage)
            .drive("run-check-1", fixture.globalOtaContext(), "d")
            .toList()
        assertEquals(PipelineEvent.RunFinished(RunState.SUCCEEDED), events1.last())
        val run1 = assertNotNull(repo1.getRun("run-check-1"))
        val recorded = run1.steps.first { it.stageId == stage.id && it.index == 0 }
        assertEquals(StepState.COMPLETED, recorded.state)
        assertEquals(1, recorded.exitCode)
        assertEquals("0", run1.runtimeValues["check.ops"])
        assertEquals("1", run1.runtimeValues[RuntimeKeys.exitOf("check.ops")])
        val ctxAfter = fixture.globalOtaContext().copy(runtimeValues = run1.runtimeValues)
        assertEquals(1, ctxAfter.exitOf("check.ops"))

        val repo2 = InMemoryRunRepository()
        val port2 = SimulatedExecutionPort(ws).apply { exitCodes["grep"] = 2 }
        val events2 = runOrchestrator(port2, repo2, stage)
            .drive("run-check-2", fixture.globalOtaContext(), "d")
            .toList()
        val failed = events2.filterIsInstance<PipelineEvent.StageFailed>().single()
        assertEquals(2, failed.exitCode)
        assertEquals(StepState.FAILED, repo2.getRun("run-check-2")!!.steps.first().state)
        assertEquals(PipelineEvent.RunFinished(RunState.FAILED), events2.last())
    }

    @Test
    fun assertExitZeroAndResumeReconciliationHonorCheckingExitCodes() = runTest {
        val original = DefaultPipelineStages.all.first()
        val testCmd = io.ltirom.tooling.adapters.test.ExecuteCommand(regularFile = "$ws/missing.zip")
        val cmpCmd = io.ltirom.tooling.adapters.cmp.ExecuteCommand(
            quiet = true,
            file1 = "$ws/a",
            file2 = "$ws/b",
        )

        val assertStage = object : StageDefinition by original {
            override fun outputs(ctx: StageContext): List<String> = emptyList()
            override fun plan(ctx: StageContext): List<PipelineStep> = listOf(
                PipelineStep.Tool(
                    command = testCmd.toCheckStep(ws).command,
                    label = "archive present",
                ),
            )
        }
        val assertEvents = runOrchestrator(
            SimulatedExecutionPort(ws).apply { exitCodes["test"] = 1 },
            InMemoryRunRepository(),
            assertStage,
        ).drive("run-assert", fixture.globalOtaContext(), "d").toList()
        assertEquals(1, assertEvents.filterIsInstance<PipelineEvent.StageFailed>().single().exitCode)

        val cmpStage = object : StageDefinition by original {
            override fun outputs(ctx: StageContext): List<String> = emptyList()
            override fun plan(ctx: StageContext): List<PipelineStep> = listOf(
                PipelineStep.Tool(
                    check = cmpCmd.toCheckStep(ws),
                    label = "compare files",
                    resultKey = "cmp.diff",
                ),
            )
        }
        val cmpPort = SimulatedExecutionPort(ws).apply {
            statuses["srv-cmp-0"] = StepStatus(runId = "srv-cmp-0", status = "FAILED", exitCode = 1)
        }
        val cmpRepo = InMemoryRunRepository()
        val pausedRun = BuildRun(
            id = "run-resume-cmp",
            workspaceId = fixture.workspace.id,
            snapshotId = fixture.snapshotGlobalOta.id,
            state = RunState.PAUSED_WAITING_FOR_APP,
            startedAt = kotlinx.datetime.Clock.System.now(),
            pinnedTools = PipelinePinnedToolStore.defaultPins.paths,
            toolVersions = PipelinePinnedToolStore.defaultPins.versions,
            stages = listOf(StageOutcome(stageId = cmpStage.id, state = StageState.RUNNING)),
            steps = listOf(
                StageStep(
                    stageId = cmpStage.id,
                    index = 0,
                    serverRunId = "srv-cmp-0",
                    idempotencyKey = StageStep.deriveIdempotencyKey("run-resume-cmp", cmpStage.id, 0),
                    command = cmpCmd.toCheckStep(ws).command,
                    state = StepState.RUNNING,
                ),
            ),
        )
        cmpRepo.upsert(pausedRun)
        val resumeEvents = runOrchestrator(cmpPort, cmpRepo, cmpStage)
            .resume(pausedRun, fixture.globalOtaContext(), "d")
            .toList()
        assertEquals(PipelineEvent.RunFinished(RunState.SUCCEEDED), resumeEvents.last())
        val resumed = assertNotNull(cmpRepo.getRun("run-resume-cmp"))
        assertEquals(StepState.COMPLETED, resumed.steps.first().state)
        assertEquals("1", resumed.runtimeValues[RuntimeKeys.exitOf("cmp.diff")])
        val ctxAfter = fixture.globalOtaContext().copy(runtimeValues = resumed.runtimeValues)
        assertEquals(1, ctxAfter.exitOf("cmp.diff"))
    }
}
