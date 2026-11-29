/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.moments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiMomentTest {
    @Test
    fun allThirtySixComponentsHaveDistinctNamesAndReturnToTheSamePose() {
        assertEquals(36, UiMoment.entries.size)
        assertEquals(36, UiMoment.entries.map { it.title }.distinct().size)
        UiMoment.entries.forEach { moment ->
            assertEquals(0f, moment.phase(0f))
            assertEquals(0f, moment.phase(12f))
            for (sample in 0..48) {
                val seconds = sample / 4f
                assertEquals(moment.phase(seconds), moment.phase(seconds + 12f), .00001f, moment.title)
            }
        }
    }

    @Test
    fun previousAndNextWrapWithoutDroppingAnyComponent() {
        assertEquals(UiMoment.DotRevolve, UiMoment.BarsFade.next(-1))
        assertEquals(UiMoment.BarsFade, UiMoment.DotRevolve.next(1))
        UiMoment.entries.forEach { assertEquals(it, it.next(1).next(-1)) }
    }

    @Test
    fun boardAndAllHitTargetsFitNarrowWideAndSmallViewports() {
        listOf(480f to 600f, 900f to 500f, 1200f to 900f, 320f to 240f).forEach { (w, h) ->
            val geometry = MomentGeometry(w, h)
            UiMoment.entries.forEach { moment ->
                val rect = geometry.tile(moment.ordinal)
                assertTrue(rect.left >= 0 && rect.top >= 0, moment.title)
                assertTrue(rect.right <= w && rect.bottom <= h, moment.title)
                assertTrue(rect.width > 0 && rect.height > 0, moment.title)
            }
        }
    }
}
