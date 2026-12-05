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
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.domain.pipeline.stages.DebloatStage
import org.ide.lti.core.domain.pipeline.toolkit.RefusalException
import org.ide.lti.core.domain.pipeline.toolkit.RestoreIndex
import org.ide.lti.core.domain.ports.StudioPresentationStorePort
import org.ide.lti.core.domain.repository.target.WorkspaceDeviceRepository
import org.ide.lti.core.domain.usecase.build.ObserveRunUseCase
import org.ide.lti.core.domain.usecase.profile.AdoptProfileRevisionUseCase
import org.ide.lti.core.domain.usecase.profile.ProfileRevisionDiff
import org.ide.lti.core.domain.workbench.RestoreWorkbench
import org.ide.lti.core.domain.workspace.WorkspaceManager
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.profile.WorkspaceWorkflowKind
import org.ide.lti.core.model.run.BuildRun
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.studio.StudioPresentation
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.Workspace
import org.ide.lti.feature.rom.studio.api.CanonicalStageDescriptors
import org.ide.lti.feature.rom.studio.api.StageDescriptor
import org.ide.lti.feature.rom.studio.api.StageEditorRegistry
import org.ide.lti.feature.rom.studio.api.allDescriptors
import org.ide.lti.feature.rom.studio.shell.registry.DefaultStageEditorRegistry
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Tabs available in the bottom activity/problems/artifacts dock.
 */
enum class StudioDockTab(val title: String) {
    ACTIVITY("Activity"),
    PROBLEMS("Problems"),
    ARTIFACTS("Artifacts"),
}

/**
 * Presentation model for a stage navigation rail item derived from the catalog.
 */
@Immutable
data class StudioRailItem(
    val stage: StageDescriptor,
    val isSelected: Boolean,
    val errorCount: Int = 0,
    val warningCount: Int = 0,
    val statusLabel: String = "Valid",
)

/**
 * UI State for ROM Setup Studio.
 */
@Immutable
data class StudioUiState(
    val workspaceId: String = "",
    val entry: StudioEntry = StudioEntry.Overview(StudioEntryReason.NEW_WORKSPACE),
    val presentation: StudioPresentation = StudioPresentation(workspaceId = ""),
    val railItems: List<StudioRailItem> = emptyList(),
    val searchQuery: String = "",
    val activeDockTab: StudioDockTab = StudioDockTab.PROBLEMS,
    val isDockExpanded: Boolean = false,
    val isNavigatorDrawerOpen: Boolean = false,
    val availableWorkspaces: List<Workspace> = emptyList(),
    val validationReport: ValidationReport = ValidationReport(),
    val saveRequestedNotification: String? = null,
    val overviewState: WorkspaceOverviewUiState = WorkspaceOverviewMapper.map(),
    /** The workspace's saved build settings (`config.json`), as the overview reports them. */
    val snapshot: ConfigurationSnapshot? = null,
    /** The workspace's build runs, newest first. */
    val runs: List<BuildRun> = emptyList(),
    val restoreIndex: RestoreIndex = RestoreIndex.Empty,
    val restoreMessage: String? = null,
    val restoreOperation: String? = null,
    val workflowKind: WorkspaceWorkflowKind = WorkspaceWorkflowKind.ROM_MODDING,
    val pendingProfileDiff: ProfileRevisionDiff? = null,
)

/**
 * ViewModel for ROM Setup Studio.
 *
 * Responsibilities:
 * - Orchestrates entry resolution via [resolveStudioEntry] with route arguments and stored presentation.
 * - Exposes a reactive [StateFlow] of UI state containing entry, presentation, and catalog-derived rail items.
 * - Persists editor selection, navigator width, and section expansion changes.
 * - Guaranteed: Selecting a stage or object NEVER starts work, never mutates a ConfigurationSnapshot,
 *   and never resets a draft.
 */
@Stable
@Suppress("TooManyFunctions", "LargeClass")
class StudioViewModel(
    private val studioPresentationStore: StudioPresentationStorePort,
    val stageEditorRegistry: StageEditorRegistry =
        DefaultStageEditorRegistry(emptyList(), enforceFullPipeline = false),
    initialWorkspaceId: String = "",
    private val workspaceManager: WorkspaceManager? = null,
    private val workspaceDeviceRepository: WorkspaceDeviceRepository? = null,
    private val settingsStore: WorkspaceSettingsStore? = null,
    private val observeRuns: ObserveRunUseCase? = null,
    private val restore: RestoreWorkbench? = null,
    private val adoptProfileRevision: AdoptProfileRevisionUseCase? = null,
) : ViewModel() {

    /** The workspace's own device configuration, when known; shown by the overview instead of an id. */
    private var device: TargetDevice? = null
    private var validationJob: Job? = null
    private var entryRequest = 0L

    /** The workspace last asked for (set at once, while its entry is still being read). */
    private var requestedWorkspaceId = initialWorkspaceId

    private fun activeDescriptors(
        workflowKind: WorkspaceWorkflowKind = _uiState.value.workflowKind,
    ): List<StageDescriptor> {
        val registeredMap = stageEditorRegistry.allDescriptors(workflowKind).associateBy { it.stageId }
        return CanonicalStageDescriptors.descriptorsFor(workflowKind).map { canonical ->
            registeredMap[canonical.stageId] ?: canonical
        }
    }

    private val _uiState = MutableStateFlow(
        StudioUiState(
            workspaceId = initialWorkspaceId,
            presentation = StudioPresentation(workspaceId = initialWorkspaceId),
            railItems = computeRailItems(descriptors = CanonicalStageDescriptors.ALL),
            validationReport = ValidationReport(errors = emptyList()),
        ),
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val _shellState = MutableStateFlow(
        buildInitialShellState(initialWorkspaceId, CanonicalStageDescriptors.ALL),
    )
    val shellState: StateFlow<WorkspaceShellUiState> = _shellState.asStateFlow()

    init {
        observeWorkspaces()
        observeDevice()
        observeSettingsChanges()
        observeRunsOfWorkspace()
        if (initialWorkspaceId.isNotBlank()) {
            onEntry(initialWorkspaceId)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeDevice() {
        val repository = workspaceDeviceRepository ?: return
        viewModelScope.launch {
            _uiState
                .map { it.workspaceId }
                .distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id.isBlank()) flowOf(null) else repository.observe(id).retryingAfter(null)
                }
                .collect { found ->
                    device = found
                    _uiState.update { it.copy(overviewState = recomputeOverview(it)) }
                    refreshValidation(_uiState.value.workspaceId)
                }
        }
    }

    private fun isLocked(stageId: StageId, report: ValidationReport): Boolean =
        report.blocks(null) || stageBlocking(stageId, activeDescriptors().map { it.stageId }, report) != null

    /** Every saved stage edit re-checks the settings, so the stage after it unlocks (or locks) right away. */
    private fun observeSettingsChanges() {
        val store = settingsStore ?: return
        viewModelScope.launch {
            store.changes.collect { id -> if (id == _uiState.value.workspaceId) refreshValidation(id) }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeRunsOfWorkspace() {
        val use = observeRuns ?: return
        viewModelScope.launch {
            _uiState
                .map { it.workspaceId }
                .distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id.isBlank()) flowOf(emptyList()) else use.observeRuns(id).retryingAfter(emptyList())
                }
                .collect { found ->
                    val runs = found.sortedByDescending { it.startedAt }
                    _uiState.update { current ->
                        val updated = current.copy(runs = runs)
                        updated.copy(overviewState = recomputeOverview(updated))
                    }
                    val live = runs.firstOrNull { !it.state.isTerminal }
                    setActivityState(
                        runActivity(live) { id -> activeDescriptors().firstOrNull { it.stageId == id }?.title },
                    )
                }
        }
    }

    private fun observeWorkspaces() {
        if (workspaceManager != null) {
            viewModelScope.launch {
                workspaceManager.getWorkspaces().collect { workspaces ->
                    _uiState.update { current ->
                        val kind = workspaces.firstOrNull { it.id == current.workspaceId }?.workflowKind
                            ?: current.workflowKind
                        val descriptors = activeDescriptors(kind)
                        val updatedState = current.copy(
                            availableWorkspaces = workspaces,
                            workflowKind = kind,
                            railItems = computeRailItems(current.entry, current.validationReport, descriptors),
                        )
                        updatedState.copy(overviewState = recomputeOverview(updatedState))
                    }
                    _shellState.update { buildShellState(_uiState.value) }
                }
            }
        }
    }

    /**
     * Handles entry or route parameter updates for the studio host route.
     * Calls [resolveStudioEntry] with the route arguments and stored presentation.
     */
    fun onEntry(workspaceId: String, requestedStageId: StageId? = null, requestedObjectId: String? = null) {
        requestedWorkspaceId = workspaceId
        refreshValidation(workspaceId)
        // Only the newest entry applies: a slow read for the workspace left a moment ago never switches back to it.
        val request = ++entryRequest
        viewModelScope.launch {
            val workspace = workspaceManager?.repository?.getWorkspace(workspaceId)
            val stored = studioPresentationStore.get(workspaceId)
            val profileDiff = runCatchingCancellable {
                adoptProfileRevision?.checkForUpdates(workspaceId)
            }.getOrNull()
            if (request != entryRequest) return@launch
            val workflowKind = workspace?.workflowKind
                ?: _uiState.value.availableWorkspaces.firstOrNull { it.id == workspaceId }?.workflowKind
                ?: WorkspaceWorkflowKind.ROM_MODDING
            val descriptors = activeDescriptors(workflowKind)
            val entry = resolveStudioEntry(
                presentation = stored,
                requestedStageId = requestedStageId,
                requestedObjectId = requestedObjectId,
                descriptors = descriptors,
            )

            val basePresentation = stored ?: StudioPresentation(workspaceId = workspaceId)
            val updatedPresentation = when (entry) {
                is StudioEntry.Editor -> basePresentation.withEditor(entry.stageId, entry.objectId)
                is StudioEntry.Overview -> basePresentation.withOverview()
            }

            if (updatedPresentation != stored) {
                studioPresentationStore.put(updatedPresentation)
            }

            if (request != entryRequest) return@launch
            _uiState.update { current ->
                val railItems = computeRailItems(entry, current.validationReport, descriptors)
                val updated = current.copy(
                    workspaceId = workspaceId,
                    workflowKind = workflowKind,
                    pendingProfileDiff = profileDiff,
                    entry = entry,
                    presentation = updatedPresentation,
                    railItems = railItems,
                    restoreIndex = if (current.workspaceId == workspaceId) current.restoreIndex else RestoreIndex.Empty,
                    restoreMessage = current.restoreMessage.takeIf { current.workspaceId == workspaceId },
                    restoreOperation = current.restoreOperation.takeIf { current.workspaceId == workspaceId },
                )
                updated.copy(overviewState = recomputeOverview(updated))
            }
            updateShellState()
        }
    }

    /**
     * Selects a pipeline stage.
     * If the current editor object belongs to this stage, it is preserved; otherwise selects the first subobject.
     * Presentation state only: never starts work, never mutates a snapshot, never resets a draft.
     */
    fun selectStage(stageId: StageId) {
        // A stage opens only after the ones before it are configured: a locked one opens what to finish first.
        val report = _uiState.value.validationReport
        val blocker = stageBlocking(stageId, activeDescriptors().map { it.stageId }, report)
        when {
            report.blocks(null) -> selectWorkspaceSection(WorkspaceSection.RomConfig)
            blocker != null -> selectStage(blocker)
            else -> openStage(stageId)
        }
    }

    private fun openStage(stageId: StageId) {
        val descriptors = activeDescriptors()
        val stage = descriptors.firstOrNull { it.stageId == stageId } ?: return
        val currentEditor = _uiState.value.entry as? StudioEntry.Editor
        val targetObjectId = if (currentEditor != null &&
            stage.subobjects.any { it.id.value == currentEditor.objectId }
        ) {
            currentEditor.objectId
        } else {
            stage.subobjects.first().id.value
        }

        val updatedPresentation = _uiState.value.presentation.withEditor(stageId, targetObjectId)
        val newEntry = StudioEntry.Editor(stageId, targetObjectId, StudioEntryReason.DEEP_LINK)

        _uiState.update { current ->
            current.copy(
                entry = newEntry,
                presentation = updatedPresentation,
                railItems = computeRailItems(newEntry, current.validationReport, descriptors),
                isNavigatorDrawerOpen = false,
            )
        }
        updateShellState()

        viewModelScope.launch {
            studioPresentationStore.put(updatedPresentation)
        }
    }

    /**
     * Selects a subobject inside a stage.
     * Presentation state only: never starts work, never mutates a snapshot, never resets a draft.
     * A stage/object pair the catalog does not recognize is a no-op, matching [resolveStudioEntry]'s
     * own guarantee that an invalid selection is never silently persisted.
     */
    fun selectObject(stageId: StageId, objectId: String) {
        val descriptors = activeDescriptors()
        val stage = descriptors.firstOrNull { it.stageId == stageId }
        if (stage == null || stage.subobjects.none { it.id.value == objectId }) return
        // Every way into an editor passes the same lock as the rail: a locked stage opens what to finish first.
        if (isLocked(stageId, _uiState.value.validationReport)) return selectStage(stageId)

        val updatedPresentation = _uiState.value.presentation.withEditor(stageId, objectId)
        val newEntry = StudioEntry.Editor(stageId, objectId, StudioEntryReason.DEEP_LINK)

        _uiState.update { current ->
            current.copy(
                entry = newEntry,
                presentation = updatedPresentation,
                railItems = computeRailItems(newEntry, current.validationReport, descriptors),
                isNavigatorDrawerOpen = false,
            )
        }
        updateShellState()

        viewModelScope.launch {
            studioPresentationStore.put(updatedPresentation)
        }
    }

    /**
     * Updates the user-adjustable object navigator width (clamped to 200..360).
     */
    fun setNavigatorWidth(width: Int) {
        val updatedPresentation = _uiState.value.presentation.withNavigatorWidth(width)
        _uiState.update { it.copy(presentation = updatedPresentation) }

        viewModelScope.launch {
            studioPresentationStore.put(updatedPresentation)
        }
    }

    /**
     * Switches center pane mode to Overview without destroying the last editor context.
     */
    fun openOverview() {
        val descriptors = activeDescriptors()
        val overviewEntry = StudioEntry.Overview(StudioEntryReason.RESTORED)
        val updatedPresentation = _uiState.value.presentation.withOverview()
        _uiState.update { current ->
            current.copy(
                entry = overviewEntry,
                presentation = updatedPresentation,
                railItems = computeRailItems(overviewEntry, current.validationReport, descriptors),
                isNavigatorDrawerOpen = false,
            )
        }
        updateShellState()

        viewModelScope.launch {
            studioPresentationStore.put(updatedPresentation)
        }
    }

    /**
     * Restores the last active editor context from presentation state.
     */
    fun returnToEditor() {
        val pres = _uiState.value.presentation
        val descriptors = activeDescriptors()
        val stageId = pres.editorStageId ?: descriptors.first().stageId
        val stage = descriptors.firstOrNull { it.stageId == stageId } ?: descriptors.first()
        val objectId = pres.editorObjectId?.takeIf { id -> stage.subobjects.any { it.id.value == id } }
            ?: stage.subobjects.first().id.value
        if (isLocked(stage.stageId, _uiState.value.validationReport)) return selectStage(stage.stageId)

        val editorEntry = StudioEntry.Editor(stageId, objectId, StudioEntryReason.RESTORED)
        val updatedPresentation = pres.withEditor(stageId, objectId)
        _uiState.update { current ->
            current.copy(
                entry = editorEntry,
                presentation = updatedPresentation,
                railItems = computeRailItems(editorEntry, current.validationReport, descriptors),
            )
        }
        updateShellState()

        viewModelScope.launch {
            studioPresentationStore.put(updatedPresentation)
        }
    }

    fun selectGlobalDestination(destination: GlobalDestination) {
        if (destination == GlobalDestination.Workspace) {
            openOverview()
        }
        _shellState.update { current ->
            if (destination == GlobalDestination.Workspace) {
                current.copy(
                    globalDestination = destination,
                    selectedWorkspaceSection = WorkspaceSection.Overview,
                )
            } else {
                current.copy(
                    globalDestination = destination,
                    selectedWorkspaceSection = null,
                )
            }
        }
    }

    fun selectWorkspaceSection(section: WorkspaceSection) {
        openOverview()
        _shellState.update { current ->
            current.copy(
                globalDestination = GlobalDestination.Workspace,
                selectedWorkspaceSection = section,
            )
        }
        if (section == WorkspaceSection.RestorePoints) {
            refreshRestorePoints()
        }
    }

    /** Reads the workspace's one restore index; a point whose backup was deleted shows as such (FR-038). */
    fun refreshRestorePoints() {
        val workbench = restore ?: return
        withRestoreProgress("Loading restore points…") { workspaceId ->
            val result = runCatchingCancellable { workbench.list(workspaceId) }
            _uiState.update {
                if (it.workspaceId == workspaceId) {
                    it.copy(
                        restoreIndex = result.getOrDefault(it.restoreIndex),
                        restoreMessage = null,
                    )
                } else {
                    it
                }
            }
        }
    }

    /**
     * Copies [pointId]'s backup back. A debloat point is also un-picked, so the next build keeps the app (the
     * build re-assembles work/ from the firmware and Debloat would otherwise remove it again).
     */
    fun restorePoint(pointId: String) {
        val workbench = restore ?: return
        withRestoreProgress("Restoring backup…") { workspaceId ->
            val message = try {
                val point = workbench.restore(workspaceId, pointId)
                val unpicked = if (point.tool == DebloatStage.TOOL) {
                    val selector = point.id.removePrefix("${DebloatStage.TOOL}:")
                    settingsStore?.update(workspaceId) { snap ->
                        snap.copy(
                            debloat = snap.debloat.copy(removeSelectors = snap.debloat.removeSelectors - selector),
                        )
                    }
                } else {
                    null
                }
                // The copy is back, but a pick that could not be removed makes the next build delete it again.
                unpicked?.exceptionOrNull()?.let {
                    "Restored ${point.itemPath}, but it is still picked for removal (${it.message}): " +
                        "un-pick it in Debloat or the next build removes it again."
                } ?: "Restored ${point.itemPath}"
            } catch (e: RefusalException) {
                "${e.refusal.cause} ${e.refusal.nextStep}"
            }
            val index = runCatchingCancellable { workbench.list(workspaceId) }.getOrDefault(_uiState.value.restoreIndex)
            _uiState.update {
                if (it.workspaceId == workspaceId) it.copy(restoreIndex = index, restoreMessage = message) else it
            }
        }
    }

    private fun withRestoreProgress(label: String, action: suspend (String) -> Unit) {
        val current = _uiState.value
        if (current.workspaceId.isBlank() || current.restoreOperation != null) return
        _uiState.update { it.copy(restoreOperation = label, restoreMessage = null) }
        viewModelScope.launch {
            try {
                action(current.workspaceId)
            } finally {
                _uiState.update {
                    if (it.workspaceId == current.workspaceId) it.copy(restoreOperation = null) else it
                }
            }
        }
    }

    /** The newest validation: an older one, or one of a workspace left since, reports nothing when it ends. */
    private var validateRequest = 0L

    fun validateWorkspace() {
        val generation = ++validateRequest
        val workspaceId = _uiState.value.workspaceId
        val isLatest = { generation == validateRequest && _uiState.value.workspaceId == workspaceId }
        _shellState.update { current ->
            current.copy(
                validateOperation = OperationUiState.Running(generation = generation, startedFromRevision = 1L),
            )
        }
        viewModelScope.launch {
            // A read that fails (the service down) ends the operation as failed, never leaves it running.
            val report = try {
                currentValidation(workspaceId, settingsStore?.current(workspaceId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isLatest()) return@launch
                _shellState.update { current ->
                    current.copy(
                        validateOperation = OperationUiState.Failed(
                            generation = generation,
                            startedFromRevision = 1L,
                            userMessage = "Could not read the workspace settings: ${e.message}",
                        ),
                    )
                }
                return@launch
            }
            if (!isLatest()) return@launch
            _uiState.update { it.copy(validationReport = report) }
            updateShellState()
            val errorCount = report.errors.size
            _shellState.update { current ->
                current.copy(
                    validateOperation = OperationUiState.Succeeded(
                        generation = generation,
                        completedRevision = 1L,
                        message = if (errorCount == 0) {
                            "$READY: the device and every stage's settings pass."
                        } else {
                            val first = report.errors.first()
                            "$errorCount issue(s) to fix before a build. First: ${first.message}"
                        },
                    ),
                )
            }
        }
    }

    /** The real build check (the same one that gates Start): the device and every stage's saved settings. */
    private fun refreshValidation(workspaceId: String) {
        // A late event of the workspace left a moment ago never cancels the check of the one asked for.
        if (workspaceId != requestedWorkspaceId) return
        // Edits save a few times a second: one check after they settle, not one service round trip per save.
        validationJob?.cancel()
        validationJob = viewModelScope.launch {
            delay(VALIDATION_DEBOUNCE_MS.milliseconds)
            // A read that failed (the service busy or down) is not a missing configuration: keep what is known.
            val snapshot = runCatchingCancellable { settingsStore?.current(workspaceId) }.getOrElse { return@launch }
            val report = currentValidation(workspaceId, snapshot)
            // Another workspace opened meanwhile has its own check; this one's result is for a workspace not shown.
            if (workspaceId != requestedWorkspaceId) return@launch
            _uiState.update { current ->
                val updated = current.copy(validationReport = report, snapshot = snapshot)
                updated.copy(overviewState = recomputeOverview(updated))
            }
            // A Validate result was about the settings before this change: it is not shown as if it still held.
            _shellState.update { current ->
                if (current.validateOperation is OperationUiState.Succeeded) {
                    current.copy(validateOperation = OperationUiState.Idle)
                } else {
                    current
                }
            }
            updateShellState()
            // The open stage became locked (an earlier one now has errors): show what to finish first.
            (_uiState.value.entry as? StudioEntry.Editor)?.stageId?.takeIf { isLocked(it, report) }?.let(::selectStage)
        }
    }

    private suspend fun currentValidation(workspaceId: String, snapshot: ConfigurationSnapshot?): ValidationReport {
        val store = settingsStore ?: return ValidationReport(errors = emptyList())
        // The device the screen already watches covers a read that failed (the service busy for a moment).
        val device = store.device(workspaceId) ?: device
        val workspace = workspaceManager?.repository?.getWorkspace(workspaceId)
            ?: _uiState.value.availableWorkspaces.firstOrNull { it.id == workspaceId }
        val missing = when {
            snapshot == null -> "This workspace has no saved build settings yet."
            device == null -> "This workspace has no device configuration."
            else -> null
        }
        return buildValidation(
            missing = missing,
            snapshot = snapshot,
            device = device,
            workflowKind = workspace?.workflowKind ?: _uiState.value.workflowKind,
            portingState = workspace?.portingState,
        )
    }

    fun saveWorkspace() {
        val generation = 1L
        _shellState.update { current ->
            current.copy(
                saveOperation = OperationUiState.Running(generation = generation, startedFromRevision = 1L),
            )
        }
        viewModelScope.launch {
            val result = settingsStore?.flush(_uiState.value.workspaceId) ?: Result.success(Unit)
            _shellState.update { current ->
                current.copy(
                    hasUnsavedChanges = result.isFailure,
                    saveOperation = result.fold(
                        onSuccess = {
                            OperationUiState.Succeeded(
                                generation = generation,
                                completedRevision = 2L,
                                message = "Workspace changes saved.",
                            )
                        },
                        onFailure = {
                            OperationUiState.Failed(
                                generation = generation,
                                startedFromRevision = 1L,
                                userMessage = it.message ?: "Could not save workspace changes",
                            )
                        },
                    ),
                )
            }
        }
    }

    fun markDirty(isDirty: Boolean = true) {
        _shellState.update { it.copy(hasUnsavedChanges = isDirty) }
    }

    fun setActivityState(activityState: ActivityUiState) {
        _shellState.update { it.copy(activity = activityState) }
    }

    private fun updateShellState() {
        _shellState.update { buildShellState(_uiState.value) }
    }

    /**
     * Derives a fresh [WorkspaceOverviewUiState] from the current [StudioUiState].
     *
     * Workspace, validation report, and workspace-id are sourced from [uiState].
     */
    private fun recomputeOverview(uiState: StudioUiState): WorkspaceOverviewUiState =
        recomputeOverviewState(uiState, device)

    private fun buildShellState(uiState: StudioUiState): WorkspaceShellUiState =
        buildWorkspaceShellState(_shellState.value, uiState, device, activeDescriptors(uiState.workflowKind))

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setActiveDockTab(tab: StudioDockTab) {
        _uiState.update { it.copy(activeDockTab = tab, isDockExpanded = true) }
    }

    fun toggleDock() {
        _uiState.update { it.copy(isDockExpanded = !it.isDockExpanded) }
    }

    fun toggleNavigatorDrawer() {
        _uiState.update { it.copy(isNavigatorDrawerOpen = !it.isNavigatorDrawerOpen) }
    }

    fun closeNavigatorDrawer() {
        _uiState.update { it.copy(isNavigatorDrawerOpen = false) }
    }

    fun requestSave() {
        _uiState.update { it.copy(saveRequestedNotification = "Configuration saved successfully.") }
        viewModelScope.launch {
            delay(2.seconds)
            _uiState.update { it.copy(saveRequestedNotification = null) }
        }
    }

    fun adoptLatestProfileRevision() {
        val id = _uiState.value.workspaceId
        if (id.isBlank()) return
        viewModelScope.launch {
            val result = adoptProfileRevision?.adoptLatestRevision(id) ?: return@launch
            result.onSuccess { ref ->
                _uiState.update {
                    it.copy(
                        pendingProfileDiff = null,
                        saveRequestedNotification = "Adopted profile '${ref.profileName}' rev ${ref.revision}.",
                    )
                }
                refreshValidation(id)
                delay(2.seconds)
                _uiState.update { it.copy(saveRequestedNotification = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(saveRequestedNotification = "Could not adopt profile update: ${err.message ?: "error"}")
                }
                delay(2.seconds)
                _uiState.update { it.copy(saveRequestedNotification = null) }
            }
        }
    }

    private companion object {
        const val VALIDATION_DEBOUNCE_MS = 400L
    }
}

/** A failed observation shows [fallback] and is read again later; it never ends (the service may come back). */
private fun <T> Flow<T>.retryingAfter(fallback: T): Flow<T> = retryWhen { cause, _ ->
    (cause !is CancellationException).also {
        if (it) {
            emit(fallback)
            delay(OBSERVE_RETRY_MS.milliseconds)
        }
    }
}

private const val OBSERVE_RETRY_MS = 5_000L
