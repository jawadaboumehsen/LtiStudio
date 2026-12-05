/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.configuration

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.MetadataOwnershipSource
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PartitionRule
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SupportedArchiveRole
import org.ide.lti.core.model.profile.SupportedBuildSpec
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import java.util.UUID

enum class ProfilesLibraryTab(val title: String) {
    ROM_MODDING("ROM Modding"),
    ROM_PORTING("ROM Porting"),
}

@Immutable
data class ProfilesLibraryUiState(
    val activeTab: ProfilesLibraryTab = ProfilesLibraryTab.ROM_MODDING,
    val moddingProfiles: List<RomModdingProfile> = DefaultProfileCatalog.DEFAULT_MODDING_PROFILES,
    val portingProfiles: List<RomPortingProfile> = DefaultProfileCatalog.DEFAULT_PORTING_PROFILES,
    val selectedModdingId: String = DefaultProfileCatalog.PQ84P01_MODDING_PROFILE_ID,
    val selectedPortingId: String = DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID,
    val editingModding: RomModdingProfile? = DefaultProfileCatalog.PQ84P01_MODDING,
    val editingPorting: RomPortingProfile? = DefaultProfileCatalog.P3S_TO_ESSI_PORTING,
    val exportedJsonPreview: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Stable
class ProfilesLibraryViewModel(private val profileRepository: RomProfileRepository? = null) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfilesLibraryUiState())
    val uiState: StateFlow<ProfilesLibraryUiState> = _uiState.asStateFlow()

    init {
        profileRepository?.let { repo ->
            viewModelScope.launch {
                repo.moddingProfiles.collectLatest { list ->
                    _uiState.update { state ->
                        val selectedId = list.firstOrNull { it.id == state.selectedModdingId }?.id
                            ?: list.firstOrNull()?.id.orEmpty()
                        val selected = list.firstOrNull { it.id == selectedId }
                        state.copy(
                            moddingProfiles = list,
                            selectedModdingId = selectedId,
                            editingModding = selected ?: state.editingModding,
                        )
                    }
                }
            }
            viewModelScope.launch {
                repo.portingProfiles.collectLatest { list ->
                    _uiState.update { state ->
                        val selectedId = list.firstOrNull { it.id == state.selectedPortingId }?.id
                            ?: list.firstOrNull()?.id.orEmpty()
                        val selected = list.firstOrNull { it.id == selectedId }
                        state.copy(
                            portingProfiles = list,
                            selectedPortingId = selectedId,
                            editingPorting = selected ?: state.editingPorting,
                        )
                    }
                }
            }
        }
    }

    fun selectTab(tab: ProfilesLibraryTab) {
        _uiState.update { it.copy(activeTab = tab, errorMessage = null, exportedJsonPreview = null) }
    }

    fun selectModdingProfile(id: String) {
        val found = _uiState.value.moddingProfiles.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(selectedModdingId = id, editingModding = found, errorMessage = null) }
    }

    fun selectPortingProfile(id: String) {
        val found = _uiState.value.portingProfiles.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(selectedPortingId = id, editingPorting = found, errorMessage = null) }
    }

    fun updateEditingModding(updated: RomModdingProfile) {
        _uiState.update { it.copy(editingModding = updated, errorMessage = null) }
    }

    fun updateEditingPorting(updated: RomPortingProfile) {
        _uiState.update { it.copy(editingPorting = updated, errorMessage = null) }
    }

    fun createNewModdingProfile() {
        val id = "mod-${UUID.randomUUID().toString().take(8)}"
        val created = RomModdingProfile(
            id = id,
            name = "Custom Modding Profile",
            description = "Custom stock ROM modification profile",
            revision = 1,
            targetDeviceId = "custom",
            targetModel = "SM-CUSTOM",
            codename = "custom",
            socPlatform = "Custom SoC",
            allowedRegions = listOf("GLOBAL"),
            targetPartitions = listOf("system", "vendor", "product", "odm"),
            bootPartitions = listOf("boot", "dtbo", "vendor_boot"),
        )
        viewModelScope.launch {
            val saved = profileRepository?.saveModdingProfile(created, bumpRevision = false) ?: created
            _uiState.update {
                it.copy(
                    activeTab = ProfilesLibraryTab.ROM_MODDING,
                    selectedModdingId = saved.id,
                    editingModding = saved,
                    statusMessage = "Created modding profile '${saved.name}'",
                )
            }
        }
    }

    fun createDraftPortingProfile() {
        val id = "port-draft-${UUID.randomUUID().toString().take(8)}"
        val draft = RomPortingProfile(
            id = id,
            name = "Draft Porting Profile (Unfamiliar Pair)",
            description = "Draft pairing ready for immediate read-only compatibility analysis.",
            revision = 1,
            isDraft = true,
            targetDeviceId = "draft-target",
            targetModel = "TARGET-MODEL",
            targetCodename = "target",
            targetPlatform = "unknown-soc",
            supportedTargetBuilds = listOf(
                SupportedBuildSpec(
                    model = "TARGET-MODEL",
                    regionOrCsc = "GLOBAL",
                    androidVersion = 15,
                    apiLevel = 35,
                    buildId = "DRAFT_TARGET",
                    role = SupportedArchiveRole.TARGET_STOCK,
                ),
            ),
            donorModel = "DONOR-MODEL",
            donorDeviceName = "Donor Device",
            donorFirmwareFamily = "donor-ssi",
            supportedDonorBuilds = listOf(
                SupportedBuildSpec(
                    model = "DONOR-MODEL",
                    regionOrCsc = "GLOBAL",
                    androidVersion = 16,
                    apiLevel = 36,
                    buildId = "DRAFT_DONOR",
                    role = SupportedArchiveRole.DONOR_STOCK,
                ),
            ),
            systemExtLayout = SystemExtLayoutRule.AUTO,
            partitionRules = listOf(
                PartitionRule(
                    partition = "system",
                    origin = PartitionOrigin.DONOR,
                    mountPath = "/",
                    metadataSource = MetadataOwnershipSource.DONOR_SIDECAR,
                ),
                PartitionRule(
                    partition = "product",
                    origin = PartitionOrigin.DONOR,
                    mountPath = "/product",
                    metadataSource = MetadataOwnershipSource.DONOR_SIDECAR,
                ),
                PartitionRule(
                    partition = "vendor",
                    origin = PartitionOrigin.TARGET,
                    mountPath = "/vendor",
                    metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                ),
                PartitionRule(
                    partition = "odm",
                    origin = PartitionOrigin.TARGET,
                    mountPath = "/odm",
                    metadataSource = MetadataOwnershipSource.TARGET_SIDECAR,
                ),
            ),
        )
        viewModelScope.launch {
            val saved = profileRepository?.savePortingProfile(draft, bumpRevision = false) ?: draft
            _uiState.update {
                it.copy(
                    activeTab = ProfilesLibraryTab.ROM_PORTING,
                    selectedPortingId = saved.id,
                    editingPorting = saved,
                    statusMessage = "Created draft porting profile — analyzer ready immediately.",
                )
            }
        }
    }

    fun duplicateSelected() {
        val state = _uiState.value
        viewModelScope.launch {
            when (state.activeTab) {
                ProfilesLibraryTab.ROM_MODDING -> {
                    val dup = profileRepository?.duplicateModdingProfile(state.selectedModdingId)
                    if (dup != null) {
                        _uiState.update {
                            it.copy(
                                selectedModdingId = dup.id,
                                editingModding = dup,
                                statusMessage = "Duplicated '${dup.name}' (rev 1)",
                            )
                        }
                    }
                }

                ProfilesLibraryTab.ROM_PORTING -> {
                    val dup = profileRepository?.duplicatePortingProfile(state.selectedPortingId)
                    if (dup != null) {
                        _uiState.update {
                            it.copy(
                                selectedPortingId = dup.id,
                                editingPorting = dup,
                                statusMessage = "Duplicated '${dup.name}' (rev 1)",
                            )
                        }
                    }
                }
            }
        }
    }

    fun saveSelectedAsNewRevision() {
        val state = _uiState.value
        viewModelScope.launch {
            when (state.activeTab) {
                ProfilesLibraryTab.ROM_MODDING -> {
                    val draft = state.editingModding ?: return@launch
                    val saved = profileRepository?.saveModdingProfile(draft, bumpRevision = true) ?: draft
                    _uiState.update {
                        it.copy(
                            editingModding = saved,
                            statusMessage = "Saved '${saved.name}' revision ${saved.revision}",
                        )
                    }
                }

                ProfilesLibraryTab.ROM_PORTING -> {
                    val draft = state.editingPorting ?: return@launch
                    val saved = profileRepository?.savePortingProfile(draft, bumpRevision = true) ?: draft
                    _uiState.update {
                        it.copy(
                            editingPorting = saved,
                            statusMessage = "Saved '${saved.name}' revision ${saved.revision}",
                        )
                    }
                }
            }
        }
    }

    fun exportSelectedJson() {
        val state = _uiState.value
        viewModelScope.launch {
            runCatching {
                when (state.activeTab) {
                    ProfilesLibraryTab.ROM_MODDING ->
                        profileRepository?.exportProfileJson(state.selectedModdingId, ProfileKind.MODDING)
                    ProfilesLibraryTab.ROM_PORTING ->
                        profileRepository?.exportProfileJson(state.selectedPortingId, ProfileKind.PORTING)
                }.orEmpty()
            }.onSuccess { exported ->
                _uiState.update {
                    it.copy(
                        exportedJsonPreview = exported,
                        statusMessage = "Exported declarative profile JSON (signing keys & credentials excluded).",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Export failed") }
            }
        }
    }

    fun importProfileJson(jsonText: String) {
        viewModelScope.launch {
            runCatching {
                requireNotNull(profileRepository?.importProfileJson(jsonText)) { "Profile repository unavailable" }
            }.onSuccess { ref ->
                val tab = when (ref.kind) {
                    ProfileKind.MODDING -> ProfilesLibraryTab.ROM_MODDING
                    ProfileKind.PORTING -> ProfilesLibraryTab.ROM_PORTING
                }
                _uiState.update { state ->
                    val modId = if (ref.kind == ProfileKind.MODDING) ref.profileId else state.selectedModdingId
                    val portId = if (ref.kind == ProfileKind.PORTING) ref.profileId else state.selectedPortingId
                    state.copy(
                        activeTab = tab,
                        selectedModdingId = modId,
                        selectedPortingId = portId,
                        statusMessage = "Imported declarative profile '${ref.profileName}' (rev ${ref.revision})",
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "Import failed: ${err.message}") }
            }
        }
    }

    fun dismissExportPreview() {
        _uiState.update { it.copy(exportedJsonPreview = null) }
    }
}
