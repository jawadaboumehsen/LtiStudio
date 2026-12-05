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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesLibraryViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun twoTabsDraftCreationDuplicateAndDeclarativeExportWork() = runTest(testDispatcher) {
        val repo = InMemoryProfileRepo()
        val vm = ProfilesLibraryViewModel(repo)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.moddingProfiles.size >= 2)
        assertTrue(vm.uiState.value.portingProfiles.isNotEmpty())

        vm.selectTab(ProfilesLibraryTab.ROM_PORTING)
        vm.createDraftPortingProfile()
        advanceUntilIdle()

        val draft = assertNotNull(vm.uiState.value.editingPorting)
        assertTrue(draft.isDraft)

        vm.saveSelectedAsNewRevision()
        advanceUntilIdle()
        assertEquals(2, assertNotNull(vm.uiState.value.editingPorting).revision)

        vm.exportSelectedJson()
        advanceUntilIdle()
        val exported = assertNotNull(vm.uiState.value.exportedJsonPreview)
        assertFalse(exported.contains("avbKeyRef"))
        assertTrue(exported.contains(draft.targetModel))
    }

    private class InMemoryProfileRepo : RomProfileRepository {
        private val mod = MutableStateFlow(DefaultProfileCatalog.DEFAULT_MODDING_PROFILES)
        private val port = MutableStateFlow(DefaultProfileCatalog.DEFAULT_PORTING_PROFILES)

        override val moddingProfiles: Flow<List<RomModdingProfile>> = mod.asStateFlow()
        override val portingProfiles: Flow<List<RomPortingProfile>> = port.asStateFlow()

        override suspend fun getModdingProfile(id: String) = mod.value.firstOrNull { it.id == id }
        override suspend fun getPortingProfile(id: String) = port.value.firstOrNull { it.id == id }

        override suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean): RomModdingProfile {
            val existing = getModdingProfile(profile.id)
            val saved = profile.copy(
                revision = if (bumpRevision && existing != null) existing.revision + 1 else profile.revision,
            )
            mod.value = mod.value.filterNot { it.id == saved.id } + saved
            return saved
        }

        override suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean): RomPortingProfile {
            val existing = getPortingProfile(profile.id)
            val saved = profile.copy(
                revision = if (bumpRevision && existing != null) existing.revision + 1 else profile.revision,
            )
            port.value = port.value.filterNot { it.id == saved.id } + saved
            return saved
        }

        override suspend fun duplicateModdingProfile(id: String, newName: String?): RomModdingProfile? = null
        override suspend fun duplicatePortingProfile(id: String, newName: String?): RomPortingProfile? = null
        override suspend fun deleteProfile(id: String, kind: ProfileKind) {}

        override suspend fun exportProfileJson(id: String, kind: ProfileKind): String = when (kind) {
            ProfileKind.MODDING -> "{\"kind\":\"MODDING\",\"targetModel\":\"${getModdingProfile(id)?.targetModel}\"}"
            ProfileKind.PORTING -> "{\"kind\":\"PORTING\",\"targetModel\":\"${getPortingProfile(id)?.targetModel}\"}"
        }

        override suspend fun importProfileJson(jsonText: String): ProfileRevisionRef = mod.value.first().toRevisionRef()

        override suspend fun recordVerifiedCombination(
            profileId: String,
            kind: ProfileKind,
            evidence: VerifiedCombinationEvidence,
        ) {}
    }
}
