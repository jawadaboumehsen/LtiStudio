/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Typed operations for firmware ingestion helpers. */
object Firmware {
    internal const val UNPACK_TARS_SCRIPT: String = """
for f in "$1"/*; do
  if [ "${'$'}(dd if="${'$'}f" bs=1 skip=257 count=5 2>/dev/null)" = ustar ]; then
    tar -xf "${'$'}f" -C "$1" && rm -f "${'$'}f" || exit 1
  fi
done"""

    internal const val CHECK_ZEROS_SCRIPT: String =
        "cmp -s -n \"$(stat -c %s \"$1\")\" \"$1\" /dev/zero && echo zeros || echo data"

    fun unpackTars(rawDir: ToolPath): PureToolOperation<Unit> = UnpackTars(rawDir)

    fun checkZeros(image: ToolPath): PureToolOperation<Boolean> = CheckZeros(image)

    data class UnpackTars(val rawDir: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", UNPACK_TARS_SCRIPT, "sh", rawDir.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CheckZeros(val image: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", CHECK_ZEROS_SCRIPT, "sh", image.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.stdout.trim() == "zeros"
    }
}
