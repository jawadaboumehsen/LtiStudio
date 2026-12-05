/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.sdk.patchmod

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SamsungQmgTest {
    @Test
    fun readsLittleEndianDimensionsAndRejectsTruncatedHeaders() {
        val file = Files.createTempFile("qmg-dimensions-", ".qmg")
        try {
            val header = byteArrayOf(0x51, 0x4d, 0, 0, 0, 0, 0x38, 0x04, 0x24, 0x09)
            Files.write(file, header)
            assertEquals(SamsungQmgDimensions(1080, 2340), samsungQmgDimensions(file))
            Files.write(file, header.copyOf(8))
            assertFailsWith<IllegalArgumentException> { samsungQmgDimensions(file) }
            header[0] = 0
            Files.write(file, header)
            assertFailsWith<IllegalArgumentException> { samsungQmgDimensions(file) }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
