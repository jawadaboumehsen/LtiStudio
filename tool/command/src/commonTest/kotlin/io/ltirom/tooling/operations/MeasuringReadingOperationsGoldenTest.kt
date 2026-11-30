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
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk
import io.ltirom.tooling.core.toStep
import org.ide.lti.core.model.run.StepCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeasuringReadingOperationsGoldenTest {
    private val ws = "/home/user/ws"

    @Test
    fun `RunRecord read matches script and parses record output`() {
        val op = RunRecord.read(ToolPath(ws), "records/run-42")
        assertEquals(ToolRisk.READ_ONLY, op.risk)
        val expectedScript = """cd "$1" || exit 1
d="$2"
[ -d "${'$'}d" ] && [ ! -L "${'$'}d" ] || exit 0
[ -f "${'$'}d/keys.tsv" ] && printf 'record\tyes\n'
for f in modules-plan.json debloat-result.json device-check.json; do
  [ -f "${'$'}d/${'$'}f" ] && printf '%s\t%s\n' "${'$'}f" "${'$'}(tr -d '\n\r' < "${'$'}d/${'$'}f")"
done
[ -f "${'$'}d/keys.tsv" ] && cat "${'$'}d/keys.tsv"
exit 0"""
        assertEquals(
            StepCommand("sh", listOf("-c", expectedScript, "sh", ws, "records/run-42"), ws),
            op.toStep(ws),
        )

        val parsed = op.parseResult(
            CommandExecutionResult(
                0,
                "record\tyes\nmodules-plan.json\t{}\ndebloat-result.json\t{\"enabled\":true}\n" +
                    "device-check.json\t{\"ok\":true}\ncert\tAB:CD\navb\tdeadbeef\n",
                "",
                5L,
            ),
        )
        assertTrue(parsed.present)
        assertEquals("{}", parsed.modulesPlanJson)
        assertEquals("{\"enabled\":true}", parsed.debloatResultJson)
        assertEquals("{\"ok\":true}", parsed.deviceCheckJson)
        assertEquals("AB:CD", parsed.certificateSha256)
        assertEquals("deadbeef", parsed.avbKeySha256)
        assertFalse(op.parseResult(CommandExecutionResult(0, "", "", 1L)).present)
    }

    @Test
    fun `Image measure matches script and parses tab-separated measurements`() {
        val images = listOf(ToolPath("$ws/out/images/system.img"), ToolPath("$ws/out/images/vendor.img"))
        val op = Image.measure(images)
        assertEquals(ToolRisk.READ_ONLY, op.risk)
        val expectedScript = """for f; do
  [ -f "${'$'}f" ] || continue
  n=${'$'}{f##*/}
  s=${'$'}(sha256sum "${'$'}f" | cut -d' ' -f1)
  printf '%s\t%s\t%s\n' "${'$'}{n%.img}" "${'$'}(stat -c %s "${'$'}f")" "${'$'}s"
done"""
        assertEquals(
            StepCommand(
                "sh",
                listOf("-c", expectedScript, "sh", "$ws/out/images/system.img", "$ws/out/images/vendor.img"),
                null,
            ),
            op.toStep(),
        )

        val sha = "a".repeat(64)
        val parsed = op.parseResult(CommandExecutionResult(0, "system\t4096\t$sha\nbroken\tline\n", "", 3L))
        assertEquals(mapOf("system" to MeasuredImage("system", 4096L, sha)), parsed)
    }

    @Test
    fun `Ext4 measureTree matches script and parses size and entries`() {
        val op = Ext4.measureTree(ToolPath("$ws/work/system"))
        assertEquals(ToolRisk.READ_ONLY, op.risk)
        val expectedScript =
            "printf '%s %s\\n' \"\$(du -sb --apparent-size \"\$1\" | cut -f1)\" \"\$(find \"\$1\" | wc -l)\""
        assertEquals(
            StepCommand("sh", listOf("-c", expectedScript, "sh", "$ws/work/system"), ws),
            op.toStep(ws),
        )

        val measured = op.parseResult(CommandExecutionResult(0, "1048576 250\n", "", 2L))
        assertEquals(TreeMeasure(1_048_576L, 250L), measured)
        assertEquals(314L, measured?.inodes)
        assertNull(op.parseResult(CommandExecutionResult(0, "bad", "", 1L)))
    }

    @Test
    fun `Fstab find findData and findVerified match scripts byte for byte`() {
        val work = ToolPath("$ws/work")

        val findOp = Fstab.find(work)
        val expectedFind = "cd \"\$1\" && find . -path './*/etc/fstab*' -type f | sed 's#^\\./##' || true"
        assertEquals(StepCommand("sh", listOf("-c", expectedFind, "sh", "$ws/work"), ws), findOp.toStep(ws))
        assertEquals(
            listOf("vendor/etc/fstab.qcom"),
            findOp.parseResult(CommandExecutionResult(0, "vendor/etc/fstab.qcom\n", "", 1L)),
        )

        val findDataOp = Fstab.findData(work)
        val expectedFindData =
            "cd \"\$1\" && grep -rlE '^[^#[:space:]]+[[:space:]]+/data[[:space:]]' --include='fstab*' . | sed 's#^\\./##' || true"
        assertEquals(StepCommand("sh", listOf("-c", expectedFindData, "sh", "$ws/work"), ws), findDataOp.toStep(ws))

        val findVerifiedOp = Fstab.findVerified(work)
        val expectedVerified =
            "cd \"\$1\" && grep -rlE '[[:space:],](avb|avb_keys|verify|verifyatboot)([=,[:space:]]|$)' --include='fstab*' . | sed 's#^\\./##' || true"
        assertEquals(StepCommand("sh", listOf("-c", expectedVerified, "sh", "$ws/work"), ws), findVerifiedOp.toStep(ws))
    }

    @Test
    fun `Mounts table matches script byte for byte and parses mount rows`() {
        val op = Mounts.table(ToolPath(ws))
        assertEquals(ToolRisk.READ_ONLY, op.risk)
        val expectedScript = """
        w="$1"; u="$2"; m="${'$'}{3:-}"
        for f in "${'$'}w"/work/vendor/etc/fstab.* "${'$'}w"/work/odm/etc/fstab.*; do
          [ -f "${'$'}f" ] && sed "s#^#${'$'}{f#"${'$'}w"/}\t#" "${'$'}f"
        done
        t=${'$'}(mktemp -d); trap 'rm -rf "${'$'}t"' EXIT
        # The fstab nodes of a device tree as fstab lines: <dev> /<name> <type> <mnt_flags> <fsmgr_flags>.
        dtfstab() {
          dtc -q -I dtb -O dts "$1" 2>/dev/null | awk -v src="$2" '
            /\{[ \t]*$/ { line = $0; sub(/[ \t]*\{[ \t]*$/, "", line); n = split(line, w, /[ \t]+/)
              d++; path[d] = w[n]; if (path[d - 1] == "fstab") { cur = w[n]; split("", p) } next }
            /^[ \t]*\};/ { if (cur != "" && path[d - 1] == "fstab" && path[d] == cur) {
                printf "%s\t%s%s /%s %s %s %s\n", src, (p["status"] == "disabled" ? "#" : ""),
                  (p["dev"] != "" ? p["dev"] : "none"), cur, p["type"],
                  (p["mnt_flags"] != "" ? p["mnt_flags"] : "defaults"),
                  (p["fsmgr_flags"] != "" ? p["fsmgr_flags"] : "defaults"); cur = "" }
              d--; next }
            cur != "" && /=/ { k = $1; v = $0; sub(/^[^=]*=[ \t]*/, "", v); sub(/;[ \t]*$/, "", v); gsub(/"/, "", v)
              p[k] = v }'
        }
        for img in "${'$'}w"/work/kernel/*.img; do
          [ -f "${'$'}img" ] || continue
          n=${'$'}(basename "${'$'}img"); mkdir -p "${'$'}t/${'$'}n/r"
          if [ "${'$'}n" = dtbo.img ]; then
            [ -n "${'$'}m" ] || continue
            mkdir -p "${'$'}t/dtbo" && ( cd "${'$'}t/dtbo" && "${'$'}m" dump "${'$'}img" -b dt >/dev/null 2>&1 ) || continue
            for o in "${'$'}t"/dtbo/dt.*; do [ -f "${'$'}o" ] && dtfstab "${'$'}o" "dtbo.img:${'$'}(basename "${'$'}o")"; done
            continue
          fi
          "${'$'}u" --boot_img "${'$'}img" --out "${'$'}t/${'$'}n/u" >/dev/null 2>&1 || continue
          [ -s "${'$'}t/${'$'}n/u/dtb" ] && dtfstab "${'$'}t/${'$'}n/u/dtb" "${'$'}n:dtb"
          for rd in "${'$'}t/${'$'}n/u"/ramdisk "${'$'}t/${'$'}n/u"/vendor_ramdisk*; do
            [ -s "${'$'}rd" ] || continue
            ( cd "${'$'}t/${'$'}n/r" && { lz4 -dc "${'$'}rd" 2>/dev/null || zstd -dc "${'$'}rd" 2>/dev/null ||
              gzip -dc "${'$'}rd" 2>/dev/null || cat "${'$'}rd"; } | cpio -idmu --quiet 2>/dev/null ) || true
          done
          find "${'$'}t/${'$'}n/r" -type f -name 'fstab.*' | while read -r f; do
            sed "s#^#${'$'}n:${'$'}{f#"${'$'}t/${'$'}n/r/"}\t#" "${'$'}f"
          done
        done
    """
        assertEquals(
            StepCommand("sh", listOf("-c", expectedScript, "sh", ws, "unpack_bootimg", "mkdtboimg"), ws),
            op.toStep(ws),
        )

        val scan = op.parseResult(
            CommandExecutionResult(
                0,
                "work/vendor/etc/fstab.qcom\tsystem /system erofs ro wait,logical\n" +
                    "vendor_boot.img:dtb\t/dev/block/by-name/vendor /vendor ext4 ro wait,logical\n",
                "",
                4L,
            ),
        )
        assertEquals(2, scan.entries.size)
        assertTrue(scan.deviceTreeInUse)
    }

    @Test
    fun `Links exists and list match scripts byte for byte and parse results`() {
        val existsOp = Links.exists(ToolPath("$ws/work"), listOf("system/bin/sh", "vendor/lib/missing.so"))
        val expectedExists = "r=\"\$1\"; shift; for p in \"\$@\"; do [ -e \"\$r/\$p\" ] || printf '%s\\n' \"\$p\"; done"
        assertEquals(
            StepCommand(
                "sh",
                listOf("-c", expectedExists, "sh", "$ws/work", "system/bin/sh", "vendor/lib/missing.so"),
                ws,
            ),
            existsOp.toStep(ws),
        )
        assertEquals(
            setOf("vendor/lib/missing.so"),
            existsOp.parseResult(CommandExecutionResult(0, "vendor/lib/missing.so\n", "", 1L)),
        )

        val listOp = Links.list(ToolPath("$ws/work"), listOf("system", "vendor"))
        val expectedList =
            "r=\"\$1\"; shift; for p in \"\$@\"; do [ -d \"\$r/\$p\" ] || continue; printf 'P\\t%s\\n' \"\$p\"; " +
                "find \"\$r/\$p\" -type l -printf \"L\\t\$p\\t%P\\t%l\\n\"; done; [ -d \"\$r/system\" ] && " +
                "find \"\$r/system\" -mindepth 1 -maxdepth 1 -type d -empty -printf 'E\\t%P\\n'; true"
        assertEquals(
            StepCommand("sh", listOf("-c", expectedList, "sh", "$ws/work", "system", "vendor"), ws),
            listOp.toStep(ws),
        )
        val listing = listOp.parseResult(
            CommandExecutionResult(0, "P\tsystem\nP\tvendor\nL\tsystem\tbin/sh\ttoybox\nE\tdata\n", "", 1L),
        )
        assertEquals(mapOf("/bin/sh" to "toybox"), listing.links)
        assertEquals(setOf("data"), listing.runtimeRoots)
    }

    @Test
    fun `Apk signatures and manifests match scripts byte for byte and parse output`() {
        val sigOp = Apk.signatures(ToolPath("$ws/work"))
        val expectedSig = """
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
        assertEquals(StepCommand("sh", listOf("-c", expectedSig, "sh", "$ws/work"), ws), sigOp.toStep(ws))
        assertEquals(
            listOf("product/app/A.apk", "system/app/B.apk"),
            sigOp.parseResult(CommandExecutionResult(0, "system/app/B.apk\nproduct/app/A.apk\n", "", 1L)),
        )

        val manOp = Apk.manifests(ToolPath("$ws/work"))
        val expectedMan = """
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
        assertEquals(StepCommand("sh", listOf("-c", expectedMan, "sh", "$ws/work"), ws), manOp.toStep(ws))
        val manifests = manOp.parseResult(
            CommandExecutionResult(0, "@ system/app/Foo/Foo.apk\npkg com.example.foo\npersistent\nsdk 35\n", "", 1L),
        )
        val foo = assertNotNull(manifests["system/app/Foo/Foo.apk"])
        assertEquals("com.example.foo", foo.packageId)
        assertTrue(foo.persistent)
        assertEquals(35, foo.targetSdk)

        val lblOp = Apk.labels(ToolPath("$ws/work"), ToolPath("$ws/workbench/icons"))
        assertEquals(
            StepCommand(
                "sh",
                listOf("-c", Apk.LABELS_SCRIPT, "sh", "$ws/work", "$ws/workbench/icons"),
                ws,
            ),
            lblOp.toStep(ws),
        )
        val labeled = lblOp.parseResult(
            CommandExecutionResult(0, "@ system/app/Foo/Foo.apk\nlabel Foo\nicon abc.img\n", "", 1L),
        )
        assertEquals("Foo", labeled["system/app/Foo/Foo.apk"]?.label)
        assertEquals("abc.img", labeled["system/app/Foo/Foo.apk"]?.icon)

        val sgnOp = Apk.signers(ToolPath("$ws/work"))
        assertEquals(StepCommand("sh", listOf("-c", Apk.SIGNERS_SCRIPT, "sh", "$ws/work"), ws), sgnOp.toStep(ws))
        val signed = sgnOp.parseResult(
            CommandExecutionResult(0, "@ system/app/Foo/Foo.apk\nsigner 0123456789abcdef CN=Platform\n", "", 1L),
        )
        assertEquals("CN=Platform", signed["system/app/Foo/Foo.apk"]?.signer)
        assertEquals("0123456789abcdef", signed["system/app/Foo/Foo.apk"]?.signerDigest)
    }

    @Test
    fun `Selinux labelDump and Odin md5 match scripts byte for byte and parse output`() {
        val selOp = Selinux.labelDump(ToolPath("$ws/mnt"))
        val expectedSel =
            "getfattr -R -h -n security.selinux --absolute-names \"\$1\" || exit; " +
                "getfattr -R -h -n security.capability -e hex --absolute-names \"\$1\" 2>/dev/null; exit 0"
        assertEquals(StepCommand("sh", listOf("-c", expectedSel, "sh", "$ws/mnt"), ws), selOp.toStep(ws))
        val dump = selOp.parseResult(
            CommandExecutionResult(
                0,
                "# file: $ws/mnt/bin/run-as\nsecurity.selinux=\"u:object_r:runas_exec:s0\"\n" +
                    "security.capability=0x00000002c0000000000000000000000000000000\n",
                "",
                1L,
            ),
        )
        assertEquals("u:object_r:runas_exec:s0", dump.labels["$ws/mnt/bin/run-as"])
        assertEquals("0xc0", dump.capabilities["$ws/mnt/bin/run-as"])

        val odinOp = Odin.md5(ToolPath("$ws/firmware/raw/AP.tar.md5"))
        val expectedOdin =
            "LINE=\$(tail -c 512 \"\$1\" | grep -aoE '[0-9a-f]{32}  [^[:cntrl:]]+\$' | tail -n 1) && " +
                "[ -n \"\$LINE\" ] && DECLARED=\${LINE%% *} && " +
                "SIZE=\$(( \$(stat -c %s \"\$1\") - \${#LINE} - 1 )) && " +
                "ACTUAL=\$(head -c \"\$SIZE\" \"\$1\" | md5sum | cut -d' ' -f1) && " +
                "[ \"\$DECLARED\" = \"\$ACTUAL\" ]"
        assertEquals(
            StepCommand("sh", listOf("-c", expectedOdin, "sh", "$ws/firmware/raw/AP.tar.md5"), ws),
            odinOp.toStep(ws),
        )
        assertTrue(odinOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
    }
}
