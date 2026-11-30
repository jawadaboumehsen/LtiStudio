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

    internal const val LABELS_SCRIPT: String = """
        set -e
        w="$1"; d="$2"
        j=$(sed -n 's/.*"executable" *: *"\([^"]*\)".*/\1/p' "${'$'}HOME/.ltirom/tools.d/apktool.json" 2>/dev/null)
        [ -f "${'$'}j" ] || { echo "apktool is not installed" >&2; exit 3; }
        c="${'$'}HOME/.ltirom/cache/aapt2-$(sha256sum "${'$'}j" | cut -c1-12)"
        [ -x "${'$'}c/aapt2" ] || { mkdir -p "${'$'}c" && unzip -ojq "${'$'}j" prebuilt/linux/aapt2 -d "${'$'}c" && chmod 755 "${'$'}c/aapt2"; }
        rm -rf "${'$'}d" && mkdir -p "${'$'}d"
        t=$(mktemp -d)
        trap 'rm -rf "${'$'}t"' EXIT
        export A="${'$'}c/aapt2" W="${'$'}w" T="${'$'}t" D="${'$'}d"
        find "${'$'}w" -mindepth 3 -maxdepth 7 -type f -name '*.apk' -print0 | xargs -0 -r -P8 -n1 sh -c '
        h=$(printf %s "$1" | sha1sum | cut -c1-16)
        b=$("${'$'}A" dump badging "$1" 2>/dev/null || true)
        l=$(printf "%s\n" "${'$'}b" | sed -n "s/^application-label:.\(.*\).$/\1/p" | head -n1)
        i=$(printf "%s\n" "${'$'}b" | sed -n "s/^application-icon-[0-9]*:.\(.*\).$/\1/p" | grep -Ei "\.(png|webp)$" | tail -n1)
        if [ -z "${'$'}i" ]; then
          n=$(printf "%s\n" "${'$'}b" | sed -n "s/^application-icon-[0-9]*:.\(.*\).$/\1/p" | tail -n1 | sed "s#.*/##; s#\.[a-z]*\$##")
          [ -n "${'$'}n" ] && i=$(unzip -Z1 "$1" 2>/dev/null | grep -E "^res/(mipmap|drawable)[^/]*/${'$'}n\.(png|webp)$" | sort | tail -n1)
        x=$(printf "%s\n" "${'$'}b" | sed -n "s/^application-icon-[0-9]*:.\(.*\.xml\).$/\1/p" | tail -n1)
        if [ -z "${'$'}i" ] && [ -n "${'$'}x" ]; then
          r=$("${'$'}A" dump resources "${'$'}1" 2>/dev/null || true)
          v="${'$'}D/${'$'}h.vec"
          { echo "== root"; "${'$'}A" dump xmltree --file "${'$'}x" "${'$'}1" 2>/dev/null; } > "${'$'}v"
          for p in 1 2 3; do
            for id in $(sed -n "s/.*=@\(0x7f[0-9a-f]*\).*/\1/p" "${'$'}v" | sort -u); do
              grep -q "^== ${'$'}id " "${'$'}v" && continue
              e=$(printf "%s\n" "${'$'}r" | sed -n "/resource ${'$'}id /,/^ *\(resource\|type\) /p" | grep -E "\(file\)|#[0-9a-f]" || true)
              f=$(printf "%s\n" "${'$'}e" | grep -oE "res/[^ ]*\.(png|webp)" | tail -n1 || true)
              [ -n "${'$'}f" ] || f=$(printf "%s\n" "${'$'}e" | grep -oE "res/[^ ]*\.xml" | tail -n1 || true)
              c=$(printf "%s\n" "${'$'}e" | grep -oE "#[0-9a-f]{6,8}" | tail -n1 || true)
              case "${'$'}f" in
                *.xml) { echo "== ${'$'}id xml"; "${'$'}A" dump xmltree --file "${'$'}f" "${'$'}1" 2>/dev/null; } >> "${'$'}v" ;;
                ?*) n="${'$'}h-$(printf %s "${'$'}f" | sha1sum | cut -c1-8).img"
                    unzip -p "${'$'}1" "${'$'}f" > "${'$'}D/${'$'}n" 2>/dev/null && echo "== ${'$'}id img ${'$'}n" >> "${'$'}v" ;;
                *) [ -z "${'$'}c" ] || echo "== ${'$'}id color ${'$'}c" >> "${'$'}v" ;;
              esac
            done
          done
        fi
        fi
        {
          echo "@ ${'$'}{1#${'$'}W/}"
          [ -n "${'$'}l" ] && echo "label ${'$'}l"
          if [ -n "${'$'}i" ] && unzip -p "$1" "${'$'}i" > "${'$'}D/${'$'}h.img" 2>/dev/null && [ -s "${'$'}D/${'$'}h.img" ]; then echo "icon ${'$'}h.img"; elif [ -s "${'$'}D/${'$'}h.vec" ]; then echo "icon ${'$'}h.vec"; else rm -f "${'$'}D/${'$'}h.img"; fi
        } > "${'$'}T/${'$'}h"
        ' sh
        cat "${'$'}t"/* 2>/dev/null || true
    """

    internal const val SIGNERS_SCRIPT: String = """
        set -e
        w="$1"
        t=$(mktemp -d)
        trap 'rm -rf "${'$'}t"' EXIT
        cat > "${'$'}t/Signers.java" <<'JAVA'
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.cert.*;
import java.util.*;
import java.util.zip.*;

public class Signers {
    static final ByteOrder LE = ByteOrder.LITTLE_ENDIAN;

    public static void main(String[] a) throws Exception {
        Path root = Paths.get(a[0]);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        StringBuilder out = new StringBuilder();
        for (String line; (line = in.readLine()) != null; ) {
            Path p = Paths.get(line);
            X509Certificate c = null;
            try { c = blockCert(p, cf); } catch (Exception e) { }
            if (c == null) try { c = v1Cert(p, cf); } catch (Exception e) { }
            out.append("@ ").append(root.relativize(p)).append('\n');
            if (c != null) {
                byte[] d = MessageDigest.getInstance("SHA-256").digest(c.getEncoded());
                StringBuilder h = new StringBuilder();
                for (int i = 0; i < 8; i++) h.append(String.format("%02x", d[i]));
                out.append("signer ").append(h).append(' ')
                    .append(c.getSubjectX500Principal().getName("RFC2253")).append('\n');
            }
        }
        System.out.print(out);
    }

    static ByteBuffer read(FileChannel ch, long at, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n).order(LE);
        while (b.hasRemaining()) if (ch.read(b, at + b.position()) < 0) throw new EOFException();
        b.flip();
        return b;
    }

    static ByteBuffer lengthPrefixed(ByteBuffer b) {
        int n = b.getInt();
        ByteBuffer r = b.slice().order(LE);
        r.limit(n);
        b.position(b.position() + n);
        return r;
    }

    static X509Certificate blockCert(Path p, CertificateFactory cf) throws Exception {
        try (FileChannel ch = FileChannel.open(p)) {
            long size = ch.size();
            int tail = (int) Math.min(size, 65557);
            ByteBuffer t = read(ch, size - tail, tail);
            int eocd = -1;
            for (int i = tail - 22; i >= 0; i--) if (t.getInt(i) == 0x06054b50) { eocd = i; break; }
            if (eocd < 0) return null;
            long cd = t.getInt(eocd + 16) & 0xffffffffL;
            if (cd < 32) return null;
            ByteBuffer foot = read(ch, cd - 24, 24);
            if (!"APK Sig Block 42".equals(new String(foot.array(), 8, 16, "US-ASCII"))) return null;
            long blockSize = foot.getLong(0);
            ByteBuffer pairs = read(ch, cd - blockSize, (int) (blockSize - 24));
            ByteBuffer v2 = null, v3 = null;
            while (pairs.remaining() >= 12) {
                long len = pairs.getLong();
                int id = pairs.getInt();
                ByteBuffer v = pairs.slice().order(LE);
                v.limit((int) len - 4);
                pairs.position(pairs.position() + (int) len - 4);
                if (id == 0xf05368c0) v3 = v; else if (id == 0x7109871a) v2 = v;
            }
            ByteBuffer scheme = v3 != null ? v3 : v2;
            if (scheme == null) return null;
            ByteBuffer signedData = lengthPrefixed(lengthPrefixed(lengthPrefixed(scheme)));
            lengthPrefixed(signedData);
            ByteBuffer cert = lengthPrefixed(lengthPrefixed(signedData));
            byte[] der = new byte[cert.remaining()];
            cert.get(der);
            return (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(der));
        }
    }

    static X509Certificate v1Cert(Path p, CertificateFactory cf) throws Exception {
        try (ZipFile z = new ZipFile(p.toFile())) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry en = e.nextElement();
                String n = en.getName().toUpperCase(Locale.ROOT);
                boolean block = n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC");
                if (!n.startsWith("META-INF/") || !block) continue;
                try (InputStream is = z.getInputStream(en)) {
                    Collection<? extends Certificate> cs = cf.generateCertificates(is);
                    if (!cs.isEmpty()) return (X509Certificate) cs.iterator().next();
                }
            }
        }
        return null;
    }
}
JAVA
        find "${'$'}w" -mindepth 3 -maxdepth 7 -type f -name '*.apk' | java "${'$'}t/Signers.java" "${'$'}w"
    """

    fun signatures(workDir: ToolPath): PureToolOperation<List<String>> = Signatures(workDir)

    fun manifests(workDir: ToolPath): PureToolOperation<Map<String, ApkManifestFacts>> = Manifests(workDir)

    fun labels(workDir: ToolPath, iconDir: ToolPath): PureToolOperation<Map<String, ApkManifestFacts>> =
        Labels(workDir, iconDir)

    fun signers(workDir: ToolPath): PureToolOperation<Map<String, ApkManifestFacts>> = Signers(workDir)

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

    data class Labels(val workDir: ToolPath, val iconDir: ToolPath) : PureToolOperation<Map<String, ApkManifestFacts>> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf("-c", LABELS_SCRIPT, "sh", workDir.value, iconDir.value)

        override fun parseResult(result: CommandExecutionResult): Map<String, ApkManifestFacts> =
            parseManifests(result.stdout)
    }

    data class Signers(val workDir: ToolPath) : PureToolOperation<Map<String, ApkManifestFacts>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", SIGNERS_SCRIPT, "sh", workDir.value)

        override fun parseResult(result: CommandExecutionResult): Map<String, ApkManifestFacts> =
            parseManifests(result.stdout)
    }
}
