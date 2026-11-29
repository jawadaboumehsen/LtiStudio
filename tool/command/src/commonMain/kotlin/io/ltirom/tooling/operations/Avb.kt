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
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Typed AVB shell operations where `avbtool` is resolved inside the tool layer rather than by callers. */
object Avb {
    private const val AVBTOOL_ARG_INDEX = 3

    internal const val ERASE_FOOTER_SCRIPT: String =
        "\"\$1\" info_image --image \"\$2\" >/dev/null 2>&1 || exit 0; \"\$1\" erase_footer --image \"\$2\""

    fun eraseFooterIfPresent(image: ToolPath): PureToolOperation<Unit> = EraseFooterIfPresent(image)

    data class EraseFooterIfPresent(val image: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(AVBTOOL_ARG_INDEX to ToolId.AVBTOOL)

        override fun getArguments(): List<String> = listOf("-c", ERASE_FOOTER_SCRIPT, "sh", "avbtool", image.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
