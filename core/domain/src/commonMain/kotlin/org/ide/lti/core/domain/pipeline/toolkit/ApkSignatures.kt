/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline.toolkit

/**
 * APKs Android would not install because they carry no signature at all: neither an APK
 * Signing Block (v2/v3: its magic `APK Sig Block 42` right before the central directory, and the same size at both
 * ends of the block, so that an asset holding those bytes does not count) nor a v1 signature (an RSA, DSA or EC file
 * in META-INF). A zip with a comment has no fixed end record to read the directory's offset from, so there the magic
 * anywhere counts.
 * Whether a signature is valid is not checked here, only that there is one.
 */
object ApkSignatures {
    fun parse(output: String): List<String> = output.lines().map(
        String::trim,
    ).filter(String::isNotEmpty).sorted()
}
