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

class PipelineArchiveAndFsGoldenTest {

    @Test
    fun mvMatchesAcquisitionAndPublishCallSites() {
        // FirmwareAcquisitionStage.kt:219 — stepCommand("mv", listOf(partial, archive), ws)
        val plainCmd = io.ltirom.tooling.adapters.mv.ExecuteCommand(
            paths = listOf("/ws/firmware/rom.zip.partial", "/ws/firmware/rom.zip"),
        )
        assertEquals(listOf("/ws/firmware/rom.zip.partial", "/ws/firmware/rom.zip"), plainCmd.getArguments())

        // PublishReleaseUseCase.kt:395 — run(ws, "mv", "-f", "-T", "--", partial, "$dest/$name")
        val atomicCmd = io.ltirom.tooling.adapters.mv.ExecuteCommand(
            force = true,
            noTargetDirectory = true,
            endOfOptions = true,
            paths = listOf("/ws/out/rom.zip.partial", "/ws/out/rom.zip"),
        )
        assertEquals(listOf("-f", "-T", "--", "/ws/out/rom.zip.partial", "/ws/out/rom.zip"), atomicCmd.getArguments())
    }

    @Test
    fun pgrepMatchesGithubReleaseStepsCallSite() {
        // GithubReleaseSteps.kt:169 — stepCommand("pgrep", listOf("-n", "-f", "release upload $tag $path"), root)
        val cmd = io.ltirom.tooling.adapters.pgrep.ExecuteCommand(
            newest = true,
            full = true,
            pattern = "release upload v1.0 /ws/out/rom.zip",
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(setOf(0, 1), cmd.acceptedExitCodes)
        assertEquals(listOf("-n", "-f", "release upload v1.0 /ws/out/rom.zip"), cmd.getArguments())
    }

    @Test
    fun python3MatchesAbOtaStepsCallSite() {
        // AbOtaSteps.kt:44 — stepCommand("python3", listOf("-I", script) + args, ws)
        val cmd = io.ltirom.tooling.adapters.python3.ExecuteCommand(
            isolated = true,
            scriptArgs = listOf("/ws/stage/ab_ota.py", "props", "/ws/out/ota.zip", "/ws/stage/metadata"),
        )
        assertEquals(
            listOf("-I", "/ws/stage/ab_ota.py", "props", "/ws/out/ota.zip", "/ws/stage/metadata"),
            cmd.getArguments(),
        )
    }

    @Test
    fun rmMatchesDebloatAndStageCallSites() {
        // DebloatStage.kt:190 — stepCommand("rm", listOf("-rf", "--") + paths, ctx.wsPath)
        val guardedCmd = io.ltirom.tooling.adapters.rm.ExecuteCommand(
            recursiveForce = true,
            endOfOptions = true,
            paths = listOf("/ws/work/system/app/Bloat"),
        )
        assertEquals(listOf("-rf", "--", "/ws/work/system/app/Bloat"), guardedCmd.getArguments())

        // FilesystemImageSteps.kt:86 — stepCommand("rm", listOf("-f", trial, img), ws)
        val fileCmd = io.ltirom.tooling.adapters.rm.ExecuteCommand(
            force = true,
            paths = listOf("/ws/out/system.trial.img", "/ws/out/system.img"),
        )
        assertEquals(listOf("-f", "/ws/out/system.trial.img", "/ws/out/system.img"), fileCmd.getArguments())
    }

    @Test
    fun rsyncMatchesWorkTreeAssemblyStageCallSite() {
        // WorkTreeAssemblyStage.kt:117 — rsync -a --delete "$extracted/$p/" "$work/$p/"
        val cmd = io.ltirom.tooling.adapters.rsync.ExecuteCommand(
            archive = true,
            delete = true,
            paths = listOf("/ws/firmware/extracted/system/", "/ws/work/system/"),
        )
        assertEquals(listOf("-a", "--delete", "/ws/firmware/extracted/system/", "/ws/work/system/"), cmd.getArguments())
    }

    @Test
    fun sha1sumMatchesBuildFlashableZipStageCallSite() {
        // BuildFlashableZipStage.kt:150 — stepCommand("sha1sum", listOf(ctx.abs(AVB_PUBKEY)), ws)
        val cmd = io.ltirom.tooling.adapters.sha1sum.ExecuteCommand(
            files = listOf("/ws/keys/avb_pubkey.bin"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("/ws/keys/avb_pubkey.bin"), cmd.getArguments())
    }

    @Test
    fun sha256sumMatchesPipelineAndPublishCallSites() {
        // GithubReleaseSteps.kt:155 — tool("sha256sum", "--", path)
        val cmd = io.ltirom.tooling.adapters.sha256sum.ExecuteCommand(
            endOfOptions = true,
            files = listOf("/ws/out/rom.zip"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("--", "/ws/out/rom.zip"), cmd.getArguments())

        // BootWorkbench.kt:670 — sha256sum -c --status dtb.dts.sha: `--` must not land before --status.
        val checkCmd = io.ltirom.tooling.adapters.sha256sum.ExecuteCommand(
            check = true,
            status = true,
            endOfOptions = true,
            files = listOf("dtb.dts.sha"),
        )
        assertEquals(listOf("-c", "--status", "--", "dtb.dts.sha"), checkCmd.getArguments())
    }

    @Test
    fun statMatchesPipelineAndPublishCallSites() {
        // BuildFlashableZipStage.kt:218 — stepCommand("stat", listOf("-c", "%s", img), ws)
        val sizeCmd = io.ltirom.tooling.adapters.stat.ExecuteCommand(
            format = "%s",
            files = listOf("/ws/out/images/system.img"),
        )
        assertEquals(ToolRisk.READ_ONLY, sizeCmd.risk)
        assertEquals(listOf("-c", "%s", "/ws/out/images/system.img"), sizeCmd.getArguments())

        // PublishReleaseUseCase.kt:468 — stepCommand("stat", listOf("-c", "%s", "--", path), ws.root)
        val guardedCmd = io.ltirom.tooling.adapters.stat.ExecuteCommand(
            format = "%s",
            endOfOptions = true,
            files = listOf("/ws/out/rom.zip"),
        )
        assertEquals(listOf("-c", "%s", "--", "/ws/out/rom.zip"), guardedCmd.getArguments())
    }

    @Test
    fun tarMatchesIngestionExtractorAndOdinBuildChecksCallSites() {
        // FirmwareIngestion.kt:374 — stepCommand("tar", listOf("-tf", apPath), ws)
        val listCmd = io.ltirom.tooling.adapters.tar.ExecuteCommand(
            listFile = "/ws/firmware/AP.tar.md5",
        )
        assertEquals(listOf("-tf", "/ws/firmware/AP.tar.md5"), listCmd.getArguments())

        // OdinExtractor.kt:79 — toolId = "tar", args = listOf("-xf", tarPath, "-C", destDir)
        val extractCmd = io.ltirom.tooling.adapters.tar.ExecuteCommand(
            extractFile = "/ws/firmware/AP.tar.md5",
            directory = "/ws/firmware/odin",
        )
        assertEquals(listOf("-xf", "/ws/firmware/AP.tar.md5", "-C", "/ws/firmware/odin"), extractCmd.getArguments())

        // BuildChecks.kt:600-613 — tar --sort=name --mtime=@epoch --owner=0 --group=0 --numeric-owner
        //   -H ustar -cf out ...
        val odinCmd = io.ltirom.tooling.adapters.tar.ExecuteCommand(
            sort = "name",
            mtime = "@1704067200",
            owner = "0",
            group = "0",
            numericOwner = true,
            format = "ustar",
            createFile = "/ws/out/package/AP_rom.tar",
            directory = "/ws/out/extra/odin",
            members = listOf("boot.img.lz4", "super.img.lz4"),
        )
        assertEquals(
            listOf(
                "--sort=name",
                "--mtime=@1704067200",
                "--owner=0",
                "--group=0",
                "--numeric-owner",
                "-H",
                "ustar",
                "-cf",
                "/ws/out/package/AP_rom.tar",
                "-C",
                "/ws/out/extra/odin",
                "boot.img.lz4",
                "super.img.lz4",
            ),
            odinCmd.getArguments(),
        )
    }

    @Test
    fun testMatchesAcquisitionAndRecipeRunnerCallSites() {
        // FirmwareAcquisitionStage.kt:78 — stepCommand("test", listOf("-f", archive), ws)
        val fileCmd = io.ltirom.tooling.adapters.test.ExecuteCommand(
            regularFile = "/ws/firmware/rom.zip",
        )
        assertEquals(ToolId.TEST, fileCmd.toolId)
        assertEquals(ToolRisk.READ_ONLY, fileCmd.risk)
        assertEquals(setOf(0, 1), fileCmd.acceptedExitCodes)
        assertEquals(listOf("-f", "/ws/firmware/rom.zip"), fileCmd.getArguments())
        assertEquals(true, fileCmd.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertEquals(false, fileCmd.parseResult(CommandExecutionResult(1, "", "", 1L)))

        // KotlinRecipeRunner.kt:473 — arguments = listOf("-x", "$srcDir/gradlew")
        val execCmd = io.ltirom.tooling.adapters.test.ExecuteCommand(
            executable = "/home/lti/LtiRomTools/src/apktool/gradlew",
        )
        assertEquals(listOf("-x", "/home/lti/LtiRomTools/src/apktool/gradlew"), execCmd.getArguments())
    }

    @Test
    fun touchMatchesDebloatStageCallSite() {
        // DebloatStage.kt:204 — stepCommand("touch", listOf(ctx.abs(RestoreIndex.FILE)), ctx.wsPath)
        val cmd = io.ltirom.tooling.adapters.touch.ExecuteCommand(
            files = listOf("/ws/restore/index.tsv"),
        )
        assertEquals(listOf("/ws/restore/index.tsv"), cmd.getArguments())
    }

    @Test
    fun truncateMatchesFilesystemImageStepsAndIngestionCallSites() {
        // FilesystemImageSteps.kt:164 — stepCommand("truncate", listOf("-s", bytes.toString(), target), ws)
        val cmd = io.ltirom.tooling.adapters.truncate.ExecuteCommand(
            size = "1073741824",
            files = listOf("/ws/out/images/system.img"),
        )
        assertEquals(listOf("-s", "1073741824", "/ws/out/images/system.img"), cmd.getArguments())
    }

    @Test
    fun unzipMatchesFirmwareIngestionAndWorkbenchCallSites() {
        // FirmwareIngestion.kt:69 — stepCommand("unzip", listOf("-Z1", archive), ws)
        val listCmd = io.ltirom.tooling.adapters.unzip.ExecuteCommand(
            zipinfoNames = true,
            archive = "/ws/firmware/rom.zip",
        )
        assertEquals(listOf("-Z1", "/ws/firmware/rom.zip"), listCmd.getArguments())

        // FirmwareIngestion.kt:108 — stepCommand("unzip", listOf("-o", archive, "payload.bin", "-d", firmware), ws)
        val payloadCmd = io.ltirom.tooling.adapters.unzip.ExecuteCommand(
            overwrite = true,
            archive = "/ws/firmware/rom.zip",
            members = listOf("payload.bin"),
            directory = "/ws/firmware",
        )
        assertEquals(
            listOf("-o", "/ws/firmware/rom.zip", "payload.bin", "-d", "/ws/firmware"),
            payloadCmd.getArguments(),
        )
    }

    @Test
    fun xxdMatchesKeptPartitionAndImageReadingCallSites() {
        // ImageReading.kt:164 — run("xxd", "-p", "-l", "4", abs(image))
        val magicCmd = io.ltirom.tooling.adapters.xxd.ExecuteCommand(
            plain = true,
            length = "4",
            file = "/ws/firmware/extracted/system.img",
        )
        assertEquals(ToolRisk.READ_ONLY, magicCmd.risk)
        assertEquals(listOf("-p", "-l", "4", "/ws/firmware/extracted/system.img"), magicCmd.getArguments())

        // KeptPartition.kt:90 — stepCommand("xxd", listOf("-p", "-s", "1024", "-l", "64", stock), ws)
        val superblockCmd = io.ltirom.tooling.adapters.xxd.ExecuteCommand(
            plain = true,
            seek = "1024",
            length = "64",
            file = "/ws/firmware/extracted/vendor.img",
        )
        assertEquals(
            listOf("-p", "-s", "1024", "-l", "64", "/ws/firmware/extracted/vendor.img"),
            superblockCmd.getArguments(),
        )
    }
}
