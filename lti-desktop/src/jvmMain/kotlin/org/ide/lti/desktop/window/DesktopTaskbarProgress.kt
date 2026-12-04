/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.window

import org.ide.lti.core.domain.desktop.BackgroundSessionSnapshot
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.RunState
import org.ide.lti.core.model.run.StageState
import org.ide.lti.core.model.run.StepState
import java.awt.EventQueue
import java.awt.Taskbar
import java.awt.Window
import kotlin.math.roundToInt

private const val MIN_ACTIVE_PERCENT = 3
private const val MAX_ACTIVE_PERCENT = 99
private const val FULL_PROGRESS_PERCENT = 100
private const val RUNNING_STAGE_FALLBACK_WEIGHT = 0.2

internal enum class TaskbarProgressMode {
    OFF,
    INDETERMINATE,
    NORMAL,
    PAUSED,
    ERROR,
}

internal data class TaskbarIndicator(
    val mode: TaskbarProgressMode = TaskbarProgressMode.OFF,
    val valuePercent: Int = 0,
)

internal fun resolveTaskbarIndicator(
    latestRun: BuildRun?,
    sessionSnapshot: BackgroundSessionSnapshot,
    activeWorkbenchJobs: Int,
    showFailureHighlight: Boolean,
): TaskbarIndicator {
    if (latestRun != null && latestRun.state.isActive) {
        return indicatorForActiveBuild(latestRun)
    }

    val activeSessions = sessionSnapshot.sessions.filter { it.state.isActive }
    if (activeSessions.isNotEmpty()) {
        val progresses = activeSessions.mapNotNull { it.progress }
        return if (progresses.isNotEmpty()) {
            val percent = (progresses.average() * FULL_PROGRESS_PERCENT)
                .roundToInt()
                .coerceIn(MIN_ACTIVE_PERCENT, MAX_ACTIVE_PERCENT)
            TaskbarIndicator(TaskbarProgressMode.NORMAL, percent)
        } else {
            TaskbarIndicator(TaskbarProgressMode.INDETERMINATE)
        }
    }

    if (activeWorkbenchJobs > 0) {
        return TaskbarIndicator(TaskbarProgressMode.INDETERMINATE)
    }

    if (showFailureHighlight) {
        return TaskbarIndicator(TaskbarProgressMode.ERROR, FULL_PROGRESS_PERCENT)
    }

    return TaskbarIndicator(TaskbarProgressMode.OFF)
}

private fun indicatorForActiveBuild(run: BuildRun): TaskbarIndicator {
    return when (run.state) {
        RunState.PAUSED_WAITING_FOR_APP -> {
            val percent = computeBuildRunPercent(run) ?: FULL_PROGRESS_PERCENT
            TaskbarIndicator(TaskbarProgressMode.PAUSED, percent)
        }

        RunState.QUEUED,
        RunState.CANCELLING -> TaskbarIndicator(TaskbarProgressMode.INDETERMINATE)

        RunState.RUNNING -> {
            val percent = computeBuildRunPercent(run)
            if (percent != null) {
                TaskbarIndicator(TaskbarProgressMode.NORMAL, percent)
            } else {
                TaskbarIndicator(TaskbarProgressMode.INDETERMINATE)
            }
        }

        RunState.CANCELLED,
        RunState.SUCCEEDED,
        RunState.FAILED,
        RunState.INTERRUPTED -> TaskbarIndicator(TaskbarProgressMode.OFF)
    }
}

private fun computeBuildRunPercent(run: BuildRun): Int? {
    if (run.stages.isEmpty()) return null
    val stepsByStage = run.steps.groupBy { it.stageId }
    var completedUnits = 0.0
    for (stage in run.stages) {
        completedUnits += when (stage.state) {
            StageState.EXECUTED,
            StageState.SKIPPED -> 1.0

            StageState.RUNNING -> {
                val steps = stepsByStage[stage.stageId].orEmpty()
                if (steps.isEmpty()) {
                    RUNNING_STAGE_FALLBACK_WEIGHT
                } else {
                    val doneSteps = steps.count { it.state == StepState.COMPLETED }
                    (doneSteps.toDouble() / steps.size.toDouble()).coerceIn(
                        RUNNING_STAGE_FALLBACK_WEIGHT,
                        1.0,
                    )
                }
            }

            StageState.PENDING,
            StageState.FAILED,
            StageState.NOT_RUN,
            StageState.CANCELLED,
            StageState.INTERRUPTED -> 0.0
        }
    }
    val raw = ((completedUnits / run.stages.size.toDouble()) * FULL_PROGRESS_PERCENT).roundToInt()
    return raw.coerceIn(MIN_ACTIVE_PERCENT, MAX_ACTIVE_PERCENT)
}

internal interface TaskbarBackend {
    fun apply(window: Window, indicator: TaskbarIndicator)
}

internal object AwtTaskbarBackend : TaskbarBackend {
    override fun apply(window: Window, indicator: TaskbarIndicator) {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = runCatching { Taskbar.getTaskbar() }.getOrNull() ?: return
        val stateSupported = runCatching {
            taskbar.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)
        }.getOrDefault(false)
        val valueSupported = runCatching {
            taskbar.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)
        }.getOrDefault(false)
        if (!stateSupported && !valueSupported) return

        val awtState = when (indicator.mode) {
            TaskbarProgressMode.OFF -> Taskbar.State.OFF
            TaskbarProgressMode.INDETERMINATE -> Taskbar.State.INDETERMINATE
            TaskbarProgressMode.NORMAL -> Taskbar.State.NORMAL
            TaskbarProgressMode.PAUSED -> Taskbar.State.PAUSED
            TaskbarProgressMode.ERROR -> Taskbar.State.ERROR
        }

        val task = Runnable {
            if (!window.isDisplayable) return@Runnable
            // Windows ITaskbarList3::SetProgressValue switches OFF/INDETERMINATE back to NORMAL,
            // so only pass value for determinate modes and set state afterward so ERROR/PAUSED sticks.
            if (valueSupported &&
                indicator.mode != TaskbarProgressMode.OFF &&
                indicator.mode != TaskbarProgressMode.INDETERMINATE
            ) {
                runCatching {
                    taskbar.setWindowProgressValue(
                        window,
                        indicator.valuePercent.coerceIn(0, FULL_PROGRESS_PERCENT),
                    )
                }
            }
            if (stateSupported) {
                runCatching { taskbar.setWindowProgressState(window, awtState) }
            }
        }

        if (EventQueue.isDispatchThread()) {
            task.run()
        } else {
            EventQueue.invokeLater(task)
        }
    }
}

/**
 * Syncs [TaskbarIndicator] states to the native desktop taskbar button for [Window] without
 * throwing on platforms that lack window taskbar progress support.
 */
internal class DesktopTaskbarProgress(
    private val backend: TaskbarBackend = AwtTaskbarBackend,
) {
    private var lastApplied: TaskbarIndicator? = null
    private var lastWindow: Window? = null

    fun update(window: Window?, indicator: TaskbarIndicator) {
        val target = window ?: return
        if (lastWindow === target && lastApplied == indicator) return
        lastWindow = target
        lastApplied = indicator
        backend.apply(target, indicator)
    }

    fun clear(window: Window?) {
        val target = window ?: lastWindow ?: return
        val off = TaskbarIndicator(TaskbarProgressMode.OFF)
        if (lastWindow === target && lastApplied == off) return
        lastWindow = target
        lastApplied = off
        backend.apply(target, off)
    }
}
