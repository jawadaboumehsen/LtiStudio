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

/** Package references and declaration flags parsed by [Package.mentions] for an XML config file. */
data class PackageMentionEntry(val packages: Set<String>, val declares: Boolean)

/** Typed operations for package checksum sidecars and XML package mentions. */
object Package {
    private const val PACKAGE_TAGS: String = "permissions|config|privapp-permissions|permission|deny-permission|" +
        "exceptions|exception|allow-in-power-save|allow-in-power-save-except-idle|allow-in-data-usage-save|" +
        "allow-unthrottled-location|allow-ignore-location-settings|allow-adas-location-settings|" +
        "system-user-whitelisted-app|system-user-blacklisted-app|app-link|hidden-api-whitelisted-app|" +
        "install-in-user-type|install-in|do-not-install-in|default-enabled-vr-app"

    internal const val CHECKSUM_SCRIPT: String = "cd \"\$1\" && sha256sum \"\$2\" | tee \"\$2.sha256\""

    internal const val MENTIONS_SCRIPT: String = """
        cd "$1" || exit 0
        xmls() { find . -type f -name '*.xml' \( -path '*/etc/permissions/*' -o -path '*/etc/sysconfig/*' -o -path '*/etc/default-permissions/*' \) -print0; }
        xmls | xargs -0 -r grep -oHE 'package="[A-Za-z][A-Za-z0-9_.]*"' 2>/dev/null |
          sed -e 's#^\./##' -e 's#:package="\(.*\)"$#\t\1#'
        xmls | xargs -0 -r grep -lE '<(library|feature|updatable-library|apex-library)[[:space:]]' 2>/dev/null |
          sed -e 's#^\./##' -e 's#$#\t!#'
        # <permission> declares one only outside the grants of privapp-permissions and default-permissions.
        xmls | xargs -0 -r grep -lZE '<permission[[:space:]]' 2>/dev/null |
          xargs -0 -r grep -LE '<(privapp-permissions|exception)[[:space:]>]' 2>/dev/null |
          sed -e 's#^\./##' -e 's#$#\t!#'
        # Any element that is not a per-package grant (assign-permission, a global flag, …) keeps the whole file.
        xmls | xargs -0 -r sh -c 'for f; do
          grep -oE "<[A-Za-z][A-Za-z0-9_-]*" "${'$'}f" | sed "s/^<//" | grep -qvxE "$PACKAGE_TAGS" && printf "%s\t!\n" "${'$'}{f#./}"
        done; true' sh
        true
    """

    fun checksum(dir: ToolPath, fileName: String): PureToolOperation<String> = Checksum(dir, fileName)

    fun mentions(workDir: ToolPath): PureToolOperation<Map<String, PackageMentionEntry>> = Mentions(workDir)

    internal fun parseMentions(output: String): Map<String, PackageMentionEntry> = output.lines()
        .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() } }
        .groupBy({ it[0] }, { it[1] })
        .mapValues { (_, values) -> PackageMentionEntry(values.filter { it != "!" }.toSet(), "!" in values) }

    data class Checksum(val dir: ToolPath, val fileName: String) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", CHECKSUM_SCRIPT, "sh", dir.value, fileName)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim().substringBefore(' ')
    }

    data class Mentions(val workDir: ToolPath) : PureToolOperation<Map<String, PackageMentionEntry>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", MENTIONS_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): Map<String, PackageMentionEntry> =
            parseMentions(result.stdout)
    }
}
