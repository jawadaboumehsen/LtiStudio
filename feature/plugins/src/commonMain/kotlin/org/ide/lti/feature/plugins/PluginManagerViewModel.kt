/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.plugins

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.desktop.WorkspaceDropCoordinator
import org.ide.lti.core.domain.plugin.AuthorProject
import org.ide.lti.core.domain.plugin.AuthorProjectTrustUseCase
import org.ide.lti.core.domain.plugin.AuthorTaskResult
import org.ide.lti.core.domain.plugin.IndexEntry
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.InstallPluginUseCase
import org.ide.lti.core.domain.plugin.InstallRequest
import org.ide.lti.core.domain.plugin.InstallState
import org.ide.lti.core.domain.plugin.InstalledPackage
import org.ide.lti.core.domain.plugin.InstalledRecord
import org.ide.lti.core.domain.plugin.LifecycleOutcome
import org.ide.lti.core.domain.plugin.MarketplaceIndexPort
import org.ide.lti.core.domain.plugin.PackageInspection
import org.ide.lti.core.domain.plugin.PluginInstallPort
import org.ide.lti.core.domain.plugin.PluginLifecycleUseCase
import org.ide.lti.core.domain.plugin.PluginWorkspaceUsage
import org.ide.lti.core.domain.plugin.TrustCheck
import org.ide.lti.core.domain.plugin.TrustDecision
import org.ide.lti.core.domain.plugin.key
import org.ide.lti.core.domain.repository.target.TargetRepository
import org.ide.lti.core.domain.workspace.ModUpdates
import org.ide.lti.core.domain.workspace.PendingUpdate
import org.ide.lti.core.domain.workspace.WorkspaceManager
import org.ide.lti.core.model.target.TargetDevice

enum class PluginDestination(val id: String, val title: String) {
    INSTALLED("installed", "Installed"),
    MARKETPLACE("marketplace", "Marketplace"),
    IMPORT("import", "Import"),
    AUTHOR_TOOLS("author_tools", "Author Tools"),
    ;

    companion object {
        fun fromId(id: String): PluginDestination =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: INSTALLED
    }
}

@Immutable
data class PluginManagerUiState(
    val destination: PluginDestination = PluginDestination.INSTALLED,
    val activeWorkspaceId: String? = null,
    val searchQuery: String = "",
    val installedPackages: List<InstalledRecord> = emptyList(),
    val isInstalledLoading: Boolean = false,
    val packageReferences: Map<String, List<String>> = emptyMap(),
    val selectedPackageKey: String? = null,
    val detailsRecord: InstalledRecord? = null,
    val isDetailsOpen: Boolean = false,
    val marketplaceSource: IndexSource? = null,
    val marketplaceUrlInput: String = "",
    val marketplaceEntries: List<IndexEntry> = emptyList(),
    val marketplaceFetchResult: IndexFetchResult? = null,
    val isMarketplaceLoading: Boolean = false,
    val installingPackageLabel: String? = null,
    val installState: InstallState? = null,
    val importPathInput: String = "",
    val importQuarantinedPath: String? = null,
    val importInspection: PackageInspection? = null,
    val isLegacyUnsupportedFormat: Boolean = false,
    val legacyFormatName: String? = null,
    val authorProjectPathInput: String = "",
    val authorTrustCheck: TrustCheck? = null,
    val authorSelectedTask: String = "testMod",
    val authorTaskResult: AuthorTaskResult? = null,
    val isAuthorTaskRunning: Boolean = false,
    val notificationMessage: String? = null,
    val errorMessage: String? = null,
    /** A newer version installed and waiting for review before the workspaces move onto it. */
    val pendingUpdate: PendingUpdate? = null,
    /** Per workspace name: the mod lab's answer on the new versions, or "Checking…". */
    val updateChecks: Map<String, String> = emptyMap(),
    val applyingUpdate: Boolean = false,
    val compatibilityTargets: List<TargetDevice> = emptyList(),
)

@Stable
@Suppress("TooManyFunctions") // unified state holder for installed, marketplace, import, and author tools
class PluginManagerViewModel(
    private val installPluginUseCase: InstallPluginUseCase,
    private val pluginLifecycleUseCase: PluginLifecycleUseCase,
    private val authorProjectTrustUseCase: AuthorProjectTrustUseCase,
    private val marketplaceIndexPort: MarketplaceIndexPort,
    private val pluginInstallPort: PluginInstallPort,
    private val workspaceManager: WorkspaceManager? = null,
    private val workspaceUsage: PluginWorkspaceUsage? = null,
    private val modUpdates: ModUpdates? = null,
    private val dropCoordinator: WorkspaceDropCoordinator? = null,
    initialDestination: String = "installed",
    initialWorkspaceId: String? = null,
    initialPackageId: String? = null,
    private val targetRepository: TargetRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PluginManagerUiState(
            destination = PluginDestination.fromId(initialDestination),
            activeWorkspaceId = initialWorkspaceId,
            selectedPackageKey = initialPackageId,
        ),
    )
    val uiState: StateFlow<PluginManagerUiState> = _uiState.asStateFlow()

    init {
        // A mod bundle dropped on the window: shown on Import and inspected, never installed without review.
        dropCoordinator?.let { drop ->
            viewModelScope.launch {
                drop.pendingModBundle.collect { path ->
                    if (path != null) drop.takePendingModBundle()?.let(::openDroppedBundle)
                }
            }
        }
    }

    private fun openDroppedBundle(path: String) {
        selectDestination(PluginDestination.IMPORT)
        setImportPathInput(path)
        inspectImportPath(path)
    }

    private var installedRefresh: Job? = null

    init {
        refreshInstalled()
        observeCurrentWorkspace()
        viewModelScope.launch {
            targetRepository?.getAvailableTargets()?.collect { targets ->
                _uiState.update { it.copy(compatibilityTargets = targets) }
            }
        }
        viewModelScope.launch {
            val saved = marketplaceIndexPort.lastSource() ?: return@launch
            if (_uiState.value.marketplaceSource == null) {
                _uiState.update { it.copy(marketplaceSource = saved, marketplaceUrlInput = saved.url) }
                fetchMarketplace(saved, allowCache = true)
            }
        }
    }

    private fun observeCurrentWorkspace() {
        if (workspaceManager != null) {
            viewModelScope.launch {
                workspaceManager.currentWorkspace.collect { ws ->
                    if (ws != null && _uiState.value.activeWorkspaceId == null) {
                        _uiState.update { it.copy(activeWorkspaceId = ws.id) }
                    }
                }
            }
        }
    }

    fun selectDestination(destination: PluginDestination) {
        _uiState.update { it.copy(destination = destination, errorMessage = null, notificationMessage = null) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setActiveWorkspaceId(workspaceId: String) {
        _uiState.update { it.copy(activeWorkspaceId = workspaceId) }
    }

    fun selectPackage(packageKey: String?) {
        _uiState.update { it.copy(selectedPackageKey = packageKey) }
    }

    fun openDetails(record: InstalledRecord) {
        _uiState.update { it.copy(detailsRecord = record, isDetailsOpen = true) }
    }

    fun closeDetails() {
        _uiState.update { it.copy(isDetailsOpen = false, detailsRecord = null) }
    }

    fun dismissNotification() {
        _uiState.update { it.copy(notificationMessage = null, errorMessage = null) }
    }

    fun refreshInstalled() {
        installedRefresh?.cancel()
        _uiState.update { it.copy(isInstalledLoading = true) }
        installedRefresh = viewModelScope.launch {
            try {
                val records = pluginInstallPort.installed()
                val refs = packageReferences(records, workspaceUsage?.usersOf().orEmpty())
                coroutineContext.ensureActive()
                _uiState.update { it.copy(installedPackages = records, packageReferences = refs) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { it.copy(errorMessage = error.message ?: "Could not read installed plugins") }
            } finally {
                if (coroutineContext.isActive) _uiState.update { it.copy(isInstalledLoading = false) }
            }
        }
    }

    fun archivePackage(record: InstalledRecord) {
        viewModelScope.launch {
            when (val outcome = pluginLifecycleUseCase.archive(record.identity)) {
                is LifecycleOutcome.Applied -> {
                    refreshInstalled()
                    _uiState.update { it.copy(notificationMessage = "Archived '${record.identity.key}'") }
                }

                is LifecycleOutcome.Refused -> {
                    val err = outcome.report.errors.firstOrNull()?.message ?: "Archive refused"
                    _uiState.update { it.copy(errorMessage = err) }
                }
            }
        }
    }

    fun uninstallPackage(record: InstalledRecord) {
        viewModelScope.launch {
            // Read now, not from the list on screen: a workspace may have started using it since.
            val references = packageReferences(pluginInstallPort.installed(), workspaceUsage?.usersOf().orEmpty())[
                record.rowKey,
            ].orEmpty()
            when (val outcome = pluginLifecycleUseCase.uninstall(record.identity, references)) {
                is LifecycleOutcome.Applied -> {
                    refreshInstalled()
                    _uiState.update { it.copy(notificationMessage = "Uninstalled '${record.identity.key}'") }
                }

                is LifecycleOutcome.Refused -> {
                    val err = outcome.report.errors.firstOrNull()?.message ?: "Uninstall refused"
                    _uiState.update { it.copy(errorMessage = err) }
                }
            }
        }
    }

    fun setMarketplaceUrlInput(url: String) {
        _uiState.update { it.copy(marketplaceUrlInput = url) }
    }

    fun configureMarketplaceSource(label: String, url: String) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            _uiState.update {
                it.copy(
                    marketplaceFetchResult = IndexFetchResult.Failed(IndexFailure.InsecureSource),
                    errorMessage = "Marketplace source must be an HTTPS URL",
                )
            }
            return
        }
        val source = IndexSource(label = sourceLabel(label, trimmed), url = trimmed)
        _uiState.update { it.copy(marketplaceSource = source, marketplaceUrlInput = trimmed) }
        fetchMarketplace(source = source, allowCache = true)
    }

    /** The newest fetch: an older source answering later is dropped, never shown as the configured one. */
    private var fetchRequest = 0L

    fun fetchMarketplace(source: IndexSource? = _uiState.value.marketplaceSource, allowCache: Boolean = true) {
        if (source == null) return
        val request = ++fetchRequest
        viewModelScope.launch {
            _uiState.update { it.copy(isMarketplaceLoading = true, errorMessage = null) }
            val result = marketplaceIndexPort.fetch(source, allowCache)
            val entries = when (result) {
                is IndexFetchResult.Fetched -> result.doc.entries
                is IndexFetchResult.Cached -> result.doc.entries
                is IndexFetchResult.Failed -> emptyList()
            }
            if (request != fetchRequest) return@launch
            _uiState.update {
                it.copy(
                    isMarketplaceLoading = false,
                    marketplaceFetchResult = result,
                    marketplaceEntries = entries,
                )
            }
        }
    }

    fun startInstallFromMarketplace(entry: IndexEntry, trust: TrustDecision) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    installingPackageLabel = "${entry.publisher}:${entry.id}",
                    installState = InstallState.SourceSelected,
                )
            }
            val request = InstallRequest(
                sourceLabel = entry.packageUrl,
                expectedDigest = entry.contentDigest.ifBlank { null },
                trust = trust,
                fileSha256 = entry.fileSha256,
                expectedKey = "${entry.publisher}:${entry.id}",
                expectedVersion = entry.version,
            )
            installPluginUseCase(request).collect { state ->
                _uiState.update { it.copy(installState = state) }
                if (state is InstallState.Installed) {
                    afterInstall(state.record)
                } else if (state is InstallState.Failed) {
                    val err = state.report.errors.firstOrNull()?.message ?: "Installation failed"
                    _uiState.update { it.copy(errorMessage = err) }
                } else if (state is InstallState.Cancelled) {
                    val err = "Could not download ${entry.id} ${entry.version}, or it is not the file the source lists"
                    _uiState.update { it.copy(errorMessage = err) }
                }
            }
        }
    }

    /** After any install: a newer version some workspace would move onto is reviewed first, else applied. */
    private suspend fun afterInstall(record: InstalledPackage) {
        cancelUpdateChecks()
        val pending = pendingUpdate(record)
        val note = if (pending == null) "" else " · review the update"
        _uiState.update {
            it.copy(
                notificationMessage = "Installed '${record.publisher}:${record.id}' ${record.version}$note",
                pendingUpdate = pending,
                updateChecks = emptyMap(),
            )
        }
    }

    /** The review of [installed] when it is a newer version some workspace would move onto; null otherwise. */
    private suspend fun pendingUpdate(installed: InstalledPackage): PendingUpdate? {
        val updates = modUpdates ?: return null
        refreshInstalled()
        val all = pluginInstallPort.installed()
        return runCatchingCancellable {
            updates.pending(all, "${installed.publisher}:${installed.id}", installed.version)
        }.getOrNull()?.takeIf { p -> p.reviews.isNotEmpty() }
    }

    private val updateCheckJobs = mutableListOf<Job>()

    private fun cancelUpdateChecks() {
        updateCheckJobs.forEach { it.cancel() }
        updateCheckJobs.clear()
    }

    /** Runs the mod lab for [move]'s workspace on the new versions (nothing is saved). */
    fun checkUpdate(move: PluginWorkspaceUsage.PendingMove) {
        val updates = modUpdates
        val state = _uiState.value
        val review = state.pendingUpdate
        val busy = state.updateChecks[move.workspaceId] == CHECKING || state.applyingUpdate
        if (updates == null || review == null || move !in review.moves || busy) return
        _uiState.update { it.copy(updateChecks = it.updateChecks + (move.workspaceId to CHECKING)) }
        updateCheckJobs.removeAll { it.isCompleted }
        updateCheckJobs += viewModelScope.launch {
            val answer = runCatchingCancellable { updates.check(move) }.getOrElse { "Needs evidence · ${it.message}" }
            _uiState.update {
                val checks = it.updateChecks + (move.workspaceId to answer)
                if (it.pendingUpdate !== review) it else it.copy(updateChecks = checks)
            }
        }
    }

    /** Applies the reviewed locks. Installed versions stay available for workspaces that keep their pins. */
    fun applyUpdate() {
        val updates = modUpdates
        val state = _uiState.value
        val review = state.pendingUpdate
        val unchecked = review?.moves.orEmpty().any { state.updateChecks[it.workspaceId] in listOf(null, CHECKING) }
        if (updates == null || review == null || state.applyingUpdate || unchecked) return
        _uiState.update { it.copy(applyingUpdate = true, errorMessage = null) }
        viewModelScope.launch {
            val result = runCatchingCancellable { updates.apply(review, pluginInstallPort.installed()) }
            _uiState.update {
                result.fold(
                    onSuccess = { reports ->
                        it.copy(
                            applyingUpdate = false,
                            pendingUpdate = null,
                            updateChecks = emptyMap(),
                            notificationMessage = reports.joinToString("\n"),
                        )
                    },
                    onFailure = { error ->
                        it.copy(applyingUpdate = false, errorMessage = error.message ?: "Could not apply mod update")
                    },
                )
            }
            if (result.isSuccess) refreshInstalled()
        }
    }

    /** Leaves the workspaces on the versions they use; the new one stays installed for later. */
    fun dismissUpdate() {
        if (_uiState.value.applyingUpdate) return
        cancelUpdateChecks()
        _uiState.update { it.copy(pendingUpdate = null, updateChecks = emptyMap()) }
    }

    /** The newest inspection: an older one finishing later is discarded, never shown for the new path. */
    private var inspectRequest = 0L

    /** Deletes the copy made for the inspection on screen (the install makes its own from the picked file). */
    private fun discardInspected() {
        val copy = _uiState.value.importQuarantinedPath ?: return
        viewModelScope.launch { pluginInstallPort.discard(java.nio.file.Path.of(copy)) }
    }

    fun setImportPathInput(path: String) {
        inspectRequest++
        discardInspected()
        _uiState.update {
            it.copy(
                importPathInput = path,
                importQuarantinedPath = null,
                importInspection = null,
                isLegacyUnsupportedFormat = false,
                legacyFormatName = null,
                installState = null,
            )
        }
    }

    fun inspectImportPath(path: String) {
        val trimmed = path.trim()
        if (trimmed.isBlank()) return

        val lower = trimmed.lowercase()
        val isLegacy = lower.endsWith(".sh") ||
            lower.endsWith(".bash") ||
            lower.endsWith(".patch") ||
            lower.contains("customize.sh") ||
            (!lower.endsWith(".zip") && !lower.endsWith(".lti-mod.zip"))

        if (isLegacy) {
            val fileName = trimmed.substringAfterLast('/').substringAfterLast('\\')
            _uiState.update {
                it.copy(
                    isLegacyUnsupportedFormat = true,
                    legacyFormatName = fileName,
                    importInspection = null,
                    importQuarantinedPath = null,
                )
            }
            return
        }

        _uiState.update { it.copy(isLegacyUnsupportedFormat = false) }
        val request = ++inspectRequest
        viewModelScope.launch {
            val quarantined = pluginInstallPort.quarantine(trimmed)
            if (quarantined == null) {
                if (request == inspectRequest) {
                    _uiState.update { it.copy(errorMessage = "Could not access or quarantine package at: $trimmed") }
                }
                return@launch
            }
            val inspection = pluginInstallPort.inspect(quarantined)
            if (request != inspectRequest) return@launch pluginInstallPort.discard(quarantined)
            discardInspected()
            _uiState.update {
                it.copy(
                    importQuarantinedPath = quarantined.toString(),
                    importInspection = inspection,
                )
            }
        }
    }

    fun dismissLegacyFormatWarning() {
        _uiState.update { it.copy(isLegacyUnsupportedFormat = false, legacyFormatName = null) }
    }

    fun confirmImportInstall(trust: TrustDecision) {
        // The picked file itself, held to the inspected content by its digest: a file changed since (or an
        // inspection of another one) fails the check instead of installing something else.
        val path = _uiState.value.importPathInput.trim()
        if (path.isBlank()) return
        val inspection = _uiState.value.importInspection
        val expectedDigest = inspection?.identity?.contentDigest
        discardInspected()
        _uiState.update { it.copy(importQuarantinedPath = null) }
        viewModelScope.launch {
            val label = inspection?.identity?.key ?: path
            _uiState.update {
                it.copy(installingPackageLabel = label, installState = InstallState.SourceSelected)
            }
            val request = InstallRequest(sourceLabel = path, expectedDigest = expectedDigest, trust = trust)
            installPluginUseCase(request).collect { state ->
                _uiState.update { it.copy(installState = state) }
                if (state is InstallState.Installed) {
                    _uiState.update { it.copy(importQuarantinedPath = null, importInspection = null) }
                    afterInstall(state.record)
                } else if (state is InstallState.Failed) {
                    val err = state.report.errors.firstOrNull()?.message ?: "Import install failed"
                    _uiState.update { it.copy(errorMessage = err) }
                }
            }
        }
    }

    /** The newest trust check: one for a path edited since is dropped, never shown for the new path. */
    private var trustRequest = 0L

    fun setAuthorProjectPathInput(path: String) {
        trustRequest++
        _uiState.update { it.copy(authorProjectPathInput = path, authorTrustCheck = null) }
    }

    fun checkAuthorProject(projectPath: String) {
        val trimmed = projectPath.trim()
        if (trimmed.isBlank()) return
        val request = ++trustRequest
        viewModelScope.launch {
            val check = authorProjectTrustUseCase.check(trimmed)
            if (request != trustRequest) return@launch
            _uiState.update {
                it.copy(authorProjectPathInput = trimmed, authorTrustCheck = check)
            }
        }
    }

    fun approveAuthorProject(sdkVersion: String = "1.0.0", generatorEntry: String = "") {
        val path = _uiState.value.authorProjectPathInput
        if (path.isBlank()) return
        viewModelScope.launch {
            val project = AuthorProject(
                path = path,
                fingerprint = "",
                sdkVersion = sdkVersion,
                generatorEntry = generatorEntry,
            )
            authorProjectTrustUseCase.approve(project)
            val check = authorProjectTrustUseCase.check(path)
            _uiState.update {
                it.copy(
                    authorTrustCheck = if (it.authorProjectPathInput == path) check else it.authorTrustCheck,
                    notificationMessage = "Author project approved for execution",
                )
            }
        }
    }

    fun revokeAuthorProject(projectPath: String = _uiState.value.authorProjectPathInput) {
        if (projectPath.isBlank()) return
        viewModelScope.launch {
            authorProjectTrustUseCase.revoke(projectPath)
            val check = authorProjectTrustUseCase.check(projectPath)
            _uiState.update {
                it.copy(
                    authorTrustCheck = if (it.authorProjectPathInput == projectPath) check else it.authorTrustCheck,
                    notificationMessage = "Author project trust revoked",
                )
            }
        }
    }

    fun selectAuthorTask(task: String) {
        _uiState.update {
            if (it.isAuthorTaskRunning) return@update it
            it.copy(
                authorSelectedTask = task,
                authorTaskResult = null,
            )
        }
    }

    fun runAuthorTask(task: String = _uiState.value.authorSelectedTask, timeoutMs: Long = 60000L) {
        val path = _uiState.value.authorProjectPathInput
        if (path.isBlank() || _uiState.value.isAuthorTaskRunning) return
        // Set before the task starts: no other task can be picked while this one has no result yet.
        _uiState.update { it.copy(isAuthorTaskRunning = true, authorTaskResult = null) }
        viewModelScope.launch {
            val project = AuthorProject(
                path = path,
                fingerprint = "",
                sdkVersion = "1.0.0",
                generatorEntry = "",
            )
            // A task that cannot even start (no wrapper, not executable) is a failed result, never a stuck spinner.
            val result = try {
                authorProjectTrustUseCase.runTask(project, task, timeoutMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isAuthorTaskRunning = false) }
                throw e
            } catch (e: Exception) {
                AuthorTaskResult.Failed(exitCode = -1, diagnostics = emptyList(), stderr = e.message ?: e.toString())
            }
            _uiState.update {
                it.copy(isAuthorTaskRunning = false, authorTaskResult = result)
            }
        }
    }
}

/** A source's name: the one given, else `owner/repo` for a GitHub repository, else the host. */
internal fun sourceLabel(given: String, url: String): String {
    if (given.isNotBlank() && given != "Custom") return given
    val path = url.substringAfter("://").split('/')
    val host = path.first().lowercase().removePrefix("www.")
    return if (host == "github.com" && path.size >= 3) "${path[1]}/${path[2].removeSuffix(".git")}" else host
}
