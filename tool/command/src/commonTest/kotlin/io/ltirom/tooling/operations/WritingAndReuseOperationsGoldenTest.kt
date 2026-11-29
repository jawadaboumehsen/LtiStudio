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
import kotlin.test.assertTrue

class WritingAndReuseOperationsGoldenTest {
    private val ws = "/home/user/ws"

    @Test
    fun `Firmware unpackTars and checkZeros match scripts byte for byte`() {
        val unpackOp = Firmware.unpackTars(ToolPath("$ws/firmware/raw"))
        assertEquals(ToolRisk.HOST_WRITE, unpackOp.risk)
        val expectedUnpack = """
for f in "$1"/*; do
  if [ "${'$'}(dd if="${'$'}f" bs=1 skip=257 count=5 2>/dev/null)" = ustar ]; then
    tar -xf "${'$'}f" -C "$1" && rm -f "${'$'}f" || exit 1
  fi
done"""
        assertEquals(
            StepCommand("sh", listOf("-c", expectedUnpack, "sh", "$ws/firmware/raw"), ws),
            unpackOp.toStep(ws),
        )

        val zerosOp = Firmware.checkZeros(ToolPath("$ws/firmware/extracted/odm.img"))
        val expectedZeros = "cmp -s -n \"$(stat -c %s \"$1\")\" \"$1\" /dev/zero && echo zeros || echo data"
        assertEquals(
            StepCommand("sh", listOf("-c", expectedZeros, "sh", "$ws/firmware/extracted/odm.img"), ws),
            zerosOp.toStep(ws),
        )
        assertTrue(zerosOp.parseResult(CommandExecutionResult(0, "zeros\n", "", 1L)))
        assertFalse(zerosOp.parseResult(CommandExecutionResult(0, "data\n", "", 1L)))
    }

    @Test
    fun `Ext4 writeSidecars and F2fs writeSidecars and readback match scripts byte for byte`() {
        val ext4Op = Ext4.writeSidecars(
            fsConfig = ToolPath("$ws/work/configs/fs_config-system"),
            fileContexts = ToolPath("$ws/work/configs/file_context-system"),
            outDir = ToolPath("$ws/out/ext4/system"),
            partition = "system",
        )
        assertEquals(ToolRisk.HOST_WRITE, ext4Op.risk)
        val expectedExt4 = """
        set -e
        p="$4"
        cp "$1" "$3/fs_config"; cp "$2" "$3/file_contexts"
        if [ "${'$'}p" = system ]; then r=/; lf='/lost\+found'; k=lost+found; else r=/${'$'}p; lf="/${'$'}p/lost\\+found"; k=${'$'}p/lost+found; fi
        l=${'$'}(awk -v r="${'$'}r" '${'$'}1==r{print ${'$'}2; exit}' "$3/file_contexts")
        printf '%s %s\n' "${'$'}lf" "${'$'}{l:-u:object_r:system_file:s0}" >> "$3/file_contexts"
        printf '%s 0 0 700 capabilities=0x0\n' "${'$'}k" >> "$3/fs_config"
    """
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    expectedExt4,
                    "sh",
                    "$ws/work/configs/fs_config-system",
                    "$ws/work/configs/file_context-system",
                    "$ws/out/ext4/system",
                    "system",
                ),
                ws,
            ),
            ext4Op.toStep(ws),
        )

        val f2fsOp = F2fs.writeSidecars(
            fsConfig = ToolPath("$ws/work/configs/fs_config-vendor"),
            fileContexts = ToolPath("$ws/work/configs/file_context-vendor"),
            outDir = ToolPath("$ws/out/f2fs/vendor"),
            partition = "vendor",
            treeDir = ToolPath("$ws/work/vendor"),
        )
        val expectedF2fs = """
        set -e
        p="$4"
        if [ "${'$'}p" = system ]; then m=/; k='^ '; else m=/${'$'}p; k='^/ '; fi
        l=${'$'}(awk -v r="${'$'}m" '${'$'}1==r{print ${'$'}2; exit}' "$2")
        cp "$2" "$3/file_contexts"
        printf '%s %s\n' "${'$'}m${'$'}m" "${'$'}{l:-u:object_r:system_file:s0}" >> "$3/file_contexts"
        o=${'$'}(grep -m1 "${'$'}k" "$1" | awk '{print ${'$'}(NF-3)":"${'$'}(NF-2)}')
        printf '%s %s %s\n' "${'$'}(du -sb --apparent-size "$5" | cut -f1)" "${'$'}(find "$5" | wc -l)" "${'$'}{o:-0:0}"
    """
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    expectedF2fs,
                    "sh",
                    "$ws/work/configs/fs_config-vendor",
                    "$ws/work/configs/file_context-vendor",
                    "$ws/out/f2fs/vendor",
                    "vendor",
                    "$ws/work/vendor",
                ),
                ws,
            ),
            f2fsOp.toStep(ws),
        )
        assertEquals(
            F2fsPreparedTree(TreeMeasure(2048L, 12L), "0:2000"),
            f2fsOp.parseResult(CommandExecutionResult(0, "2048 12 0:2000\n", "", 1L)),
        )

        val readbackOp = F2fs.readback(
            image = ToolPath("$ws/out/images/vendor.img"),
            destDir = ToolPath("$ws/out/verify/vendor"),
            keepTree = false,
        )
        val expectedReadback = """
        set -e
        rm -rf "$3"; mkdir -p "$3"
        "$1" -r -P -L -y -o "$3" "$2" >/dev/null
        find "$3" ! -type l -exec stat -c '%u %g %a %n' {} +
        find "$3" -type l -exec stat -c '%u %g L %n' {} +
        echo '#--'
        getfattr -R -h -n security.selinux --absolute-names "$3" || true
        getfattr -R -h -n security.capability -e hex --absolute-names "$3" 2>/dev/null || true
        [ "$4" = keep ] || rm -rf "$3"
    """
        assertEquals(
            StepCommand(
                "fakeroot",
                listOf(
                    "sh",
                    "-c",
                    expectedReadback,
                    "sh",
                    "dump.f2fs",
                    "$ws/out/images/vendor.img",
                    "$ws/out/verify/vendor",
                ),
                ws,
            ),
            readbackOp.toStep(ws),
        )
        val keepReadbackOp = F2fs.readback(
            ToolPath("$ws/extracted/vendor.img"),
            ToolPath("$ws/extracted/vendor"),
            keepTree = true,
        )
        assertEquals("keep", keepReadbackOp.toStep(ws).args.last())
    }

    @Test
    fun `Zip normalizeTimestamps and Partition operations match scripts byte for byte`() {
        val zipOp = Zip.normalizeTimestamps(ToolPath("$ws/out/package/.stage"), "1640995200")
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    "find \"\$1\" -exec touch -h -d \"@\$2\" {} +",
                    "sh",
                    "$ws/out/package/.stage",
                    "1640995200",
                ),
                ws,
            ),
            zipOp.toStep(ws),
        )

        val copyOp = Partition.copyStock(
            ToolPath("$ws/firmware/extracted/vendor.img"),
            ToolPath("$ws/out/images/vendor.img"),
        )
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    "rm -f \"\$2\" && cp --reflink=auto \"\$1\" \"\$2\"",
                    "sh",
                    "$ws/firmware/extracted/vendor.img",
                    "$ws/out/images/vendor.img",
                ),
                ws,
            ),
            copyOp.toStep(ws),
        )

        val editOp = Partition.editTree(ToolPath("$ws/work/system"), "app/Bloat.apk", "Keep.apk")
        assertEquals(
            listOf("-c", Partition.EDIT_TREE_SCRIPT, "sh", "$ws/work/system", "app/Bloat.apk", "Keep.apk"),
            editOp.toStep(ws).args,
        )

        val companionsOp = Partition.cleanStaleCompanions(
            ToolPath("$ws/work/system/framework/services.jar"),
            remove = false,
        )
        assertEquals(
            listOf("system/framework/oat/arm64/services.odex"),
            companionsOp.parseResult(CommandExecutionResult(0, "system/framework/oat/arm64/services.odex\n", "", 1L)),
        )
    }

    @Test
    fun `Image reuse fingerprint and Avb eraseFooterIfPresent match scripts byte for byte`() {
        val fpOp = Image.fingerprint(
            treeDir = ToolPath("$ws/work/odm"),
            fsConfig = ToolPath("$ws/work/configs/fs_config-odm"),
            fileContexts = ToolPath("$ws/work/configs/file_context-odm"),
            image = ToolPath("$ws/out/images/odm.img"),
            recipeFile = ToolPath("$ws/out/images/odm.recipe"),
            recipe = "5|erofs|lz4hc,9|false||4096|",
        )
        val expectedFp = """
t=${'$'}(mktemp -d) || exit 1; trap 'rm -rf "${'$'}t"' EXIT
cd "$1" || exit 1
find . -printf '%P\t%y\t%s\t%m\t%l\n' > "${'$'}t/l" || exit 1
find . -type f -print0 > "${'$'}t/f" || exit 1
xargs -0 -r -P8 -n64 md5sum < "${'$'}t/f" > "${'$'}t/m" || exit 1
cat "$2" "$3" > "${'$'}t/s" || exit 1
fp=${'$'}( { printf '%s\n' "$6"; LC_ALL=C sort "${'$'}t/l"; LC_ALL=C sort "${'$'}t/m"; cat "${'$'}t/s"; } | sha256sum | cut -d' ' -f1)
# The image recorded with it is this very file (size, times, inode): one put there by hand is not reused.
if [ -f "$4" ] && [ -f "$5" ] && [ "${'$'}(cat "$5")" = "${'$'}fp ${'$'}(stat -c '%s %y %z %i' "$4")" ]; then
  echo "same ${'$'}fp"
else
  echo "changed ${'$'}fp"
fi"""
        assertEquals(
            StepCommand(
                "sh",
                listOf(
                    "-c",
                    expectedFp,
                    "sh",
                    "$ws/work/odm",
                    "$ws/work/configs/fs_config-odm",
                    "$ws/work/configs/file_context-odm",
                    "$ws/out/images/odm.img",
                    "$ws/out/images/odm.recipe",
                    "5|erofs|lz4hc,9|false||4096|",
                ),
                ws,
            ),
            fpOp.toStep(ws),
        )
        assertEquals(
            ImageFingerprintStatus(true, "abc123"),
            fpOp.parseResult(CommandExecutionResult(0, "same abc123\n", "", 1L)),
        )
        assertEquals(
            ImageFingerprintStatus(false, "def456"),
            fpOp.parseResult(CommandExecutionResult(0, "changed def456\n", "", 1L)),
        )

        val avbOp = Avb.eraseFooterIfPresent(ToolPath("$ws/out/images/odm.img"))
        val expectedErase =
            "\"\$1\" info_image --image \"\$2\" >/dev/null 2>&1 || exit 0; \"\$1\" erase_footer --image \"\$2\""
        assertEquals(
            StepCommand("sh", listOf("-c", expectedErase, "sh", "avbtool", "$ws/out/images/odm.img"), ws),
            avbOp.toStep(ws),
        )
    }
}
