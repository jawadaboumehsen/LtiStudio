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

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProfileLibraryDataSourceTest {

    @Test
    fun seedsBuiltInModdingAndPortingProfilesOnCleanStore() = runTest {
        val ds = ProfileLibraryDataSource(settings = MapSettings())
        val modding = ds.moddingProfiles.first()
        val porting = ds.portingProfiles.first()

        assertTrue(modding.any { it.id == DefaultProfileCatalog.PQ84P01_MODDING_PROFILE_ID })
        assertTrue(modding.any { it.id == DefaultProfileCatalog.P3S_MODDING_PROFILE_ID })
        val p3sPort = porting.first { it.id == DefaultProfileCatalog.P3S_ESSI_PORTING_PROFILE_ID }
        assertEquals("SM-G998B", p3sPort.targetModel)
        assertEquals("SM-S901B", p3sPort.donorModel)
        assertEquals("0c2ea1d6", p3sPort.referenceCommit)
    }

    @Test
    fun corruptStorageFallsBackToBuiltInDefaults() = runTest {
        val settings = MapSettings().apply {
            putString(ProfileLibraryDataSource.KEY_PROFILE_LIBRARY, "{not-valid-json")
        }
        val ds = ProfileLibraryDataSource(settings = settings)
        assertEquals(2, ds.moddingProfiles.first().size)
        assertEquals(1, ds.portingProfiles.first().size)
    }
}
