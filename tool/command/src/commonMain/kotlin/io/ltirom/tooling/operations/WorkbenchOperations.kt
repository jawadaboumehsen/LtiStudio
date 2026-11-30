/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength", "TooManyFunctions")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

private val BOOL_EXITS = setOf(0, 1)
private val SYNTAX_CHECK_EXITS = setOf(0, 1, 2)
private val LS_GLOB_EXITS = setOf(0, 1, 2)

/** Typed workspace-local file, symlink-containment, and staging operations for workbench runners. */
object WorkbenchOps {
    internal const val TOOL_PATH_SCRIPT: String =
        """f="${'$'}HOME/.ltirom/tools.d/${'$'}1.json"; [ -f "${'$'}f" ] && sed -n 's/.*"executable" *: *"\([^"]*\)".*/\1/p' "${'$'}f" || true"""

    internal const val FOLDER_RESOLVES_INSIDE_SCRIPT: String =
        "r=$(realpath -m -- \"$(dirname -- \"$1\")\") && w=$(realpath -m -- \"$2\") && " +
            "g=$(realpath -m -- \"$3\") && case \"\$w/\" in \"\$g\"/*) ;; *) exit 1;; esac && " +
            "case \"\$r/\" in \"\$w\"/*) ;; *) exit 1;; esac"

    internal const val RESOLVED_IN_WORK_SCRIPT: String =
        "r=$(realpath -m -- \"$1\") && w=$(realpath -- \"$2\") && case \"\$r\" in \"\$w\"/*) ;; *) exit 1;; esac"

    internal const val BACKUP_COPY_SCRIPT: String = "mkdir -p \"$(dirname \"$2\")\" && cp -a -T \"$1\" \"$2\""

    internal const val CLEAN_MKDIR_SCRIPT: String = "rm -rf \"$1\" && mkdir -p \"$1\""

    internal const val REPLACE_DIR_SCRIPT: String = "rm -rf \"$2\" && mv -T \"$1\" \"$2\""

    internal const val EXPORT_COPY_SCRIPT: String =
        "mkdir -p \"$(dirname \"$2\")\" && rm -rf \"$2\" && cp -a -T \"$1\" \"$2\""

    internal const val STAGE_COPY_SCRIPT: String =
        "mkdir -p \"$(dirname \"$2\")\" && rm -f \"$2.partial\" && cp -f \"$1\" \"$2.partial\" && " +
            "mv -f -T \"$2.partial\" \"$2\""

    internal const val PREPARE_PARTIAL_COPY_SCRIPT: String =
        "mkdir -p \"$(dirname \"$2\")\" && rm -f \"$2\" && cp -f \"$1\" \"$2\""

    internal const val CREATE_PRIVATE_EMPTY_SCRIPT: String = "umask 077 && : > \"$1\""

    internal const val IS_REGULAR_NON_LINK_SCRIPT: String = "[ -f \"$1\" ] && [ ! -L \"$1\" ]"

    internal const val RESTORE_SWAP_SCRIPT: String =
        "mkdir -p \"$(dirname \"$2\")\" \"$3\" && t=$(mktemp -d \"$3/restore.XXXXXX\") && " +
            "cp -a -T \"$1\" \"\$t/new\" && " +
            "{ [ ! -e \"$2\" ] && [ ! -L \"$2\" ] || mv \"$2\" \"\$t/old\"; } && " +
            "mv \"\$t/new\" \"$2\" && rm -rf \"\$t\""

    internal const val REPLACE_ATOMIC_SCRIPT: String =
        "t=$(mktemp \"$(dirname \"$1\")/.rebuild.XXXXXX\") && " +
            "{ cp -- \"$2\" \"\$t\" && chmod --reference=\"$1\" \"\$t\" && mv -f -T -- \"\$t\" \"$1\"; } " +
            "|| { rm -f -- \"\$t\"; exit 1; }"

    internal const val MOVE_PRESERVING_MODE_SCRIPT: String =
        "mkdir -p \"$(dirname \"$2\")\" && { [ ! -f \"$2\" ] || chmod --reference=\"$2\" \"$1\"; } && " +
            "mv -f -T \"$1\" \"$2\""

    fun toolPath(toolId: String): PureToolOperation<String> = ResolveToolPath(toolId)

    fun folderResolvesInside(target: ToolPath, base: ToolPath, root: ToolPath): PureToolOperation<Boolean> =
        FolderResolvesInside(target, base, root)

    fun resolvedInWork(target: ToolPath, workDir: ToolPath): PureToolOperation<Boolean> =
        ResolvedInWork(target, workDir)

    fun backupCopy(source: ToolPath, dest: ToolPath): PureToolOperation<Unit> = BackupCopy(source, dest)

    fun cleanMkdir(dir: ToolPath): PureToolOperation<Unit> = CleanMkdir(dir)

    fun cleanMkdirSubdir(dir: ToolPath, subdir: String): PureToolOperation<Unit> = CleanMkdirSubdir(dir, subdir)

    fun replaceDir(src: ToolPath, dest: ToolPath): PureToolOperation<Unit> = ReplaceDir(src, dest)

    fun exportCopy(src: ToolPath, dest: ToolPath): PureToolOperation<Unit> = ExportCopy(src, dest)

    fun stageCopy(src: ToolPath, dest: ToolPath): PureToolOperation<Unit> = StageCopy(src, dest)

    fun preparePartialCopy(src: ToolPath, partial: ToolPath): PureToolOperation<Unit> = PreparePartialCopy(src, partial)

    fun createPrivateEmptyFile(path: ToolPath): PureToolOperation<Unit> = CreatePrivateEmptyFile(path)

    fun isRegularNonLink(path: ToolPath): PureToolOperation<Boolean> = IsRegularNonLink(path)

    fun restoreSwap(backupPath: ToolPath, targetPath: ToolPath, workScratchDir: ToolPath): PureToolOperation<Unit> =
        RestoreSwap(backupPath, targetPath, workScratchDir)

    fun replaceFileAtomically(target: ToolPath, source: ToolPath): PureToolOperation<Unit> =
        ReplaceFileAtomically(target, source)

    fun moveFilePreservingMode(src: ToolPath, dest: ToolPath): PureToolOperation<Unit> =
        MoveFilePreservingMode(src, dest)

    data class ResolveToolPath(val toolId: String) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", TOOL_PATH_SCRIPT, "sh", toolId)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }

    data class FolderResolvesInside(val target: ToolPath, val base: ToolPath, val root: ToolPath) :
        PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_EXITS

        override fun getArguments(): List<String> =
            listOf("-c", FOLDER_RESOLVES_INSIDE_SCRIPT, "sh", target.value, base.value, root.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class ResolvedInWork(val target: ToolPath, val workDir: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_EXITS

        override fun getArguments(): List<String> =
            listOf("-c", RESOLVED_IN_WORK_SCRIPT, "sh", target.value, workDir.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class BackupCopy(val source: ToolPath, val dest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", BACKUP_COPY_SCRIPT, "sh", source.value, dest.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CleanMkdir(val dir: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", CLEAN_MKDIR_SCRIPT, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CleanMkdirSubdir(val dir: ToolPath, val subdir: String) : PureToolOperation<Unit> {
        init {
            require(subdir.isNotBlank() && '/' !in subdir && '\\' !in subdir && subdir != "." && subdir != "..") {
                "Invalid single subdirectory name: $subdir"
            }
        }

        private val script: String = "rm -rf \"$1\" && mkdir -p \"$1/$subdir\""

        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", script, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ReplaceDir(val src: ToolPath, val dest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", REPLACE_DIR_SCRIPT, "sh", src.value, dest.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ExportCopy(val src: ToolPath, val dest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", EXPORT_COPY_SCRIPT, "sh", src.value, dest.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class StageCopy(val src: ToolPath, val dest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", STAGE_COPY_SCRIPT, "sh", src.value, dest.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class PreparePartialCopy(val src: ToolPath, val partial: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", PREPARE_PARTIAL_COPY_SCRIPT, "sh", src.value, partial.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class CreatePrivateEmptyFile(val path: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", CREATE_PRIVATE_EMPTY_SCRIPT, "sh", path.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class IsRegularNonLink(val path: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_EXITS

        override fun getArguments(): List<String> = listOf("-c", IS_REGULAR_NON_LINK_SCRIPT, "sh", path.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class RestoreSwap(val backupPath: ToolPath, val targetPath: ToolPath, val workScratchDir: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", RESTORE_SWAP_SCRIPT, "sh", backupPath.value, targetPath.value, workScratchDir.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class ReplaceFileAtomically(val target: ToolPath, val source: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(
            "-c",
            REPLACE_ATOMIC_SCRIPT,
            "sh",
            target.value,
            source.value,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class MoveFilePreservingMode(val src: ToolPath, val dest: ToolPath) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", MOVE_PRESERVING_MODE_SCRIPT, "sh", src.value, dest.value)

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}

/** Typed operations for content workbench deodexing, hex-patching, and init script syntax checks. */
object ContentOps {
    internal const val SHELL_SYNTAX_SCRIPT: String = "printf '%s' \"\$1\" | sh -n"

    internal const val DEODEX_SCRIPT: String = """
cd "$1" || exit 1
case "$2" in
  SERVICES) find . -type f -path '*/framework/services.jar' ;;
  FRAMEWORK) find . -type f -path '*/framework/*' ! -path '*/framework/*/*' \( -name '*.jar' -o -name '*.apk' \) ;;
  APPS) find . -mindepth 3 -maxdepth 6 -type f -name '*.apk' -path '*app/*' ;;
  FILE) echo "./$3" ;;
esac | sort | while read -r f; do
  f=${'$'}{f#./}; dir=${'$'}{f%/*}; base=${'$'}{f##*/}; name=${'$'}{base%.*}
  pre=${'$'}(ls -d "${'$'}dir"/oat/*/"${'$'}name".odex "${'$'}dir"/oat/*/"${'$'}name".vdex "${'$'}dir"/oat/*/"${'$'}name".art "${'$'}dir"/boot-"${'$'}name".vdex "${'$'}dir"/*/boot-"${'$'}name".vdex 2>/dev/null | tr '\n' ' ')
  vdex=${'$'}(ls "${'$'}dir"/oat/*/"${'$'}name".vdex "${'$'}dir"/boot-"${'$'}name".vdex "${'$'}dir"/*/boot-"${'$'}name".vdex 2>/dev/null | head -n1)
  if unzip -l "${'$'}f" 2>/dev/null | grep -q ' classes[0-9]*\.dex${'$'}'; then
    if [ -n "${'$'}pre" ]; then printf 'Stale\t%s\tdex is in the package\t%s\n' "${'$'}f" "${'$'}pre"
    else printf 'AlreadyDone\t%s\tdex is in the package\t\n' "${'$'}f"; fi
  elif [ -n "${'$'}vdex" ]; then
    v=${'$'}(head -c 8 "${'$'}vdex" | tail -c 4 | tr -d '\000')
    printf 'Failed\t%s\tthe code is only in %s (VDEX %s); extracting it needs vdexExtractor, which is not installed\t\n' "${'$'}f" "${'$'}vdex" "${'$'}v"
  else
    printf 'NoCompanion\t%s\tno dex in the package and no VDEX beside it (resources only)\t\n' "${'$'}f"
  fi
done"""

    internal const val HEXPATCH_SCRIPT: String = """
hex=${'$'}(xxd -p "$1" | tr -d '\n')
# A space after each byte: a match can only start on a byte, and one at an odd digit cannot hide a later true one.
m=${'$'}(printf '%s' "${'$'}hex" | sed 's/../& /g' | grep -ob "${'$'}(printf '%s' "$2" | sed 's/../& /g')" | head -n1)
if [ -z "${'$'}m" ]; then
  echo notfound
  exit 0
fi
printf '%s' "${'$'}hex" | awk -v o="${'$'}((${'$'}{m%%:*} / 3 * 2))" -v r="$3" '{ printf "%s%s%s", substr(${'$'}0, 1, o), r, substr(${'$'}0, o + length(r) + 1) }' | xxd -r -p > "$4"
echo patched"""

    fun checkShellSyntax(content: String): PureToolOperation<String?> = CheckShellSyntax(content)

    fun deodexScan(workDir: ToolPath, scopeName: String, target: String): PureToolOperation<String> =
        DeodexScan(workDir, scopeName, target)

    fun hexPatch(library: ToolPath, findHex: String, replaceHex: String, output: ToolPath): PureToolOperation<String> =
        HexPatch(library, findHex, replaceHex, output)

    data class CheckShellSyntax(val content: String) : PureToolOperation<String?> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = SYNTAX_CHECK_EXITS

        override fun getArguments(): List<String> = listOf("-c", SHELL_SYNTAX_SCRIPT, "sh", content)

        override fun parseResult(result: CommandExecutionResult): String? = if (result.exitCode == 0) {
            null
        } else {
            result.stderr.ifBlank { result.stdout }.trim().ifEmpty { "sh -n failed" }
        }
    }

    data class DeodexScan(val workDir: ToolPath, val scopeName: String, val target: String) :
        PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", DEODEX_SCRIPT, "sh", workDir.value, scopeName, target)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class HexPatch(val library: ToolPath, val findHex: String, val replaceHex: String, val output: ToolPath) :
        PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", HEXPATCH_SCRIPT, "sh", library.value, findHex, replaceHex, output.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout.trim()
    }
}

/** Typed operations for tree/file comparison in the compare workbench. */
object CompareOps {
    internal const val PROBE_SCRIPT: String =
        "for f; do printf '%s\\t%s\\t%s\\n' \"$(stat -c %s \"\$f\")\" " +
            "\"$(xxd -p -l 4 \"\$f\")\" \"$(head -c 8000 \"\$f\" | tr -dc '\\000' | wc -c)\"; done"

    internal const val HASH_TREE_DIR_SCRIPT: String =
        "cd \"$1\" && find . -type f -exec sha256sum {} + && find . -type l -printf 'link:%l  %p\\n' && " +
            "find . -mindepth 1 -type d -empty -printf 'empty folder  %p\\n'"

    internal const val LIST_SOURCES_SCRIPT: String = """
    cd "$1" || exit 0
    for d in firmware/extracted/*/ work/*/; do
      d="${'$'}{d%/}"; p="${'$'}{d##*/}"
      case "${'$'}d" in work/*) c=work/configs ;; *) c=firmware/extracted ;; esac
      [ -d "${'$'}d" ] && [ ! -L "${'$'}d" ] && [ -f "${'$'}c/fs_config-${'$'}p" ] && echo "${'$'}d"
    done
    exit 0
"""

    fun probeFiles(files: List<ToolPath>): PureToolOperation<String> = ProbeFiles(files)

    fun hashTreeDir(dir: ToolPath): PureToolOperation<String> = HashTreeDir(dir)

    fun listSources(workspaceRoot: ToolPath): PureToolOperation<List<String>> = ListSources(workspaceRoot)

    data class ProbeFiles(val files: List<ToolPath>) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", PROBE_SCRIPT, "sh") + files.map { it.value }

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class HashTreeDir(val dir: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", HASH_TREE_DIR_SCRIPT, "sh", dir.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class ListSources(val workspaceRoot: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LIST_SOURCES_SCRIPT, "sh", workspaceRoot.value)

        override fun parseResult(result: CommandExecutionResult): List<String> =
            result.stdout.lines().filter(String::isNotBlank).sorted()
    }
}

/** Typed operations for APK signature/dex inspection in the compare and content workbenches. */
object ApkInspectorOps {
    internal const val HAS_CLASSES_DEX_SCRIPT: String = "unzip -Z1 \"$1\" | grep -qE '^classes[0-9]*\\.dex$'"

    internal const val HAS_OAT_DEX_SCRIPT: String = "ls \"$(dirname \"$1\")\"/oat/*/*.*dex"

    internal val INSPECT_CERTS_SCRIPT: String = """
        [ -f "$1" ] && [ ! -L "$1" ] || exit 0
        python3 - "$1" << 'PY'
        import hashlib, re, struct, subprocess, sys, zipfile

        V2_ID = 0x7109871a
        V3_ID = 0xf05368c0

        def openssl_der_info(der):
            r = subprocess.run(
                ['openssl', 'x509', '-inform', 'DER', '-noout', '-subject', '-issuer'],
                input=der, capture_output=True
            )
            sha = hashlib.sha256(der).hexdigest()
            subj = iss = ''
            if r.returncode == 0:
                for line in r.stdout.decode(errors='replace').splitlines():
                    if line.startswith('subject='):
                        subj = line[len('subject='):].strip()
                    elif line.startswith('issuer='):
                        iss = line[len('issuer='):].strip()
            return sha, subj, iss

        def read_lp_items(buf):
            out, i = [], 0
            while i + 4 <= len(buf):
                ln = struct.unpack_from('<I', buf, i)[0]
                i += 4
                if i + ln > len(buf):
                    break
                out.append(buf[i:i+ln])
                i += ln
            return out

        def extract_v2_v3(path):
            schemes, certs = [], []
            with open(path, 'rb') as f:
                data = f.read()
            eocd = data.rfind(b'PK\x05\x06', max(0, len(data) - 65557))
            if eocd < 0 or eocd + 20 > len(data):
                return schemes, certs
            cd_off = struct.unpack_from('<I', data, eocd + 16)[0]
            if cd_off < 32 or cd_off > len(data) or data[cd_off - 16:cd_off] != b'APK Sig Block 42':
                return schemes, certs
            footer_sz = struct.unpack_from('<Q', data, cd_off - 24)[0]
            blk_start = cd_off - 8 - footer_sz
            if blk_start < 0 or struct.unpack_from('<Q', data, blk_start)[0] != footer_sz:
                return schemes, certs
            p = blk_start + 8
            end = cd_off - 24
            while p + 12 <= end:
                plen = struct.unpack_from('<Q', data, p)[0]
                p += 8
                if plen < 4 or p + plen > end:
                    break
                pid = struct.unpack_from('<I', data, p)[0]
                pval = data[p + 4:p + plen]
                p += plen
                if pid in (V2_ID, V3_ID):
                    scheme = 'v2' if pid == V2_ID else 'v3'
                    if scheme not in schemes:
                        schemes.append(scheme)
                    for signers_seq in read_lp_items(pval):
                        for signer in read_lp_items(signers_seq):
                            items = read_lp_items(signer)
                            if items:
                                signed_data_parts = read_lp_items(items[0])
                                if len(signed_data_parts) >= 2:
                                    for cert_der in read_lp_items(signed_data_parts[1]):
                                        sha, subj, iss = openssl_der_info(cert_der)
                                        certs.append((scheme, sha, subj, iss))
            return schemes, certs

        def extract_v1(path):
            schemes, certs = [], []
            try:
                with zipfile.ZipFile(path, 'r') as z:
                    sig_names = [
                        n for n in z.namelist()
                        if re.match(r'^META-INF/[^/]+\.(RSA|DSA|EC)$', n, re.IGNORECASE)
                    ]
                    if sig_names:
                        schemes.append('v1')
                    for name in sorted(sig_names):
                        p = subprocess.run(
                            ['openssl', 'pkcs7', '-inform', 'DER', '-print_certs'],
                            input=z.read(name), capture_output=True
                        )
                        if p.returncode != 0:
                            continue
                        pem_text = p.stdout.decode(errors='replace')
                        cert_pat = r'-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----'
                        for blk in re.findall(cert_pat, pem_text, re.S):
                            r = subprocess.run(
                                ['openssl', 'x509', '-noout', '-fingerprint', '-sha256', '-subject', '-issuer'],
                                input=blk.encode(), capture_output=True
                            )
                            if r.returncode != 0:
                                continue
                            sha = subj = iss = ''
                            for line in r.stdout.decode(errors='replace').splitlines():
                                if 'Fingerprint=' in line:
                                    sha = line.split('=', 1)[1].replace(':', '').lower().strip()
                                elif line.startswith('subject='):
                                    subj = line[len('subject='):].strip()
                                elif line.startswith('issuer='):
                                    iss = line[len('issuer='):].strip()
                            if sha:
                                certs.append(('v1', sha, subj, iss))
            except Exception:
                pass
            return schemes, certs

        p = sys.argv[1]
        s2, c2 = extract_v2_v3(p)
        s1, c1 = extract_v1(p)
        for s in sorted(set(s1 + s2)):
            print(f'scheme\t{s}')
        seen = set()
        for scheme, sha, subj, iss in c2 + c1:
            k = (scheme, sha)
            if k not in seen:
                seen.add(k)
                print(f'cert\t{scheme}\t{sha}\t{subj}\t{iss}')
        PY
    """.trimIndent()

    fun inspectCerts(apkPath: ToolPath): PureToolOperation<String> = InspectCerts(apkPath)

    fun hasClassesDex(apkPath: ToolPath): PureToolOperation<Boolean> = HasClassesDex(apkPath)

    fun hasOatDex(apkPath: ToolPath): PureToolOperation<Boolean> = HasOatDex(apkPath)

    data class InspectCerts(val apkPath: ToolPath) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", INSPECT_CERTS_SCRIPT, "sh", apkPath.value)

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }

    data class HasClassesDex(val apkPath: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = BOOL_EXITS

        override fun getArguments(): List<String> = listOf("-c", HAS_CLASSES_DEX_SCRIPT, "sh", apkPath.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }

    data class HasOatDex(val apkPath: ToolPath) : PureToolOperation<Boolean> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY
        override val acceptedExitCodes: Set<Int> = LS_GLOB_EXITS

        override fun getArguments(): List<String> = listOf("-c", HAS_OAT_DEX_SCRIPT, "sh", apkPath.value)

        override fun parseResult(result: CommandExecutionResult): Boolean = result.exitCode == 0
    }
}

/** Typed operations for workspace folder usage measurements and stock fstab logical partition checks. */
object StorageOps {
    internal const val USAGE_SCRIPT: String =
        "r=\"\$1\"; shift; for p in \"\$@\"; do [ -e \"\$r/\$p\" ] && printf '%s\\t%s\\n' \"\$p\" " +
            "\"\$(du -sb \"\$r/\$p\" | cut -f1)\"; done; printf '.\\t%s\\n' \"\$(du -sb \"\$r\" | cut -f1)\""

    fun usage(root: ToolPath, paths: List<String>): PureToolOperation<String> = Usage(root, paths)

    data class Usage(val root: ToolPath, val paths: List<String>) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", USAGE_SCRIPT, "sh", root.value) + paths

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}

/** Typed operation for reading dynamic (`logical`) partition declarations from stock fstabs. */
object DeviceFirmwareOps {
    internal const val LOGICAL_SCRIPT: String = """
            cat "$1"/vendor/etc/fstab.* "$1"/odm/etc/fstab.* 2>/dev/null |
              awk '$1 !~ /^#/ && $5 ~ /(^|,)logical(,|$)/ {
                p = $2; sub(/^\//, "", p); if (!(p in s)) { s[p] = 1; print p } }'
        """

    fun logicalPartitions(extractedDir: ToolPath): PureToolOperation<List<String>> = LogicalPartitions(extractedDir)

    data class LogicalPartitions(val extractedDir: ToolPath) : PureToolOperation<List<String>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", LOGICAL_SCRIPT, "sh", extractedDir.value)

        override fun parseResult(result: CommandExecutionResult): List<String> =
            result.stdout.lines().map(String::trim).filter(String::isNotEmpty)
    }
}

/** Typed operation for batch-reading platform SELinux/fs_config labelling files in one call. */
object PlatformMetadataOps {
    internal const val READ_SCRIPT: String = """
    t="$1"; shift
    for f; do [ -f "${'$'}t/${'$'}f" ] && [ ! -L "${'$'}t/${'$'}f" ] && { echo "== ${'$'}f"; base64 -w0 "${'$'}t/${'$'}f"; echo; }; done
    exit 0
"""

    fun read(treeDir: ToolPath, relativeFiles: List<String>): PureToolOperation<String> = Read(treeDir, relativeFiles)

    data class Read(val treeDir: ToolPath, val relativeFiles: List<String>) : PureToolOperation<String> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", READ_SCRIPT, "sh", treeDir.value) + relativeFiles

        override fun parseResult(result: CommandExecutionResult): String = result.stdout
    }
}
