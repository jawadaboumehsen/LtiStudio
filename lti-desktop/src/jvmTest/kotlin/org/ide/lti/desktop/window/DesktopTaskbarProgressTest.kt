/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.window

import kotlinx.datetime.Instant
import org.ide.lti.core.domain.desktop.BackgroundSessionItem
import org.ide.lti.core.domain.desktop.BackgroundSessionKind
import org.ide.lti.core.domain.desktop.BackgroundSessionSnapshot
import org.ide.lti.core.domain.desktop.BackgroundSessionState
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.RunState
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.run.StageOutcome
import org.ide.lti.core.model.run.StageState
import org.ide.lti.core.model.run.StageStep
import org.ide.lti.core.model.run.StepCommand
import org.ide.lti.core.model.run.StepState
import java.awt.Window
import javax.swing.JFrame
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopTaskbarProgressTest {
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000L)

    @Test
    fun activeBuildReportsStageAndStepProgress() {
        val run = BuildRun(
            id = "run-1",
            workspaceId = "ws-1",
            snapshotId = "snap-1",
            state = RunState.RUNNING,
            startedAt = now,
            stages = listOf(
                StageOutcome(StageId.FIRMWARE_ACQUISITION, StageState.EXECUTED),
                StageOutcome(StageId.FIRMWARE_EXTRACTION, StageState.RUNNING),
                StageOutcome(StageId.BUILD_FLASHABLE_ZIP, StageState.PENDING),
                StageOutcome(StageId.PUBLISH_RELEASE, StageState.PENDING),
            ),
            steps = listOf(
                StageStep(
                    stageId = StageId.FIRMWARE_EXTRACTION,
                    index = 0,
                    idempotencyKey = "k0",
                    command = StepCommand("7zz"),
                    state = StepState.COMPLETED,
                ),
                StageStep(
                    stageId = StageId.FIRMWARE_EXTRACTION,
                    index = 1,
                    idempotencyKey = "k1",
                    command = StepCommand("lpunpack"),
                    state = StepState.RUNNING,
                ),
            ),
        )

        val indicator = resolveTaskbarIndicator(
            latestRun = run,
            sessionSnapshot = BackgroundSessionSnapshot(),
            activeWorkbenchJobs = 0,
            showFailureHighlight = false,
        )

        assertEquals(TaskbarProgressMode.NORMAL, indicator.mode)
        // 1 completed stage + 0.5 of stage 2 = 1.5 / 4 = 38%
        assertEquals(38, indicator.valuePercent)
    }

    @Test
    fun queuedBuildAndWorkbenchJobFallBackToIndeterminate() {
        val queued = BuildRun(
            id = "run-2",
            workspaceId = "ws-1",
            snapshotId = "snap-1",
            state = RunState.QUEUED,
            startedAt = now,
        )
        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.INDETERMINATE),
            resolveTaskbarIndicator(queued, BackgroundSessionSnapshot(), 0, false),
        )
        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.INDETERMINATE),
            resolveTaskbarIndicator(null, BackgroundSessionSnapshot(), 1, false),
        )
    }

    @Test
    fun pausedBuildAndSessionsAndErrorsMapCleanly() {
        val paused = BuildRun(
            id = "run-3",
            workspaceId = "ws-1",
            snapshotId = "snap-1",
            state = RunState.PAUSED_WAITING_FOR_APP,
            startedAt = now,
        )
        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.PAUSED, 100),
            resolveTaskbarIndicator(paused, BackgroundSessionSnapshot(), 0, false),
        )

        val sessionSnapshot = BackgroundSessionSnapshot(
            sessions = listOf(
                BackgroundSessionItem(
                    id = "s1",
                    kind = BackgroundSessionKind.REPACK,
                    title = "Super repack",
                    progress = 0.6f,
                    state = BackgroundSessionState.RUNNING,
                    startedAt = now,
                    updatedAt = now,
                ),
            ),
            activeCount = 1,
        )
        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.NORMAL, 60),
            resolveTaskbarIndicator(null, sessionSnapshot, 0, false),
        )

        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.ERROR, 100),
            resolveTaskbarIndicator(null, BackgroundSessionSnapshot(), 0, true),
        )
        assertEquals(
            TaskbarIndicator(TaskbarProgressMode.OFF, 0),
            resolveTaskbarIndicator(null, BackgroundSessionSnapshot(), 0, false),
        )
    }

    @Test
    fun controllerDeduplicatesRepeatedUpdates() {
        val recorded = mutableListOf<TaskbarIndicator>()
        val backend = object : TaskbarBackend {
            override fun apply(window: Window, indicator: TaskbarIndicator) {
                recorded += indicator
            }
        }
        val window = runCatching { JFrame() }.getOrNull() ?: return
        try {
            val controller = DesktopTaskbarProgress(backend)
            controller.update(window, TaskbarIndicator(TaskbarProgressMode.NORMAL, 42))
            controller.update(window, TaskbarIndicator(TaskbarProgressMode.NORMAL, 42))
            controller.clear(window)
            controller.clear(window)

            assertEquals(
                listOf(
                    TaskbarIndicator(TaskbarProgressMode.NORMAL, 42),
                    TaskbarIndicator(TaskbarProgressMode.OFF, 0),
                ),
                recorded,
            )
        } finally {
            window.dispose()
        }
    }
}
