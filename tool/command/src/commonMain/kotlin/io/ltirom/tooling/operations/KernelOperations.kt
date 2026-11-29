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
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Boot kernel release string and `IKCONFIG` flags parsed by [Kernel.facts]. */
data class KernelFactsSnapshot(val version: String?, val config: Map<String, String>?)

/** Typed operation for reading boot kernel release and `CONFIG_*` capabilities. */
object Kernel {
    private const val UNPACK_ARG_INDEX = 4

    internal const val SCRIPT: String = """
            set -e
            img="$1"; u="$2"
            [ -f "${'$'}img" ] || { echo "nokernel"; exit 0; }
            t=$(mktemp -d)
            trap 'rm -rf "${'$'}t"' EXIT
            "${'$'}u" --boot_img "${'$'}img" --out "${'$'}t" >/dev/null
            k="${'$'}t/kernel"
            [ -s "${'$'}k" ] || { echo "nokernel"; exit 0; }
            case $(xxd -p -l 4 "${'$'}k") in
              1f8b*) gzip -dc "${'$'}k" > "${'$'}t/k" 2>/dev/null || true; k="${'$'}t/k" ;;
              02214c18|04224d18) lz4 -dc "${'$'}k" > "${'$'}t/k"; k="${'$'}t/k" ;;
            esac
            echo "version $(grep -aoE 'Linux version [^ ]+' "${'$'}k" | head -n1 | cut -d' ' -f3)"
            o=$(grep -abo IKCFG_ST "${'$'}k" | head -n1 | cut -d: -f1)
            if [ -n "${'$'}o" ]; then
              tail -c +$((o + 9)) "${'$'}k" | gzip -dc 2>/dev/null |
                grep -E '^CONFIG_(EROFS_FS|EXT4_FS|RD_|F2FS_FS|FS_VERITY|DM_VERITY|ARM64_[0-9]+K_PAGES|CFI_CLANG|SHADOW_CALL_STACK|RANDOMIZE_BASE|STACKPROTECTOR_STRONG|ARM64_BTI_KERNEL|ARM64_PTR_AUTH_KERNEL|ARM64_MTE|INIT_STACK_ALL_ZERO)[A-Z0-9_]*=' || true
            else
              echo "noconfig"
            fi
        """

    fun facts(bootImage: ToolPath): PureToolOperation<KernelFactsSnapshot?> = Facts(bootImage)

    internal fun parseFacts(output: String): KernelFactsSnapshot? {
        val lines = output.lines().map(String::trim).filter(String::isNotEmpty)
        if ("nokernel" in lines) return null
        val version = lines.firstOrNull { it.startsWith("version ") }?.substringAfter(' ')?.ifBlank { null }
        val config = lines.filter { it.startsWith("CONFIG_") && '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        return KernelFactsSnapshot(version, config.takeUnless { "noconfig" in lines || it.isEmpty() })
    }

    data class Facts(val bootImage: ToolPath) : PureToolOperation<KernelFactsSnapshot?> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val pinnedToolArguments: Map<Int, ToolId> = mapOf(UNPACK_ARG_INDEX to ToolId.UNPACK_BOOTIMG)

        override fun getArguments(): List<String> = listOf("-c", SCRIPT, "sh", bootImage.value, "unpack_bootimg")

        override fun parseResult(result: CommandExecutionResult): KernelFactsSnapshot? = parseFacts(result.stdout)
    }
}
