/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.repository.profile

import kotlinx.coroutines.flow.Flow
import org.ide.lti.core.model.profile.ProfileKind
import org.ide.lti.core.model.profile.ProfileRevisionRef
import org.ide.lti.core.model.profile.RomModdingProfile
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.VerifiedCombinationEvidence

/**
 * Repository managing persisted ROM Modding and ROM Porting profiles, declarative
 * import/export (without signing keys, credentials, or firmware archives), and
 * recorded hardware/device verification evidence.
 */
interface RomProfileRepository {
    val moddingProfiles: Flow<List<RomModdingProfile>>
    val portingProfiles: Flow<List<RomPortingProfile>>

    suspend fun getModdingProfile(id: String): RomModdingProfile?
    suspend fun getPortingProfile(id: String): RomPortingProfile?

    suspend fun saveModdingProfile(profile: RomModdingProfile, bumpRevision: Boolean = true): RomModdingProfile
    suspend fun savePortingProfile(profile: RomPortingProfile, bumpRevision: Boolean = true): RomPortingProfile

    suspend fun duplicateModdingProfile(id: String, newName: String? = null): RomModdingProfile?
    suspend fun duplicatePortingProfile(id: String, newName: String? = null): RomPortingProfile?

    suspend fun deleteProfile(id: String, kind: ProfileKind)

    suspend fun exportProfileJson(id: String, kind: ProfileKind): String
    suspend fun importProfileJson(jsonText: String): ProfileRevisionRef

    suspend fun recordVerifiedCombination(profileId: String, kind: ProfileKind, evidence: VerifiedCombinationEvidence)
}
