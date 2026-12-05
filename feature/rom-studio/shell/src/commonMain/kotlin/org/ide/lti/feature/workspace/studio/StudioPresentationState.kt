/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio

import androidx.compose.runtime.Immutable
import org.ide.lti.core.domain.pipeline.PipelineStageSequence
import org.ide.lti.core.domain.pipeline.configuration.DeviceConfigReadiness
import org.ide.lti.core.domain.pipeline.configuration.Severity
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.domain.pipeline.stages.PreflightFix
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.RunState
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.run.StageState
import org.ide.lti.core.model.studio.StudioPresentation
import org.ide.lti.feature.rom.studio.api.CanonicalStageDescriptors
import org.ide.lti.feature.rom.studio.api.StageDescriptor

sealed interface StudioEntry {
    data class Overview(val reason: StudioEntryReason) : StudioEntry
    data class Editor(val stageId: StageId, val objectId: String, val reason: StudioEntryReason) : StudioEntry
}

enum class StudioEntryReason {
    DEEP_LINK,
    RESTORED,
    NEW_WORKSPACE,
    OBJECT_NOT_FOUND,
    STAGE_NOT_FOUND,
}

/**
 * Pure entry resolver determining the initial destination (Overview or Stage Editor)
 * when entering ROM Setup Studio.
 *
 * Precedence rules:
 * 1. An explicit request wins over any stored restoration, always.
 * 2. Requested stage + requested object that the catalog knows and that belong together -> [StudioEntry.Editor]
 *    with [StudioEntryReason.DEEP_LINK].
 * 3. Requested object unknown to the catalog (or not owned by the requested stage) -> fall back to the requested
 *    stage's first subobject with [StudioEntryReason.OBJECT_NOT_FOUND]; an unknown requested stage ->
 *    [StudioEntry.Overview] with [StudioEntryReason.STAGE_NOT_FOUND]; a requested object with no stage at all ->
 *    [StudioEntry.Overview] with [StudioEntryReason.OBJECT_NOT_FOUND].
 * 4. No request, presentation null or hasOpened == false -> [StudioEntry.Overview] with
 *    [StudioEntryReason.NEW_WORKSPACE].
 * 5. No request, hasOpened == true, no editor ever opened -> [StudioEntry.Overview] with
 *    [StudioEntryReason.RESTORED]. Stored stage+object still valid -> [StudioEntry.Editor] with
 *    [StudioEntryReason.RESTORED]; stored object no longer valid -> [StudioEntry.Editor] with the owning stage's
 *    first subobject and [StudioEntryReason.OBJECT_NOT_FOUND]; stored stage no longer valid -> [StudioEntry.Overview]
 *    with [StudioEntryReason.STAGE_NOT_FOUND].
 */
fun resolveStudioEntry(
    presentation: StudioPresentation?,
    requestedStageId: StageId?,
    requestedObjectId: String?,
    descriptors: List<StageDescriptor> = CanonicalStageDescriptors.ALL,
): StudioEntry {
    val hasExplicitRequest = requestedStageId != null || requestedObjectId != null

    return if (hasExplicitRequest) {
        resolveExplicitRequest(requestedStageId, requestedObjectId, descriptors)
    } else {
        resolveRestorationOrFallback(presentation, descriptors)
    }
}

private fun resolveExplicitRequest(
    requestedStageId: StageId?,
    requestedObjectId: String?,
    descriptors: List<StageDescriptor>,
): StudioEntry {
    val stage = if (requestedStageId != null) {
        descriptors.firstOrNull { it.stageId == requestedStageId }
    } else {
        requestedObjectId?.let { id ->
            descriptors.firstOrNull { stage -> stage.subobjects.any { it.id.value == id } }
        }
    }
    if (stage == null) {
        val reason = if (requestedStageId != null) {
            StudioEntryReason.STAGE_NOT_FOUND
        } else {
            StudioEntryReason.OBJECT_NOT_FOUND
        }
        return StudioEntry.Overview(reason)
    }
    val matched = requestedObjectId?.let { id -> stage.subobjects.firstOrNull { it.id.value == id } }
    return StudioEntry.Editor(
        stageId = stage.stageId,
        objectId = (matched ?: stage.subobjects.first()).id.value,
        reason = if (requestedObjectId != null && matched == null) {
            StudioEntryReason.OBJECT_NOT_FOUND
        } else {
            StudioEntryReason.DEEP_LINK
        },
    )
}

private fun resolveRestorationOrFallback(
    presentation: StudioPresentation?,
    descriptors: List<StageDescriptor>,
): StudioEntry {
    val storedStage = presentation?.editorStageId?.let { id -> descriptors.firstOrNull { it.stageId == id } }
    return when {
        presentation == null || !presentation.hasOpened -> {
            StudioEntry.Overview(StudioEntryReason.NEW_WORKSPACE)
        }

        presentation.inOverview -> {
            StudioEntry.Overview(StudioEntryReason.RESTORED)
        }

        // No editor was ever opened in this workspace: restoring genuinely means the overview.
        presentation.editorStageId == null -> {
            StudioEntry.Overview(StudioEntryReason.RESTORED)
        }

        storedStage == null -> {
            StudioEntry.Overview(StudioEntryReason.STAGE_NOT_FOUND)
        }

        else -> {
            val storedSubobject = storedStage.subobjects.firstOrNull { it.id.value == presentation.editorObjectId }
            if (storedSubobject != null) {
                StudioEntry.Editor(
                    stageId = storedStage.stageId,
                    objectId = storedSubobject.id.value,
                    reason = StudioEntryReason.RESTORED,
                )
            } else {
                StudioEntry.Editor(
                    stageId = storedStage.stageId,
                    objectId = storedStage.subobjects.first().id.value,
                    reason = StudioEntryReason.OBJECT_NOT_FOUND,
                )
            }
        }
    }
}

/**
 * Returns a copy of this presentation state with the selected editor stage and object.
 *
 * Marks the workspace as opened, so a later entry restores this selection instead of the new-workspace overview.
 *
 * Selecting a stage or object is presentation only - it must never start work,
 * mutate a snapshot, or reset a draft.
 */
fun StudioPresentation.withEditor(stageId: StageId, objectId: String): StudioPresentation = copy(
    hasOpened = true,
    editorStageId = stageId,
    editorObjectId = objectId,
    inOverview = false,
)

/**
 * Returns a copy of this presentation state marked as being in Overview mode while preserving the last editor stage.
 */
fun StudioPresentation.withOverview(): StudioPresentation = copy(
    hasOpened = true,
    inOverview = true,
)

/**
 * Returns a copy of this presentation state with the navigator width clamped to 200..360.
 */
fun StudioPresentation.withNavigatorWidth(width: Int): StudioPresentation = copy(
    navigatorWidth = width.coerceIn(
        StudioPresentation.MIN_NAVIGATOR_WIDTH,
        StudioPresentation.MAX_NAVIGATOR_WIDTH,
    ),
)

@Immutable
sealed interface DisplayValue {
    data class Available(val text: String) : DisplayValue
    data class Unavailable(val reason: String) : DisplayValue
}

enum class GlobalDestination {
    Setup,
    Workspace,
    Settings,
    PluginManager,
}

enum class WorkspaceSection {
    Overview,
    RomConfig,
    RunHistory,
    Artifacts,
    TargetProfile,
    RestorePoints,
    Storage,
}

@Immutable
sealed interface OperationUiState {
    data object Idle : OperationUiState

    data class Running(val generation: Long, val startedFromRevision: Long) : OperationUiState

    data class Succeeded(val generation: Long, val completedRevision: Long, val message: String? = null) :
        OperationUiState

    data class Failed(val generation: Long, val startedFromRevision: Long, val userMessage: String) :
        OperationUiState
}

@Immutable
sealed interface ConnectionUiState {
    data object Connecting : ConnectionUiState
    data class Connected(val target: String) : ConnectionUiState
    data class Disconnected(val reason: String? = null) : ConnectionUiState
}

@Immutable
sealed interface ActivityUiState {
    data object Idle : ActivityUiState
    data class Active(val description: String, val progress: Float? = null) : ActivityUiState
}

/**
 * The status bar's activity for [run], the workspace's unfinished run (null: idle): its stage, named by
 * [titleOf], and how far it is.
 */
internal fun runActivity(run: BuildRun?, titleOf: (StageId) -> String?): ActivityUiState {
    run ?: return ActivityUiState.Idle
    val title = run.stages.firstOrNull { it.state == StageState.RUNNING }?.stageId?.let(titleOf)
    val total = run.stages.size
    val done = run.stages.count { it.state == StageState.EXECUTED || it.state == StageState.SKIPPED }
    val description = when {
        run.state == RunState.QUEUED -> "build queued"
        run.state == RunState.CANCELLING -> "cancelling the build"
        title != null -> "$title (stage ${done + 1} of $total)"
        else -> "building"
    }
    return ActivityUiState.Active(description, progress = if (total > 0) done.toFloat() / total else null)
}

@Immutable
data class TargetContextUi(
    val targetId: DisplayValue,
    val profile: DisplayValue,
    val revision: DisplayValue,
    val draftBadge: String? = null,
)

@Immutable
data class PipelineRailItemUi(
    val stageId: StageId,
    val position: Int,
    val label: String,
    val iconKey: String,
    val isSelected: Boolean = false,
    val isEnabled: Boolean = true,
    val disabledReason: String? = null,
    val hasError: Boolean = false,
    val accessibleDescription: String = label,
)

@Immutable
data class IdeStatusUiState(
    val problemCount: Int = 0,
    val activity: ActivityUiState = ActivityUiState.Idle,
    val connection: ConnectionUiState = ConnectionUiState.Disconnected(),
)

@Immutable
data class WorkspaceShellUiState(
    val globalDestination: GlobalDestination = GlobalDestination.Workspace,
    val targetContext: TargetContextUi? = null,
    val hasUnsavedChanges: Boolean = false,
    val validateOperation: OperationUiState = OperationUiState.Idle,
    val saveOperation: OperationUiState = OperationUiState.Idle,
    val connection: ConnectionUiState = ConnectionUiState.Disconnected(),
    val problemCount: Int = 0,
    val activity: ActivityUiState = ActivityUiState.Idle,
    val pipelineItems: List<PipelineRailItemUi> = createDefaultPipelineRailItems(),
    /** The device configuration has errors (it gates every stage). Null until the first check. */
    val deviceHasError: Boolean? = null,
    val selectedWorkspaceSection: WorkspaceSection? = WorkspaceSection.Overview,
) {
    init {
        require(problemCount >= 0) { "problemCount must be non-negative: $problemCount" }
        val stageIds = pipelineItems.map { it.stageId }
        require(stageIds == PipelineStageSequence.ORDER || stageIds == PipelineStageSequence.PORTING_ORDER) {
            "pipelineItems must follow the Modding or Porting stage order: $stageIds"
        }
        if (globalDestination != GlobalDestination.Workspace) {
            require(selectedWorkspaceSection == null) {
                "selectedWorkspaceSection must be null when globalDestination is $globalDestination"
            }
        }
    }
}

fun createDefaultPipelineRailItems(
    selectedStageId: StageId? = null,
    descriptors: List<StageDescriptor> = CanonicalStageDescriptors.ALL,
): List<PipelineRailItemUi> = descriptors.mapIndexed { index, stage ->
    val railLabel = when (stage.stageId) {
        StageId.FIRMWARE_ACQUISITION -> "Acquire"
        StageId.FIRMWARE_EXTRACTION -> "Extract"
        StageId.PORT_COMPARE_COMPATIBILITY -> "Compatibility"
        StageId.PORT_REVIEW_PARTITION_PLAN -> "Partitions"
        StageId.WORK_TREE_ASSEMBLY -> "Assemble"
        StageId.DEBLOAT -> "Debloat"
        StageId.MODULE_APPLICATION -> "Patches"
        StageId.PORT_ADAPT -> "Adapt"
        StageId.PORT_VALIDATE -> "Validate"
        StageId.BUILD_FLASHABLE_ZIP -> "Build"
        StageId.GENERATE_OTA_MANIFEST -> "Metadata"
        StageId.PUBLISH_RELEASE -> "Publish"
    }
    PipelineRailItemUi(
        stageId = stage.stageId,
        position = index + 1,
        label = railLabel,
        iconKey = stage.stageId.name,
        isSelected = stage.stageId == selectedStageId,
        isEnabled = true,
        disabledReason = null,
        hasError = false,
        accessibleDescription = stage.accessibleLabel,
    )
}

/** An error in [stage]'s settings, or in the device configuration when [stage] is null. */
internal fun ValidationReport.blocks(stage: StageId?): Boolean = errors.any { error ->
    val owner = if (DeviceConfigReadiness.isDeviceIssue(error)) null else error.stageId
    owner == stage && error.severity == Severity.ERROR
}

/**
 * Stages open in pipeline order: Acquire once the device configuration has no errors, and every later stage once
 * the stage just before it is configured (and open itself). A locked stage says what to finish first.
 */
fun lockStages(items: List<PipelineRailItemUi>, report: ValidationReport): List<PipelineRailItemUi> {
    var blocker: String? = "the device configuration".takeIf { report.blocks(null) }
    return items.map { item ->
        val gated = item.copy(isEnabled = blocker == null, disabledReason = blocker?.let { "Finish $it first" })
        if (blocker == null && report.blocks(item.stageId)) blocker = "the ${item.label} stage"
        gated
    }
}

/** The first stage before [target] (in [order]) whose settings have errors: the one to finish first; null when none. */
internal fun stageBlocking(target: StageId, order: List<StageId>, report: ValidationReport): StageId? =
    order.takeWhile { it != target }.firstOrNull { report.blocks(it) }

internal data class ReadinessStageLink(val fix: PreflightFix.Open, val explanation: String? = null)

/** Make the rail's lock visible before clicking, and open the prerequisite's offending field. */
internal fun readinessStageLink(
    fix: PreflightFix.Open,
    order: List<StageId>,
    report: ValidationReport,
): ReadinessStageLink {
    val requested = PipelineStageSequence.label(fix.stage)
    if (report.blocks(null)) {
        return ReadinessStageLink(
            fix.copy(label = "Fix device configuration first"),
            "$requested is locked until device configuration errors are fixed.",
        )
    }
    val blocker = stageBlocking(fix.stage, order, report)
    return if (blocker == null) {
        ReadinessStageLink(fix)
    } else {
        val stage = PipelineStageSequence.label(blocker)
        val problem = report.errors.firstOrNull { it.stageId == blocker && it.severity == Severity.ERROR }
        ReadinessStageLink(
            PreflightFix.Open("Fix $stage first", blocker, problem?.objectId.orEmpty()),
            "$requested is locked until $stage is configured.",
        )
    }
}
