/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.core

import kotlin.jvm.JvmInline

/**
 * Typed filesystem path argument emitted verbatim to tool argv without host path-separator normalization.
 */
@JvmInline
value class ToolPath(val value: String) {
    override fun toString(): String = value
}
