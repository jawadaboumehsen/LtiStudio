/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Typed operation for computing a `work/` content fingerprint (excluding `work/package/`). */
object WorkTree {
    internal const val FINGERPRINT_SCRIPT: String = """cd "$1" || exit 1
t=${'$'}(mktemp -d) || exit 1; trap 'rm -rf "${'$'}t"' EXIT
find . -path ./package -prune -o -printf '%P\t%y\t%s\t%m\t%l\n' > "${'$'}t/l" || exit 1
find . -path ./package -prune -o -type f -print0 > "${'$'}t/f" || exit 1
xargs -0 -r -P8 -n64 md5sum < "${'$'}t/f" > "${'$'}t/m" || exit 1
{ LC_ALL=C sort "${'$'}t/l"; LC_ALL=C sort "${'$'}t/m"; } | sha256sum | cut -d' ' -f1"""

    fun fingerprint(workDir: ToolPath): PureToolOperation<String?> = Fingerprint(workDir)

    data class Fingerprint(val workDir: ToolPath) : PureToolOperation<String?> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FINGERPRINT_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): String? =
            result.stdout.trim().takeIf { result.exitCode == 0 && it.isNotEmpty() }
    }
}
