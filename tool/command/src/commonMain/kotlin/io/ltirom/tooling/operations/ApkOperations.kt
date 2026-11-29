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

/** Parsed APK manifest facts emitted by [Apk.manifests]. */
data class ApkManifestFacts(
    val packageId: String? = null,
    val sharedUserId: String? = null,
    val persistent: Boolean = false,
    val home: Boolean = false,
    val inputMethod: Boolean = false,
    val camera: Boolean = false,
    val bootReceiver: Boolean = false,
    val requiredLibraries: Set<String> = emptySet(),
    val optionalLibraries: Set<String> = emptySet(),
    val providedLibraries: Set<String> = emptySet(),
    val definedPermissions: Set<String> = emptySet(),
    val usedPermissions: Set<String> = emptySet(),
    val overlayTargets: Set<String> = emptySet(),
    val version: String? = null,
    val targetSdk: Int? = null,
    val queries: Set<String> = emptySet(),
    val label: String? = null,
    val icon: String? = null,
    val signer: String? = null,
    val signerDigest: String? = null,
    val unreadable: Boolean = false,
)

/** Typed operations for inspecting APK signatures and manifests across a `work/` tree. */
object Apk {
    private const val HEX = 16

    internal const val SIGNATURES_SCRIPT: String = """
        set -e
        cd "$1"
        find . -name '*.apk' -type f -print0 | xargs -0 -r -P8 -n1 sh -c '
          if [ "${'$'}(tail -c 22 "$1" | od -An -tx1 -N4 | tr -d " ")" = 504b0506 ]; then
            o=${'$'}(tail -c 6 "$1" | od -An -tu4 -N4 | tr -d " ")
            s=${'$'}(tail -c +${'$'}((o - 23)) "$1" | head -c 8 | od -An -tu8 | tr -d " ")
            if [ "${'$'}(tail -c +${'$'}((o - 15)) "$1" | head -c 16)" = "APK Sig Block 42" ] && [ "${'$'}s" -lt "${'$'}o" ] &&
              [ "${'$'}(tail -c +${'$'}((o - s - 7)) "$1" | head -c 8 | od -An -tu8 | tr -d " ")" = "${'$'}s" ]; then
              exit 0
            fi
          else
            LC_ALL=C grep -qa "APK Sig Block 42" "$1" && exit 0
          fi
          unzip -Z1 "$1" 2>/dev/null | grep -qiE "^META-INF/[^/]+[.](RSA|DSA|EC)$" && exit 0
          echo "${'$'}{1#./}"
        ' sh
    """

    internal const val MANIFESTS_SCRIPT: String = """
        set -e
        w="$1"
        j=$(sed -n 's/.*"executable" *: *"\([^"]*\)".*/\1/p' "${'$'}HOME/.ltirom/tools.d/apktool.json" 2>/dev/null)
        [ -f "${'$'}j" ] || { echo "apktool is not installed" >&2; exit 3; }
        c="${'$'}HOME/.ltirom/cache/aapt2-$(sha256sum "${'$'}j" | cut -c1-12)"
        [ -x "${'$'}c/aapt2" ] || { mkdir -p "${'$'}c" && unzip -ojq "${'$'}j" prebuilt/linux/aapt2 -d "${'$'}c" && chmod 755 "${'$'}c/aapt2"; }
        t=$(mktemp -d)
        trap 'rm -rf "${'$'}t"' EXIT
        export A="${'$'}c/aapt2" W="${'$'}w" T="${'$'}t"
        find "${'$'}w" -mindepth 3 -maxdepth 7 -type f -name '*.apk' -print0 | xargs -0 -r -P8 -n1 sh -c '
        o="${'$'}T/$(printf %s "$1" | sha1sum | cut -c1-16)"
        { echo "@ ${'$'}{1#${'$'}W/}"; { "${'$'}A" dump xmltree --file AndroidManifest.xml "$1" 2>/dev/null || echo "!unreadable"; } | awk "
        /^!unreadable/ { print \"unreadable\"; next }
        /^ *E: / { d = index(\$0, \"E:\"); while (sp > 0 && sc[sp] >= d) sp--; sp++; sc[sp] = d; sn[sp] = \$2; next }
        /^ *A: / {
          a = \$0; sub(/^ *A: /, \"\", a); name = a; sub(/=.*/, \"\", name); sub(/\\(0x[0-9a-f]+\\)/, \"\", name); sub(/.*:/, \"\", name)
          v = a; sub(/^[^=]*=/, \"\", v); if (v ~ /^\"/) { v = substr(v, 2); sub(/\".*/, \"\", v) } else sub(/ .*/, \"\", v)
          e = sn[sp]; p = (sp > 1) ? sn[sp - 1] : \"\"; g = (sp > 2) ? sn[sp - 2] : \"\"
          if (e == \"manifest\" && name == \"package\") print \"pkg \" v
          else if (e == \"manifest\" && name == \"sharedUserId\") print \"uid \" v
          else if (e == \"application\" && name == \"persistent\" && (v == \"true\" || v == \"0xffffffff\")) print \"persistent\"
          else if (e == \"uses-library\" && name == \"name\") { lib = v; print \"uses \" v }
          else if (e == \"uses-library\" && name == \"required\" && (v == \"false\" || v == \"0x0\")) print \"optional \" lib
          else if (e == \"library\" && name == \"name\") print \"lib \" v
          else if (e == \"overlay\" && name == \"targetPackage\") print \"overlay \" v
          else if (e == \"permission\" && p == \"manifest\" && name == \"name\") print \"perm \" v
          else if (e == \"uses-permission\" && p == \"manifest\" && name == \"name\") print \"needs \" v
          else if (e == \"manifest\" && name == \"versionName\") print \"ver \" v
          else if (e == \"uses-sdk\" && name == \"targetSdkVersion\") { s = a; sub(/.*\\)/, \"\", s); print \"sdk \" s }
          else if (e == \"package\" && p == \"queries\" && name == \"name\") print \"asks \" v
          else if (name == \"name\" && p == \"intent-filter\") {
            if (e == \"category\" && v == \"android.intent.category.HOME\" && (g == \"activity\" || g == \"activity-alias\")) print \"home\"
            else if (e == \"action\" && v == \"android.view.InputMethod\" && g == \"service\") print \"ime\"
            else if (e == \"action\" && (v == \"android.media.action.STILL_IMAGE_CAMERA\" || v == \"android.media.action.IMAGE_CAPTURE\") && (g == \"activity\" || g == \"activity-alias\")) print \"camera\"
            else if (e == \"action\" && v ~ /^android\\.intent\\.action\\.(LOCKED_)?BOOT_COMPLETED\$/ && g == \"receiver\") print \"boot\"
          }
        }" | sort -u; } > "${'$'}o"
        ' sh
        cat "${'$'}t"/* 2>/dev/null || true
    """

    fun signatures(workDir: ToolPath): PureToolOperation<List<String>> = Signatures(workDir)

    fun manifests(workDir: ToolPath): PureToolOperation<Map<String, ApkManifestFacts>> = Manifests(workDir)

    internal fun parseSignatures(output: String): List<String> =
        output.lines().map(String::trim).filter(String::isNotEmpty).sorted()

    internal fun parseManifests(output: String): Map<String, ApkManifestFacts> {
        val blocks = linkedMapOf<String, MutableList<String>>()
        var current: MutableList<String>? = null
        output.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            if (line.startsWith("@ ")) {
                current = blocks.getOrPut(line.removePrefix("@ ")) { mutableListOf() }
            } else {
                current?.add(line)
            }
        }
        return blocks.mapValues { (_, lines) -> facts(lines) }
    }

    private fun facts(lines: List<String>): ApkManifestFacts {
        fun values(key: String) = lines.filter { it.startsWith("$key ") }.map { it.substringAfter(' ') }.toSet()
        return ApkManifestFacts(
            packageId = values("pkg").firstOrNull(),
            sharedUserId = values("uid").firstOrNull(),
            persistent = "persistent" in lines,
            home = "home" in lines,
            inputMethod = "ime" in lines,
            camera = "camera" in lines,
            bootReceiver = "boot" in lines,
            requiredLibraries = values("uses") - values("optional"),
            optionalLibraries = values("optional"),
            providedLibraries = values("lib"),
            definedPermissions = values("perm"),
            usedPermissions = values("needs"),
            overlayTargets = values("overlay"),
            version = values("ver").firstOrNull(),
            targetSdk = values("sdk").firstOrNull()?.removePrefix("=")?.let { v ->
                if (v.startsWith("0x")) v.removePrefix("0x").toIntOrNull(HEX) else v.toIntOrNull()
            },
            queries = values("asks"),
            label = lines.firstOrNull { it.startsWith("label ") }?.substringAfter(' '),
            icon = values("icon").firstOrNull(),
            signer = lines.firstOrNull { it.startsWith("signer ") }?.substringAfter(' ')?.substringAfter(' '),
            signerDigest = lines.firstOrNull { it.startsWith("signer ") }?.split(' ')?.getOrNull(1),
            unreadable = "unreadable" in lines,
        )
    }

    data class Signatures(val workDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", SIGNATURES_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> = parseSignatures(result.stdout)
    }

    data class Manifests(val workDir: ToolPath) : PureToolOperation<Map<String, ApkManifestFacts>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", MANIFESTS_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): Map<String, ApkManifestFacts> =
            parseManifests(result.stdout)
    }
}
