/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.golden

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolRisk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PipelineCoreGoldenTest {

    @Test
    fun catMatchesBuildChecksCallSite() {
        // BuildChecks.kt:376 — stepCommand("cat", listOf(ctx.abs("work/configs/fs_config-$p")), ws)
        val cmd = io.ltirom.tooling.adapters.cat.ExecuteCommand(
            files = listOf("/ws/work/configs/fs_config-system"),
        )
        assertEquals(ToolId.CAT, cmd.toolId)
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("/ws/work/configs/fs_config-system"), cmd.getArguments())
        assertEquals("ok", cmd.parseResult(CommandExecutionResult(0, "ok", "", 1L)))
    }

    @Test
    fun cpMatchesDebloatAndWorkbenchCallSites() {
        // DebloatStage.kt:185 — stepCommand("cp", listOf("-a", "-T", src, dest), ctx.wsPath)
        val backupCmd = io.ltirom.tooling.adapters.cp.ExecuteCommand(
            archive = true,
            noTargetDirectory = true,
            paths = listOf("/ws/work/system/app/Foo", "/ws/restore/system/app/Foo"),
        )
        assertEquals(
            listOf("-a", "-T", "/ws/work/system/app/Foo", "/ws/restore/system/app/Foo"),
            backupCmd.getArguments(),
        )

        // ImageWorkbench.kt:176 — run("cp", "-f", "--remove-destination", abs(own), abs(image))
        val replaceCmd = io.ltirom.tooling.adapters.cp.ExecuteCommand(
            force = true,
            removeDestination = true,
            paths = listOf("/ws/own.img", "/ws/firmware/extracted/system.img"),
        )
        assertEquals(
            listOf("-f", "--remove-destination", "/ws/own.img", "/ws/firmware/extracted/system.img"),
            replaceCmd.getArguments(),
        )
    }

    @Test
    fun curlMatchesFirmwareAcquisitionPlainAndResumeCallSites() {
        // FirmwareAcquisitionStage.kt:176 — stepCommand("curl", retry + listOf("-o", partial, url), ws)
        val plainCmd = io.ltirom.tooling.adapters.curl.ExecuteCommand(
            failAndLocation = true,
            retry = "3",
            output = "/ws/firmware/downloaded/rom.zip.partial",
            urls = listOf("https://example.test/rom.zip"),
        )
        assertEquals(
            listOf(
                "-fL",
                "--retry",
                "3",
                "-o",
                "/ws/firmware/downloaded/rom.zip.partial",
                "https://example.test/rom.zip",
            ),
            plainCmd.getArguments(),
        )

        // FirmwareAcquisitionStage.kt:180 — stepCommand("curl", retry + listOf("-C", "-", "-o", partial, url), ws)
        val resumeCmd = io.ltirom.tooling.adapters.curl.ExecuteCommand(
            failAndLocation = true,
            retry = "3",
            continueAt = "-",
            output = "/ws/firmware/downloaded/rom.zip.partial",
            urls = listOf("https://example.test/rom.zip"),
        )
        assertEquals(
            listOf(
                "-fL",
                "--retry",
                "3",
                "-C",
                "-",
                "-o",
                "/ws/firmware/downloaded/rom.zip.partial",
                "https://example.test/rom.zip",
            ),
            resumeCmd.getArguments(),
        )
    }

    @Test
    fun duMatchesBuildFlashableZipStageCallSite() {
        // BuildFlashableZipStage.kt:224 — stepCommand("du", listOf("-sb", "--apparent-size", ctx.abs("work/$p")), ws)
        val cmd = io.ltirom.tooling.adapters.du.ExecuteCommand(
            sizeBytes = true,
            apparentSize = true,
            paths = listOf("/ws/work/system"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("-sb", "--apparent-size", "/ws/work/system"), cmd.getArguments())
    }

    @Test
    fun dumpe2fsMatchesFilesystemImageStepsCallSite() {
        // FilesystemImageSteps.kt:100 — stepCommand("dumpe2fs", listOf("-h", trial), ws)
        val cmd = io.ltirom.tooling.adapters.dumpe2fs.ExecuteCommand(
            headerOnly = true,
            device = "/ws/out/images/system.trial.img",
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("-h", "/ws/out/images/system.trial.img"), cmd.getArguments())
    }

    @Test
    fun e2fsckMatchesFilesystemImageStepsCallSite() {
        // FilesystemImageSteps.kt:124 — stepCommand("e2fsck", listOf("-fn", img), ws)
        val cmd = io.ltirom.tooling.adapters.e2fsck.ExecuteCommand(
            forceNoModify = true,
            device = "/ws/out/images/system.img",
        )
        assertEquals(ToolRisk.HOST_WRITE, cmd.risk)
        assertEquals(listOf("-fn", "/ws/out/images/system.img"), cmd.getArguments())
    }

    @Test
    fun echoMatchesFirmwareAcquisitionCallSite() {
        // FirmwareAcquisitionStage.kt:127 — stepCommand("echo", listOf(resultJson), ws)
        val cmd = io.ltirom.tooling.adapters.echo.ExecuteCommand(
            textArgs = listOf("{\"ok\":true}"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("{\"ok\":true}"), cmd.getArguments())
    }

    @Test
    fun fileMatchesFirmwareAcquisitionCallSite() {
        // FirmwareAcquisitionStage.kt:194 — stepCommand("file", listOf("-b", "--mime-type", partial), ws)
        val cmd = io.ltirom.tooling.adapters.file.ExecuteCommand(
            brief = true,
            mimeType = true,
            files = listOf("/ws/firmware/downloaded/rom.zip.partial"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("-b", "--mime-type", "/ws/firmware/downloaded/rom.zip.partial"), cmd.getArguments())
    }

    @Test
    fun findMatchesDebloatAndWorkspaceLinksCallSites() {
        // DebloatInventory.kt:19
        val listingCmd = io.ltirom.tooling.adapters.find.ExecuteCommand(
            rootPath = "/ws/work",
            mindepth = "3",
            maxdepth = "7",
            entryType = "f",
            name = "*.apk",
            printfFormat = "%s\\t%P\\n",
        )
        assertEquals(
            listOf(
                "/ws/work",
                "-mindepth",
                "3",
                "-maxdepth",
                "7",
                "-type",
                "f",
                "-name",
                "*.apk",
                "-printf",
                "%s\\t%P\\n",
            ),
            listingCmd.getArguments(),
        )

        // WorkTreeAssemblyStage.kt:139
        val purgeCmd = io.ltirom.tooling.adapters.find.ExecuteCommand(
            rootPath = "/ws/work",
            expression = listOf("-type", "d", "-name", "oat", "-exec", "rm", "-rf", "{}", "+"),
        )
        assertEquals(
            listOf("/ws/work", "-type", "d", "-name", "oat", "-exec", "rm", "-rf", "{}", "+"),
            purgeCmd.getArguments(),
        )
    }

    @Test
    fun fsckF2fsMatchesFilesystemImageStepsCallSite() {
        // FilesystemImageSteps.kt:191 — stepCommand("fsck.f2fs", listOf("--dry-run", "-f", img), ws)
        val cmd = io.ltirom.tooling.adapters.fsckf2fs.ExecuteCommand(
            dryRun = true,
            force = true,
            image = "/ws/out/images/system.img",
        )
        assertEquals(ToolId.FSCK_F2FS, cmd.toolId)
        assertEquals(listOf("--dry-run", "-f", "/ws/out/images/system.img"), cmd.getArguments())
    }

    @Test
    fun fuse2fsMatchesBuildChecksCallSite() {
        // BuildChecks.kt:349 — stepCommand("fuse2fs", listOf(img, mnt, "-o", "ro,fakeroot"), ws)
        val cmd = io.ltirom.tooling.adapters.fuse2fs.ExecuteCommand(
            image = "/ws/out/images/system.img",
            mountpoint = "/ws/out/verify/system",
            mountOptions = listOf("ro,fakeroot"),
        )
        assertEquals(
            listOf("/ws/out/images/system.img", "/ws/out/verify/system", "-o", "ro,fakeroot"),
            cmd.getArguments(),
        )
    }

    @Test
    fun fusermount3MatchesBuildChecksCallSite() {
        // BuildChecks.kt:365 — stepCommand("fusermount3", listOf("-u", mnt), ws)
        val cmd = io.ltirom.tooling.adapters.fusermount3.ExecuteCommand(
            unmount = true,
            mountpoint = "/ws/out/verify/system",
        )
        assertEquals(listOf("-u", "/ws/out/verify/system"), cmd.getArguments())
    }

    @Test
    fun lz4MatchesBuildChecksAndOdinExtractorCallSites() {
        // BuildChecks.kt:583 — lz4 -B6 --content-size -f source "$extra/odin/$m.lz4"
        val packCmd = io.ltirom.tooling.adapters.lz4.ExecuteCommand(
            blockSize6 = true,
            contentSize = true,
            force = true,
            paths = listOf("/ws/out/images/boot.img", "/ws/out/extra/odin/boot.img.lz4"),
        )
        assertEquals(
            listOf("-B6", "--content-size", "-f", "/ws/out/images/boot.img", "/ws/out/extra/odin/boot.img.lz4"),
            packCmd.getArguments(),
        )

        // OdinExtractor.kt:88 — toolId = "lz4", args = listOf("-d", "-f", lz4Path, outImagePath)
        val unpackCmd = io.ltirom.tooling.adapters.lz4.ExecuteCommand(
            decompress = true,
            force = true,
            paths = listOf("/ws/odin/system.img.lz4", "/ws/raw/system.img"),
        )
        assertEquals(listOf("-d", "-f", "/ws/odin/system.img.lz4", "/ws/raw/system.img"), unpackCmd.getArguments())
    }

    @Test
    fun mkdirMatchesWorkTreeAssemblyStageCallSite() {
        // WorkTreeAssemblyStage.kt:111 — stepCommand("mkdir", listOf("-p", "$work/configs", "$work/kernel"), ws)
        val cmd = io.ltirom.tooling.adapters.mkdir.ExecuteCommand(
            parents = true,
            directories = listOf("/ws/work/configs", "/ws/work/kernel"),
        )
        assertEquals(ToolRisk.HOST_WRITE, cmd.risk)
        assertTrue(0 in cmd.acceptedExitCodes)
        assertEquals(listOf("-p", "/ws/work/configs", "/ws/work/kernel"), cmd.getArguments())
    }
}
