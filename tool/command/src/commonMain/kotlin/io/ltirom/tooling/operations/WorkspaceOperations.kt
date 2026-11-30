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

/** Typed release packaging operations that stream multiple part files into a single digest. */
object ReleaseOps {
    internal const val CONCAT_SHA256_SCRIPT: String = "cat -- \"\$@\" | sha256sum"

    fun concatSha256(parts: List<ToolPath>): PureToolOperation<String> = ConcatSha256(parts)

    data class ConcatSha256(val parts: List<ToolPath>) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", CONCAT_SHA256_SCRIPT, "sh") + parts.map { it.value }

        override fun parseResult(result: CommandExecutionResult): String =
            result.stdout.trim().substringBefore(' ').removePrefix("\\")
    }
}

/** Typed read-only operations for verifying persisted build provenance manifests and output files. */
object ProvenanceOps {
    internal const val READ_MANIFEST_SCRIPT: String = """cd "$1" || exit 1
p="$2"
[ -f "${'$'}p" ] && [ ! -L "${'$'}p" ] || exit 0
cat -- "${'$'}p""""

    internal const val VERIFY_FILES_SCRIPT: String = """cd "$1" || exit 1
cert="$2"; avb="$3"; fw="$4"; shift 4
if [ -n "${'$'}cert" ] && [ -f "${'$'}cert" ] && [ ! -L "${'$'}cert" ]; then
  f=${'$'}(openssl x509 -in "${'$'}cert" -noout -fingerprint -sha256 2>/dev/null) &&
    printf 'cert\t%s\n' "${'$'}{f#*=}"
fi
t=${'$'}(mktemp -d) || exit 1; trap 'rm -rf "${'$'}t"' EXIT
if [ -n "${'$'}avb" ] && [ -f "${'$'}avb" ] && [ ! -L "${'$'}avb" ] &&
   openssl pkey -in "${'$'}avb" -pubout -outform DER -out "${'$'}t/avb.der" 2>/dev/null; then
  printf 'avb\t%s\n' "${'$'}(sha256sum "${'$'}t/avb.der" | cut -d' ' -f1)"
fi
if [ -n "${'$'}fw" ] && [ -f "${'$'}fw" ] && [ ! -L "${'$'}fw" ]; then
  printf 'firmware\t%s\n' "${'$'}(sha256sum -- "${'$'}fw" | cut -d' ' -f1)"
fi
for rel in "${'$'}@"; do
  if [ -f "${'$'}rel" ] && [ ! -L "${'$'}rel" ]; then
    sz=${'$'}(stat -c %s "${'$'}rel")
    hs=${'$'}(sha256sum -- "${'$'}rel" | cut -d' ' -f1)
    printf 'file\t%s\t%s\t%s\n' "${'$'}rel" "${'$'}sz" "${'$'}hs"
  else
    printf 'file\t%s\t-\t-\n' "${'$'}rel"
  fi
done
exit 0"""

    fun readManifest(workspaceRoot: ToolPath, relPath: String): PureToolOperation<String> =
        ReadManifest(workspaceRoot, relPath)

    fun verifyFiles(
        workspaceRoot: ToolPath,
        certPath: String,
        avbKeyPath: String,
        firmwarePath: String,
        outputRelPaths: List<String>,
    ): PureToolOperation<String> = VerifyFiles(workspaceRoot, certPath, avbKeyPath, firmwarePath, outputRelPaths)

    data class ReadManifest(val workspaceRoot: ToolPath, val relPath: String) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> =
            listOf("-c", READ_MANIFEST_SCRIPT, "sh", workspaceRoot.value, relPath)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class VerifyFiles(
        val workspaceRoot: ToolPath,
        val certPath: String,
        val avbKeyPath: String,
        val firmwarePath: String,
        val outputRelPaths: List<String>,
    ) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> =
            listOf("-c", VERIFY_FILES_SCRIPT, "sh", workspaceRoot.value, certPath, avbKeyPath, firmwarePath) +
                outputRelPaths

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Typed operation for measuring workspace outputs and signing keys for build reports. */
object BuildReportOps {
    internal const val SCRIPT: String = """cd "$1" || exit 1
cert="$2"; avb="$3"; shift 3
for i in out/images/*.img; do
  [ -f "${'$'}i" ] && printf 'img\t%s\t%s\n' "${'$'}{i##*/}" "${'$'}(stat -c %s "${'$'}i")"
done
if [ -f "${'$'}cert" ]; then
  fingerprint=${'$'}(openssl x509 -in "${'$'}cert" -noout -fingerprint -sha256 2>/dev/null) &&
    printf 'cert\t%s\n' "${'$'}{fingerprint#*=}"
fi
t=${'$'}(mktemp -d) || exit 1; trap 'rm -rf "${'$'}t"' EXIT
if [ -f "${'$'}avb" ] && openssl pkey -in "${'$'}avb" -pubout -outform DER -out "${'$'}t/avb.der" 2>/dev/null; then
  printf 'avb\t%s\n' "${'$'}(sha256sum "${'$'}t/avb.der" | cut -d' ' -f1)"
fi
for a in "${'$'}@"; do
  if [ -f "${'$'}a" ]; then
    printf 'file\t%s\t%s\t%s\n' "${'$'}a" "${'$'}(stat -c %s "${'$'}a")" "${'$'}(sha256sum "${'$'}a" | cut -d' ' -f1)"
    case "${'$'}a" in *.sha256) printf 'sum\t%s\t%s\n' "${'$'}a" "${'$'}(cut -d' ' -f1 "${'$'}a" | head -n 1)" ;; esac
  else
    printf 'file\t%s\t-\t-\n' "${'$'}a"
  fi
done
exit 0"""

    fun readFacts(
        workspaceRoot: ToolPath,
        platformCertPath: String,
        avbKeyPath: String,
        artifactPaths: List<String>,
    ): PureToolOperation<String> = ReadFacts(workspaceRoot, platformCertPath, avbKeyPath, artifactPaths)

    data class ReadFacts(
        val workspaceRoot: ToolPath,
        val platformCertPath: String,
        val avbKeyPath: String,
        val artifactPaths: List<String>,
    ) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> =
            listOf("-c", SCRIPT, "sh", workspaceRoot.value, platformCertPath, avbKeyPath) + artifactPaths

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Typed operation for reading stock image sizes, `build.prop` identity, and debloat pick existence. */
object UpgradeFactsOps {
    internal const val FACTS_SCRIPT: String = """cd "$1" || exit 1
shift
for f in firmware/extracted/*.img; do
  [ -f "${'$'}f" ] || continue
  n=${'$'}{f##*/}; printf 'img\t%s\t%s\n' "${'$'}{n%.img}" "${'$'}(stat -c %s "${'$'}f")"
done
for p in firmware/extracted/system/system/build.prop firmware/extracted/system/build.prop; do
  [ -f "${'$'}p" ] || continue
  grep -E '^ro\.(system\.build\.fingerprint|build\.version\.(release|security_patch))=' "${'$'}p" |
    while IFS= read -r l; do printf 'prop\t%s\n' "${'$'}l"; done
  break
done
for s in "${'$'}@"; do
  if [ -e "firmware/extracted/${'$'}{s%%:*}/${'$'}{s#*:}" ]; then a=yes; else a=no; fi
  printf 'pick\t%s\t%s\n' "${'$'}s" "${'$'}a"
done
exit 0"""

    fun readFacts(workspaceRoot: ToolPath, debloatPicks: List<String> = emptyList()): PureToolOperation<String> =
        ReadFacts(workspaceRoot, debloatPicks)

    data class ReadFacts(val workspaceRoot: ToolPath, val debloatPicks: List<String> = emptyList()) :
        PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", FACTS_SCRIPT, "sh", workspaceRoot.value) + debloatPicks

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}
