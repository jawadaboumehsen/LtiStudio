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

/** Typed operations for verifying and writing Samsung Odin `.tar.md5` packages. */
object Odin {
    internal const val VERIFY_MD5_SCRIPT: String =
        "LINE=\$(tail -c 512 \"\$1\" | grep -aoE '[0-9a-f]{32}  [^[:cntrl:]]+\$' | tail -n 1) && " +
            "[ -n \"\$LINE\" ] && DECLARED=\${LINE%% *} && " +
            "SIZE=\$(( \$(stat -c %s \"\$1\") - \${#LINE} - 1 )) && " +
            "ACTUAL=\$(head -c \"\$SIZE\" \"\$1\" | md5sum | cut -d' ' -f1) && " +
            "[ \"\$DECLARED\" = \"\$ACTUAL\" ]"

    internal const val WRITE_MD5_SCRIPT: String =
        "cd \"\$1\" && cp -f \"\$2\" \"\$2.part\" && md5sum \"\$2\" >> \"\$2.part\" && mv -f \"\$2.part\" \"\$2.md5\""

    fun md5(tarMd5File: ToolPath): PureToolOperation<Boolean> = VerifyMd5(tarMd5File)

    fun writeMd5(packageDir: ToolPath, tarFileName: String): PureToolOperation<Unit> =
        WriteMd5(packageDir = packageDir, tarFileName = tarFileName)

    data class VerifyMd5(val tarMd5File: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", VERIFY_MD5_SCRIPT, "sh", tarMd5File.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class WriteMd5(val packageDir: ToolPath, val tarFileName: String) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", WRITE_MD5_SCRIPT, "sh", packageDir.value, tarFileName)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
