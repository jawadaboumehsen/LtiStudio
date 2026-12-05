/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.sdk.patchmod

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat

enum class NativeLibraryAbi(internal val elfClass: Int, internal val machine: Int) {
    ARM32(1, 40),
    ARM64(2, 183),
    X86(1, 3),
    X86_64(2, 62),
}

/** Reads the Android ABI of an ELF shared object without loading or executing the file. */
fun nativeLibraryAbi(file: Path): NativeLibraryAbi {
    val header = Files.newInputStream(file).use { it.readNBytes(20) }
    require(
        header.size == 20 &&
            header.take(4) == listOf<Byte>(127, 69, 76, 70) &&
            header[5].toInt() == 1 &&
            header[6].toInt() == 1,
    ) { "Invalid little-endian ELF header: $file" }
    val data = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
    require(data.getShort(16).toInt() == 3) { "Expected an ELF shared object: $file" }
    val machine = data.getShort(18).toInt()
    return NativeLibraryAbi.entries.firstOrNull { it.machine == machine && it.elfClass == header[4].toInt() }
        ?: throw IllegalArgumentException("Unsupported ELF class/machine combination: $file")
}

/**
 * Returns the working library's SHA-256 for a guarded replacement with [stock], or null if the files already match.
 * Both files must be shared objects for [expectedAbi]. This reads them without loading them into the process.
 */
fun nativeLibraryReplacementPreimage(stock: Path, working: Path, expectedAbi: NativeLibraryAbi): String? {
    require(nativeLibraryAbi(stock) == expectedAbi && nativeLibraryAbi(working) == expectedAbi) {
        "Both stock and working libraries must use $expectedAbi: $stock, $working"
    }
    if (Files.mismatch(stock, working) == -1L) return null

    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(Files.newInputStream(working), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
    return HexFormat.of().formatHex(digest.digest())
}
