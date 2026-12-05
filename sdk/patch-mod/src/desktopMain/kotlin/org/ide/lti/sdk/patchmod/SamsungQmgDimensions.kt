/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.sdk.patchmod

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

data class SamsungQmgDimensions(val width: Int, val height: Int)

/** Reads Samsung QMG boot animation dimensions without invoking a decoder. */
fun samsungQmgDimensions(file: Path): SamsungQmgDimensions {
    val header = Files.newInputStream(file).use { it.readNBytes(10) }
    require(header.size == 10 && header[0] == 'Q'.code.toByte() && header[1] == 'M'.code.toByte()) {
        "Invalid Samsung QMG header: $file"
    }
    val data = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
    val width = data.getShort(6).toUShort().toInt()
    val height = data.getShort(8).toUShort().toInt()
    require(width > 0 && height > 0) { "Empty Samsung QMG dimensions: $file" }
    return SamsungQmgDimensions(width, height)
}
