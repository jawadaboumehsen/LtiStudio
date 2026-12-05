/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.sdk.patchmod

import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class NativeLibraryAbiTest {
    @Test
    fun replacementRequiresMatchingAbiAndPinsChangedWorkingBytes() {
        val stock = Files.createTempFile("stock-abi-", ".so")
        val working = Files.createTempFile("working-abi-", ".so")
        try {
            val header = ByteArray(20)
            byteArrayOf(127, 69, 76, 70, 2, 1, 1).copyInto(header)
            header[16] = 3
            header[18] = 183.toByte()
            Files.write(stock, header)
            Files.write(working, header)
            assertNull(nativeLibraryReplacementPreimage(stock, working, NativeLibraryAbi.ARM64))

            val changed = header + 42.toByte()
            Files.write(working, changed)
            val digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(changed))
            assertEquals(digest, nativeLibraryReplacementPreimage(stock, working, NativeLibraryAbi.ARM64))
            assertFailsWith<IllegalArgumentException> {
                nativeLibraryReplacementPreimage(stock, working, NativeLibraryAbi.ARM32)
            }
        } finally {
            Files.deleteIfExists(stock)
            Files.deleteIfExists(working)
        }
    }

    @Test
    fun distinguishesArmAbisAndRefusesBadHeaders() {
        val file = Files.createTempFile("native-abi-", ".so")
        try {
            val header = ByteArray(20)
            byteArrayOf(127, 69, 76, 70, 1, 1, 1).copyInto(header)
            header[16] = 3
            header[18] = 40
            Files.write(file, header)
            assertEquals(NativeLibraryAbi.ARM32, nativeLibraryAbi(file))

            header[18] = 183.toByte()
            Files.write(file, header)
            assertFailsWith<IllegalArgumentException> { nativeLibraryAbi(file) }

            header[4] = 2
            Files.write(file, header)
            assertEquals(NativeLibraryAbi.ARM64, nativeLibraryAbi(file))

            Files.write(file, header.copyOf(10))
            assertFailsWith<IllegalArgumentException> { nativeLibraryAbi(file) }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
