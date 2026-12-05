/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.porting

import java.io.File

internal fun portHostFile(path: String, distro: String?): File? =
    portHostPath(path, distro, windows = File.separatorChar == '\\')?.let(::File)

internal fun portHostPath(path: String, distro: String?, windows: Boolean): String? {
    val input = path.trim()
    return if (!windows || !input.startsWith('/') || input.startsWith("//")) {
        input
    } else {
        distro?.takeIf { it.isNotBlank() && '/' !in it && '\\' !in it }?.let { name ->
            "\\\\wsl.localhost\\$name" + input.replace('/', '\\')
        }
    }
}
