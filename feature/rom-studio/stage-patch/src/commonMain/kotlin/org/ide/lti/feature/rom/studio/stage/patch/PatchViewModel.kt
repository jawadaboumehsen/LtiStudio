/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.patch

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.stages.Preflight
import org.ide.lti.core.domain.pipeline.toolkit.RefusalException
import org.ide.lti.core.domain.plugin.InstalledRecord
import org.ide.lti.core.domain.plugin.LockResult
import org.ide.lti.core.domain.plugin.ModLab
import org.ide.lti.core.domain.plugin.PluginCatalogPort
import org.ide.lti.core.domain.plugin.PluginDependencyResolver
import org.ide.lti.core.domain.plugin.PluginInstallPort
import org.ide.lti.core.domain.plugin.incompatibility
import org.ide.lti.core.domain.plugin.key
import org.ide.lti.core.domain.plugin.newestPerPlugin
import org.ide.lti.core.domain.plugin.toInstalledPackage
import org.ide.lti.core.domain.repository.target.TargetRepository
import org.ide.lti.core.domain.workbench.ContentWorkbench
import org.ide.lti.core.domain.workspace.StageSettingsSync
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.plugin.PluginPlanTemplate
import org.ide.lti.core.model.target.DefaultTargetCatalog
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.CustomizationSettings
import org.ide.lti.core.model.workspace.PluginLockfileEntry

/** The installed plugins and the plans of those the workspace enables; empty until loaded. */
@Immutable
data class PatchFacts(
    val loaded: Boolean = false,
    val installed: List<InstalledRecord> = emptyList(),
    /** Plan templates by `publisher:id`, for the enabled plugins. */
    val plans: Map<String, PluginPlanTemplate> = emptyMap(),
    /** Why the last enable/disable was refused (a missing dependency, a conflict), or null. */
    val lockError: String? = null,
    /** Plugins made for another device or firmware, by `publisher:id`: "is made for …, not …". */
    val incompatible: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val loadError: String? = null,
    val installedVersions: List<InstalledRecord> = installed,
    val plansLoading: Boolean = false,
    val compatibilityTargets: List<TargetDevice> = emptyList(),
) {
    val canChangePlugins: Boolean get() = loaded && !loading && loadError == null
}

@Stable
class PatchViewModel(
    val workspaceId: String,
    initialSettings: CustomizationSettings? = null,
    private val store: WorkspaceSettingsStore? = null,
    private val plugins: PluginInstallPort? = null,
    private val catalog: PluginCatalogPort? = null,
    private val content: ContentWorkbench? = null,
    private val preflight: Preflight? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val targetRepository: TargetRepository? = null,
) : ViewModel() {

    private val _lab = MutableStateFlow(LabState())
    private var labJob: Job? = null
    private var refreshJob: Job? = null
    private val toggles = Mutex()

    /** The mod lab's last answer: each enabled mod's operations checked against the assembled tree. */
    val lab: StateFlow<LabState> = _lab.asStateFlow()

    /**
     * Checks every operation of the enabled mods together, as the build would apply them; nothing is written. With
     * [decode], APK/JAR edits are applied to their decoded packages too.
     */
    fun checkTogether(decode: Boolean = false) {
        val checks = preflight ?: return
        val checkedSettings = settings.value
        labJob?.cancel()
        labJob = viewModelScope.launch {
            _lab.value = LabState(checking = true)
            val result = try {
                val saved = store?.current(workspaceId)
                if (saved == null || saved.customization == checkedSettings) {
                    checkSavedWorkspace(checks, saved, decode)
                } else {
                    LabState(error = "The patch settings haven’t been saved yet. Try again after they save.")
                }
            } catch (e: RefusalException) {
                LabState(error = "${e.refusal.cause} ${e.refusal.nextStep}")
            } catch (e: IllegalStateException) {
                LabState(error = e.message ?: "The check failed")
            }
            ensureActive()
            if (settings.value == checkedSettings) _lab.value = result
        }
    }

    private suspend fun checkSavedWorkspace(
        checks: Preflight,
        saved: ConfigurationSnapshot?,
        decode: Boolean,
    ): LabState {
        val checkedDevice = store?.device(workspaceId)
        val result = checks.lab(workspaceId, with = saved, decode = decode)
        val current = store?.current(workspaceId)
        return if (current?.acquisition?.firmware == saved?.acquisition?.firmware &&
            store?.device(workspaceId) == checkedDevice
        ) {
            LabState(result = result)
        } else {
            LabState()
        }
    }

    private val _scriptCheck = MutableStateFlow<Map<String, String>>(emptyMap())

    /** The last check of each script by name: `ok`, or the shell's syntax error. */
    val scriptCheck: StateFlow<Map<String, String>> = _scriptCheck.asStateFlow()

    /** Runs `sh -n` on [name]'s content as the build does before running any script. */
    fun checkScript(name: String) {
        val workbench = content ?: return
        val script = settings.value.scripts.firstOrNull { it.name == name } ?: return
        viewModelScope.launch {
            val result = try {
                workbench.checkScript(workspaceId, script.content) ?: "ok"
            } catch (e: RefusalException) {
                "${e.refusal.cause} ${e.refusal.nextStep}"
            }
            // A check of content edited since says nothing about what is on screen now.
            val unchanged = settings.value.scripts.firstOrNull { it.name == name }?.content == script.content
            if (unchanged) _scriptCheck.update { it + (name to result) }
        }
    }

    val targetDevice: TargetDevice = DefaultTargetCatalog.PQ84P01_DEFAULT

    private val sync = StageSettingsSync(
        scope = viewModelScope,
        workspaceId = workspaceId,
        store = store,
        initial = initialSettings ?: CustomizationSettings(),
        read = { it.customization },
        write = { snapshot, value -> snapshot.copy(customization = value) },
    )

    val settingsLoading: StateFlow<Boolean> = sync.loading
    val settings: StateFlow<CustomizationSettings> = sync.settings

    /** Why the last automatic save failed (for example while a build runs), or null. */
    val saveError: StateFlow<String?> = sync.saveError

    /** The workspace's own device once loaded; null until then. */
    val device: StateFlow<TargetDevice?> = sync.device

    private val _facts = MutableStateFlow(PatchFacts())
    val facts: StateFlow<PatchFacts> = _facts.asStateFlow()

    init {
        viewModelScope.launch {
            targetRepository?.getAvailableTargets()?.collect { targets ->
                _facts.update { it.copy(compatibilityTargets = targets) }
            }
        }
        // The saved settings load after this view model starts.
        viewModelScope.launch {
            settings.collect {
                resetLab()
            }
        }
        viewModelScope.launch {
            // A plugin's plan can change while its ID stays enabled.
            settings.map { it.enabledPackages to it.lockfile }.distinctUntilChanged().collectLatest { key ->
                _facts.update { it.copy(plans = emptyMap(), plansLoading = true) }
                val plans = runCatchingCancellable { plansOf(settings.value) }
                val latest = settings.value
                if (key != (latest.enabledPackages to latest.lockfile)) return@collectLatest
                plans.onSuccess { loaded -> _facts.update { it.copy(plans = loaded, plansLoading = false) } }
                    .onFailure { failure ->
                        val errorMsg = failure.message ?: "Could not read mod plans"
                        _facts.update { it.copy(plansLoading = false, lockError = errorMsg) }
                    }
            }
        }
        // Compatibility is with the device and firmware as they are saved, not as they were at the last Refresh.
        viewModelScope.launch {
            val saves = store?.changes?.filter { it == workspaceId }?.map { } ?: emptyFlow()
            merge(device.map { }, saves).collectLatest {
                resetLab()
                val installed = _facts.value.installed
                val incompatible = incompatibleOf(installed)
                _facts.update { if (it.installed == installed) it.copy(incompatible = incompatible) else it }
            }
        }
    }

    fun updateSettings(updated: CustomizationSettings) {
        val before = settings.value.scripts.associate { it.name to it.content }
        val after = updated.scripts.associate { it.name to it.content }
        _scriptCheck.update { checks -> checks.filterKeys { before[it] == after[it] } }
        sync.update(updated)
    }

    fun refresh() {
        val port = plugins ?: return
        refreshJob?.cancel()
        _facts.update { it.copy(loading = true, loadError = null) }
        refreshJob = viewModelScope.launch {
            runCatchingCancellable {
                val usable = port.installed().filter { !it.revoked && !it.archived }
                val installed = newestPerPlugin(usable, { it.key }) { it.identity.version }
                val incompatible = incompatibleOf(installed)
                ensureActive()
                val selected = settings.value
                val plans = plansOf(selected)
                val latest = settings.value
                val samePackages = selected.enabledPackages == latest.enabledPackages
                val sameSelection = samePackages && selected.lockfile == latest.lockfile
                if (sameSelection && _facts.value.plans != plans) resetLab()
                _facts.update {
                    it.copy(
                        loaded = true,
                        loading = false,
                        installed = installed,
                        installedVersions = usable,
                        plans = if (sameSelection) plans else it.plans,
                        incompatible = incompatible,
                    )
                }
            }.onFailure { failure ->
                _facts.update {
                    it.copy(loading = false, loadError = failure.message ?: "Could not read installed plugins")
                }
            }
        }
    }

    /**
     * Enables or disables `publisher:id`. The enabled list is re-locked against the installed plugins, which
     * adds dependencies (before what needs them) and refuses missing or conflicting ones.
     */
    fun toggle(key: String) {
        if (!_facts.value.canChangePlugins) return
        viewModelScope.launch { toggles.withLock { toggleSelected(key) } }
    }

    private suspend fun toggleSelected(key: String) {
        if (!_facts.value.canChangePlugins) return
        val current = settings.value
        val enabled = current.enabledPackages.map { id -> current.lockedEntry(id)?.packageKey ?: id }
        val packageKey = current.lockedEntry(key)?.packageKey ?: key
        val why = _facts.value.incompatible[packageKey]?.takeIf { packageKey !in enabled }
        if (why != null) {
            _facts.update { it.copy(lockError = "${nameOf(packageKey, it.installed)} $why") }
        } else {
            val wanted = if (packageKey in enabled) enabled - packageKey else enabled + packageKey
            val installed = candidatesFor(current)
            val locked = withContext(computeDispatcher) {
                val packages = installed.map { it.toInstalledPackage() }
                // Keep the chosen order whenever the dependency graph allows it.
                PluginDependencyResolver.lock(wanted, packages, requestedOrder = wanted)
                    .takeIf { it is LockResult.Locked } ?: PluginDependencyResolver.lock(wanted, packages, emptyList())
            }
            val latest = settings.value
            val isModified = latest.enabledPackages != current.enabledPackages ||
                latest.lockfile != current.lockfile ||
                !_facts.value.canChangePlugins ||
                candidatesFor(latest) != installed
            if (isModified) {
                _facts.update {
                    it.copy(lockError = "The mod selection changed while checking dependencies. Try again.")
                }
            } else {
                when (val result = locked) {
                    is LockResult.Rejected -> _facts.update {
                        it.copy(
                            lockError = result.report.errors.joinToString("; ") { err -> err.message },
                        )
                    }

                    is LockResult.Locked -> {
                        val ordered = result.lockfile.entries.map { "${it.publisher}:${it.id}" }
                        val updated = latest.copy(enabledPackages = ordered, lockfile = result.lockfile)
                        updateSettings(updated)
                        _facts.update {
                            it.copy(
                                // Disabling a dependency of an enabled plugin does nothing: the lock adds it back.
                                lockError = if (packageKey !in wanted && packageKey in ordered) {
                                    neededBy(packageKey, installed, ordered)
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    /** The workspace's device and firmware against each plugin's plan; nothing while either is unknown. */
    private suspend fun incompatibleOf(installed: List<InstalledRecord>): Map<String, String> {
        val targetObj = runCatchingCancellable { store?.device(workspaceId) }.getOrNull()
        val device = targetObj?.codename ?: return emptyMap()
        val snapshot = runCatchingCancellable { store?.current(workspaceId) }.getOrNull()
        val firmware = snapshot?.acquisition?.firmware?.version
        val androidVersion = runCatchingCancellable { store?.effectiveAndroidVersion(workspaceId) }
            .getOrNull()
            .orEmpty()
            .ifBlank { snapshot?.acquisition?.firmware?.androidVersion.orEmpty() }
        val platform = targetObj.socPlatform
        val current = settings.value
        val pins = current.enabledPackages.mapNotNull(current::lockedEntry).associateBy { it.packageKey }
        return withContext(ioDispatcher) {
            installed.mapNotNull { record ->
                ensureActive()
                val version = pins[record.key]?.version ?: record.identity.version
                val plan = catalog?.templateFor(record.identity.publisher, record.identity.id, version)
                plan?.let {
                    incompatibility(
                        template = it,
                        device = device,
                        firmware = firmware.orEmpty(),
                        androidVersion = androidVersion,
                        platform = platform,
                    )
                }?.let { record.key to it }
            }.toMap()
        }
    }

    private fun nameOf(key: String, installed: List<InstalledRecord>): String =
        installed.firstOrNull { it.key == key }?.displayName?.takeIf { it.isNotBlank() } ?: key

    /** "Keybox imitation is needed by Play Integrity fixes; disable that first." */
    private fun neededBy(key: String, installed: List<InstalledRecord>, enabled: List<String>): String {
        fun name(k: String) = nameOf(k, installed)
        val users = installed.filter { record ->
            record.key in enabled && record.dependencies.any { "${it.publisher}:${it.id}" == key }
        }
        val who = users.joinToString { name(it.key) }.ifBlank { "another enabled plugin" }
        return "${name(key)} is needed by $who; disable that first."
    }

    private fun candidatesFor(current: CustomizationSettings): List<InstalledRecord> {
        val pins = current.enabledPackages.mapNotNull(current::lockedEntry).associateBy { it.packageKey }
        val unpinned = _facts.value.installed.filter { it.key !in pins }
        val pinned = _facts.value.installedVersions.filter { record ->
            val pin = pins[record.key] ?: return@filter false
            record.matches(pin)
        }
        return unpinned + pinned
    }

    private suspend fun plansOf(settings: CustomizationSettings): Map<String, PluginPlanTemplate> =
        withContext(ioDispatcher) {
            val source = catalog ?: return@withContext emptyMap()
            settings.enabledPackages.mapNotNull { key ->
                ensureActive()
                val entry = settings.lockedEntry(key) ?: return@mapNotNull null
                val digest = source.contentDigestFor(entry.publisher, entry.id, entry.version).orEmpty()
                if (entry.contentDigest.isNotEmpty() && digest.isNotEmpty() && digest != entry.contentDigest) {
                    return@mapNotNull null
                }
                source.templateFor(entry.publisher, entry.id, entry.version)?.let { key to it }
            }.toMap()
        }

    private fun resetLab() {
        labJob?.cancel()
        _lab.value = LabState()
    }
}

internal fun CustomizationSettings.lockedEntry(key: String): PluginLockfileEntry? =
    lockfile.entries.firstOrNull { it.packageKey == key || it.id == key }

internal val PluginLockfileEntry.packageKey: String get() = "$publisher:$id"

internal fun InstalledRecord.matches(pin: PluginLockfileEntry): Boolean = key == pin.packageKey &&
    identity.version == pin.version && (pin.contentDigest.isEmpty() || identity.contentDigest == pin.contentDigest)

/** The mod lab on screen: checking, its [result], or why it could not run. */
@Immutable
data class LabState(val checking: Boolean = false, val result: ModLab? = null, val error: String? = null)
