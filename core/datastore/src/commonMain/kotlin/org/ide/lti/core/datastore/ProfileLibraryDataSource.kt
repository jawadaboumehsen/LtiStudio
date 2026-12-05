/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.datastore

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile

@Serializable
data class ProfileLibrarySnapshot(
    val schemaVersion: Int = 1,
    val moddingProfiles: List<RomModdingProfile> = emptyList(),
    val portingProfiles: List<RomPortingProfile> = emptyList(),
)

/**
 * Persistent thread-safe store for ROM Modding and ROM Porting profiles,
 * seeded with [DefaultProfileCatalog] defaults on first launch.
 */
class ProfileLibraryDataSource(
    private val settings: Settings = Settings(),
    private val json: Json = defaultJson(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val libraryState = MutableStateFlow(readInitialSafe())
    val moddingProfiles: Flow<List<RomModdingProfile>> =
        libraryState.map { it.moddingProfiles }
    val portingProfiles: Flow<List<RomPortingProfile>> =
        libraryState.map { it.portingProfiles }

    val currentLibrary: ProfileLibrarySnapshot get() = libraryState.value

    suspend fun saveModdingProfile(profile: RomModdingProfile): RomModdingProfile = withContext(ioDispatcher) {
        mutex.withLock {
            val current = libraryState.value
            val updatedList = current.moddingProfiles
                .filterNot { it.id == profile.id } + profile
            val next = current.copy(moddingProfiles = updatedList.sortedBy { it.name.lowercase() })
            persist(next)
            libraryState.value = next
            profile
        }
    }

    suspend fun savePortingProfile(profile: RomPortingProfile): RomPortingProfile = withContext(ioDispatcher) {
        mutex.withLock {
            val current = libraryState.value
            val updatedList = current.portingProfiles
                .filterNot { it.id == profile.id } + profile
            val next = current.copy(portingProfiles = updatedList.sortedBy { it.name.lowercase() })
            persist(next)
            libraryState.value = next
            profile
        }
    }

    suspend fun deleteModdingProfile(id: String): Unit = withContext(ioDispatcher) {
        mutex.withLock {
            val current = libraryState.value
            val next = current.copy(moddingProfiles = current.moddingProfiles.filterNot { it.id == id })
            persist(next)
            libraryState.value = next
        }
    }

    suspend fun deletePortingProfile(id: String): Unit = withContext(ioDispatcher) {
        mutex.withLock {
            val current = libraryState.value
            val next = current.copy(portingProfiles = current.portingProfiles.filterNot { it.id == id })
            persist(next)
            libraryState.value = next
        }
    }

    private fun readInitialSafe(): ProfileLibrarySnapshot {
        val raw = settings.getStringOrNull(KEY_PROFILE_LIBRARY)?.trim().orEmpty()
        if (raw.isEmpty()) return seedDefaults()
        return runCatching {
            val decoded = json.decodeFromString<ProfileLibrarySnapshot>(raw)
            mergeMissingBuiltIns(decoded)
        }.getOrElse {
            seedDefaults()
        }
    }

    private fun mergeMissingBuiltIns(snapshot: ProfileLibrarySnapshot): ProfileLibrarySnapshot {
        val moddingIds = snapshot.moddingProfiles.mapTo(mutableSetOf()) { it.id }
        val portingIds = snapshot.portingProfiles.mapTo(mutableSetOf()) { it.id }
        val missingModding = DefaultProfileCatalog.DEFAULT_MODDING_PROFILES.filter { it.id !in moddingIds }
        val missingPorting = DefaultProfileCatalog.DEFAULT_PORTING_PROFILES.filter { it.id !in portingIds }
        return if (missingModding.isEmpty() && missingPorting.isEmpty()) {
            snapshot
        } else {
            snapshot.copy(
                moddingProfiles = snapshot.moddingProfiles + missingModding,
                portingProfiles = snapshot.portingProfiles + missingPorting,
            )
        }
    }

    private fun seedDefaults(): ProfileLibrarySnapshot = ProfileLibrarySnapshot(
        schemaVersion = 1,
        moddingProfiles = DefaultProfileCatalog.DEFAULT_MODDING_PROFILES,
        portingProfiles = DefaultProfileCatalog.DEFAULT_PORTING_PROFILES,
    )

    private fun persist(snapshot: ProfileLibrarySnapshot) {
        settings[KEY_PROFILE_LIBRARY] = json.encodeToString(snapshot)
    }

    companion object {
        const val KEY_PROFILE_LIBRARY: String = "lti_profile_library_v1"

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
            prettyPrint = false
        }
    }
}
