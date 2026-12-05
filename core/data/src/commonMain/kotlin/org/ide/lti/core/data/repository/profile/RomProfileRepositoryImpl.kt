/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.repository.profile

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.ide.lti.core.datastore.ProfileLibraryDataSource
import org.ide.lti.core.domain.repository.profile.RomProfileRepository
import org.ide.lti.core.domain.usecase.profile.toRevisionRef
import org.ide.lti.core.model.profile.ExportedProfileBundle
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence
import java.util.UUID

class RomProfileRepositoryImpl(
    private val dataSource: ProfileLibraryDataSource,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    },
) : RomProfileRepository {

    override val moddingProfiles: Flow<List<RomModdingProfile>> = dataSource.moddingProfiles
    override val portingProfiles: Flow<List<RomPortingProfile>> = dataSource.portingProfiles

    override suspend fun getModdingProfile(id: String): RomModdingProfile? =
        dataSource.currentLibrary.moddingProfiles.firstOrNull { it.id == id }

    override suspend fun getPortingProfile(id: String): RomPortingProfile? =
        dataSource.currentLibrary.portingProfiles.firstOrNull { it.id == id }

    override suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean): RomModdingProfile {
        val existing = getModdingProfile(profile.id)
        val nextRevision = if (bumpRevision && existing != null) {
            maxOf(existing.revision + 1, profile.revision)
        } else {
            profile.revision.coerceAtLeast(1)
        }
        return dataSource.saveModdingProfile(
            profile.copy(
                revision = nextRevision,
                updatedAt = Clock.System.now(),
            ),
        )
    }

    override suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean): RomPortingProfile {
        val existing = getPortingProfile(profile.id)
        val nextRevision = if (bumpRevision && existing != null) {
            maxOf(existing.revision + 1, profile.revision)
        } else {
            profile.revision.coerceAtLeast(1)
        }
        return dataSource.savePortingProfile(
            profile.copy(
                revision = nextRevision,
                updatedAt = Clock.System.now(),
            ),
        )
    }

    override suspend fun duplicateModdingProfile(id: String, newName: String?): RomModdingProfile? {
        val source = getModdingProfile(id) ?: return null
        val copy = source.copy(
            id = "mod-${UUID.randomUUID().toString().take(8)}",
            name = newName ?: "${source.name} (Copy)",
            revision = 1,
            isBuiltIn = false,
            updatedAt = Clock.System.now(),
        )
        return dataSource.saveModdingProfile(copy)
    }

    override suspend fun duplicatePortingProfile(id: String, newName: String?): RomPortingProfile? {
        val source = getPortingProfile(id) ?: return null
        val copy = source.copy(
            id = "port-${UUID.randomUUID().toString().take(8)}",
            name = newName ?: "${source.name} (Copy)",
            revision = 1,
            isBuiltIn = false,
            updatedAt = Clock.System.now(),
        )
        return dataSource.savePortingProfile(copy)
    }

    override suspend fun deleteProfile(id: String, kind: ProfileKind) {
        when (kind) {
            ProfileKind.MODDING -> dataSource.deleteModdingProfile(id)
            ProfileKind.PORTING -> dataSource.deletePortingProfile(id)
        }
    }

    override suspend fun exportProfileJson(id: String, kind: ProfileKind): String {
        val bundle = when (kind) {
            ProfileKind.MODDING -> {
                val profile = requireNotNull(getModdingProfile(id)) { "Modding profile not found: $id" }
                ExportedProfileBundle(
                    schemaVersion = 1,
                    kind = ProfileKind.MODDING,
                    // Strip runtime/host-local archive paths if any appear in notes; declarative config only.
                    moddingProfile = profile.copy(isBuiltIn = false),
                )
            }

            ProfileKind.PORTING -> {
                val profile = requireNotNull(getPortingProfile(id)) { "Porting profile not found: $id" }
                ExportedProfileBundle(
                    schemaVersion = 1,
                    kind = ProfileKind.PORTING,
                    portingProfile = profile.copy(isBuiltIn = false),
                )
            }
        }
        return json.encodeToString(bundle)
    }

    override suspend fun importProfileJson(jsonText: String): ProfileRevisionRef {
        val bundle = json.decodeFromString<ExportedProfileBundle>(jsonText)
        return when (bundle.kind) {
            ProfileKind.MODDING -> {
                val imported = requireNotNull(bundle.moddingProfile) { "Missing moddingProfile in export bundle" }
                val existing = getModdingProfile(imported.id)
                val finalId = if (existing?.isBuiltIn == true) {
                    "mod-${UUID.randomUUID().toString().take(8)}"
                } else {
                    imported.id
                }
                val saved = dataSource.saveModdingProfile(
                    imported.copy(
                        id = finalId,
                        isBuiltIn = false,
                        revision = if (existing != null && finalId == existing.id) {
                            existing.revision + 1
                        } else {
                            imported.revision.coerceAtLeast(1)
                        },
                        updatedAt = Clock.System.now(),
                    ),
                )
                saved.toRevisionRef()
            }

            ProfileKind.PORTING -> {
                val imported = requireNotNull(bundle.portingProfile) { "Missing portingProfile in export bundle" }
                val existing = getPortingProfile(imported.id)
                val finalId = if (existing?.isBuiltIn == true) {
                    "port-${UUID.randomUUID().toString().take(8)}"
                } else {
                    imported.id
                }
                val saved = dataSource.savePortingProfile(
                    imported.copy(
                        id = finalId,
                        isBuiltIn = false,
                        revision = if (existing != null && finalId == existing.id) {
                            existing.revision + 1
                        } else {
                            imported.revision.coerceAtLeast(1)
                        },
                        updatedAt = Clock.System.now(),
                    ),
                )
                saved.toRevisionRef()
            }
        }
    }

    override suspend fun recordVerifiedCombination(
        profileId: String,
        kind: ProfileKind,
        evidence: VerifiedCombinationEvidence,
    ) {
        when (kind) {
            ProfileKind.MODDING -> {
                val existing = getModdingProfile(profileId) ?: return
                val updated = existing.testedEvidence.filterNot { it.id == evidence.id } + evidence
                saveModdingProfile(existing.copy(testedEvidence = updated), bumpRevision = false)
            }

            ProfileKind.PORTING -> {
                val existing = getPortingProfile(profileId) ?: return
                val updated = existing.verifiedCombinations.filterNot {
                    it.id == evidence.id || sameCombinationTuple(it, evidence)
                } + evidence
                savePortingProfile(existing.copy(verifiedCombinations = updated), bumpRevision = false)
            }
        }
    }

    private fun sameCombinationTuple(a: VerifiedCombinationEvidence, b: VerifiedCombinationEvidence): Boolean =
        a.targetBuildId == b.targetBuildId &&
            a.targetBuildDisplay == b.targetBuildDisplay &&
            a.donorBuildId == b.donorBuildId &&
            a.vendorSku == b.vendorSku &&
            a.odmSku == b.odmSku
}
