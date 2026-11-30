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
import io.ltirom.tooling.core.toStep
import kotlin.test.Test
import kotlin.test.assertEquals

class SetupAndWorkbenchToolsGoldenTest {

    @Test
    fun aptCacheMatchesProbeCallSite() {
        // WslHostPrerequisiteProbe.kt:118 — apt-cache policy "$p"
        val cmd = io.ltirom.tooling.adapters.aptcache.PolicyCommand(packages = listOf("cmake"))
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("policy", "cmake"), cmd.getArguments())
    }

    @Test
    fun base64MatchesAospSourcesCallSite() {
        // AospSources.kt:69 — base64 -d
        val cmd = io.ltirom.tooling.adapters.base64.ExecuteCommand(decode = true)
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(listOf("-d"), cmd.getArguments())
    }

    @Test
    fun brotliMatchesBlockOtaExtractorCallSite() {
        // BlockOtaExtractor.kt:26 — toolId = "brotli", args = listOf("-d", "-f", brPath, "-o", outPath)
        val cmd = io.ltirom.tooling.adapters.brotli.ExecuteCommand(
            decompress = true,
            force = true,
            inputFile = "/ws/raw/system.new.dat.br",
            output = "/ws/raw/system.new.dat",
        )
        assertEquals(
            listOf("-d", "-f", "/ws/raw/system.new.dat.br", "-o", "/ws/raw/system.new.dat"),
            cmd.getArguments(),
        )

        // BuildFlashableZipStage — brotli -f --quality=11 <in> -o <out> (the decompress call's form)
        val packCmd = io.ltirom.tooling.adapters.brotli.ExecuteCommand(
            force = true,
            quality = "11",
            output = "/ws/out/package/.stage/system.new.dat.br",
            inputFile = "/ws/out/package/.stage/system.new.dat",
        )
        assertEquals(
            listOf(
                "-f",
                "--quality=11",
                "/ws/out/package/.stage/system.new.dat",
                "-o",
                "/ws/out/package/.stage/system.new.dat.br",
            ),
            packCmd.getArguments(),
        )
    }

    @Test
    fun bzip2MatchesArchiveExtractorCallSite() {
        val cmd = io.ltirom.tooling.adapters.bzip2.ExecuteCommand(
            decompress = true,
            stdout = true,
            files = listOf("/ws/firmware/blob.bz2"),
        )
        assertEquals(listOf("-d", "-c", "/ws/firmware/blob.bz2"), cmd.getArguments())
    }

    @Test
    fun checkvintfMatchesVintfCallSite() {
        val cmd = io.ltirom.tooling.adapters.checkvintf.ExecuteCommand(
            checkCompat = true,
            rootdir = "/ws/root",
            property = listOf("ro.product.first_api_level=34"),
        )
        assertEquals(ToolRisk.READ_ONLY, cmd.risk)
        assertEquals(
            listOf("--check-compat", "--rootdir=/ws/root", "--property", "ro.product.first_api_level=34"),
            cmd.getArguments(),
        )
    }

    @Test
    fun chmodMatchesProvisionerAndKeyProvisionerCallSites() {
        // WslToolchainProvisioner.kt:597 — listOf("chmod", "600", keyPath)
        val cmd = io.ltirom.tooling.adapters.chmod.ExecuteCommand(
            mode = "600",
            files = listOf("/home/lti/.ltirom/avb.pem"),
        )
        assertEquals(listOf("600", "/home/lti/.ltirom/avb.pem"), cmd.getArguments())
    }

    @Test
    fun cmakeMatchesKotlinRecipeRunnerCallSite() {
        // KotlinRecipeRunner.kt:174-182 — -S, srcDir, -B, buildDir, -DCMAKE_BUILD_TYPE=Release, ...
        val cmd = io.ltirom.tooling.adapters.cmake.ExecuteCommand(
            sourceDir = "/home/lti/LtiRomTools/src/android-tools",
            buildDir = "/home/lti/LtiRomTools/src/android-tools/build",
            defines = listOf(
                "CMAKE_BUILD_TYPE=Release",
                "CMAKE_C_COMPILER=clang",
                "CMAKE_CXX_COMPILER=clang++",
                "DANDROID_TOOLS_USE_BUNDLED_FMT=ON",
            ).map { if (it.startsWith("D")) it.removePrefix("D") else it },
        )
        assertEquals(
            listOf(
                "-S",
                "/home/lti/LtiRomTools/src/android-tools",
                "-B",
                "/home/lti/LtiRomTools/src/android-tools/build",
                "-DCMAKE_BUILD_TYPE=Release",
                "-DCMAKE_C_COMPILER=clang",
                "-DCMAKE_CXX_COMPILER=clang++",
                "-DANDROID_TOOLS_USE_BUNDLED_FMT=ON",
            ),
            cmd.getArguments(),
        )
    }

    @Test
    fun cmpAndCpioMatchCallSites() {
        val cmpCmd = io.ltirom.tooling.adapters.cmp.ExecuteCommand(
            quiet = true,
            file1 = "/ws/a",
            file2 = "/ws/b",
        )
        assertEquals(setOf(0, 1), cmpCmd.acceptedExitCodes)
        assertEquals(listOf("-s", "/ws/a", "/ws/b"), cmpCmd.getArguments())
        assertEquals(true, cmpCmd.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertEquals(false, cmpCmd.parseResult(CommandExecutionResult(1, "", "", 1L)))

        // BootWorkbench.kt:732 — cpio -itv --numeric-uid-gid
        val cpioCmd = io.ltirom.tooling.adapters.cpio.ExecuteCommand(
            listVerbose = true,
            numericUidGid = true,
        )
        assertEquals(listOf("-itv", "--numeric-uid-gid"), cpioCmd.getArguments())
    }

    @Test
    fun ddDfDirnameMatchCallSites() {
        val ddCmd = io.ltirom.tooling.adapters.dd.ExecuteCommand(
            operands = listOf("if=/ws/a.img", "of=/ws/b.img", "bs=4096", "count=1"),
        )
        assertEquals(listOf("if=/ws/a.img", "of=/ws/b.img", "bs=4096", "count=1"), ddCmd.getArguments())

        // StepExecutionAdapter.kt:175 — arguments = listOf("-B1", "--output=avail", wsPath)
        val dfCmd = io.ltirom.tooling.adapters.df.ExecuteCommand(
            bytesBlockSize = true,
            output = "avail",
            paths = listOf("/ws"),
        )
        assertEquals(listOf("-B1", "--output=avail", "/ws"), dfCmd.getArguments())

        assertEquals(
            listOf("/ws/out/rom.zip"),
            io.ltirom.tooling.adapters.dirname.ExecuteCommand(names = listOf("/ws/out/rom.zip")).getArguments(),
        )
    }

    @Test
    fun dpkgQueryDtcAndDumpF2fsMatchCallSites() {
        // RemotePrerequisiteProbe.kt:132 — dpkg-query -W -f='${Status}' pkg
        val dpkgCmd = io.ltirom.tooling.adapters.dpkgquery.ExecuteCommand(
            show = true,
            showFormat = "\${Status}",
            packages = listOf("cmake"),
        )
        assertEquals(ToolId.DPKG_QUERY, dpkgCmd.toolId)
        assertEquals(listOf("-W", "-f=\${Status}", "cmake"), dpkgCmd.getArguments())

        // BootWorkbench.kt:181 — tryRun("dtc", "-q", "-I", "dts", "-O", "dts", "-o", "/dev/null", abs(candidate))
        val dtcCmd = io.ltirom.tooling.adapters.dtc.ExecuteCommand(
            quiet = true,
            inFormat = "dts",
            outFormat = "dts",
            outFile = "/dev/null",
            inputFile = "/ws/workbench/boot/dts.tmp",
        )
        assertEquals(
            listOf("-q", "-I", "dts", "-O", "dts", "-o", "/dev/null", "/ws/workbench/boot/dts.tmp"),
            dtcCmd.getArguments(),
        )

        // Ext4Image.kt:227 — dump.f2fs -r -P -L -y -o "$3" "$2"
        val dumpCmd = io.ltirom.tooling.adapters.dumpf2fs.ExecuteCommand(
            fromRoot = true,
            preserveModeOwner = true,
            preserveLinks = true,
            yes = true,
            outputDir = "/ws/out/verify/vendor",
            image = "/ws/out/images/vendor.img",
        )
        assertEquals(ToolId.DUMP_F2FS, dumpCmd.toolId)
        assertEquals(
            listOf("-r", "-P", "-L", "-y", "-o", "/ws/out/verify/vendor", "/ws/out/images/vendor.img"),
            dumpCmd.getArguments(),
        )
    }

    @Test
    fun fakerootGetfattrAndGitMatchCallSites() {
        // BuildChecks.kt:330 — fakeroot <dump.f2fs> ...
        val fakeCmd = io.ltirom.tooling.adapters.fakeroot.ExecuteCommand(
            wrappedCommand = "/home/lti/LtiRomTools/bin/dump.f2fs",
            wrappedArgs = listOf("-r", "-o", "/ws/tree", "/ws/system.img"),
        )
        assertEquals(
            listOf("/home/lti/LtiRomTools/bin/dump.f2fs", "-r", "-o", "/ws/tree", "/ws/system.img"),
            fakeCmd.getArguments(),
        )

        // ImageReading.kt:72 — getfattr -R -h -n security.selinux --absolute-names "$mnt"
        val attrCmd = io.ltirom.tooling.adapters.getfattr.ExecuteCommand(
            recursive = true,
            noDereference = true,
            attrName = "security.selinux",
            absoluteNames = true,
            files = listOf("/ws/mnt"),
        )
        assertEquals(
            listOf("-R", "-h", "-n", "security.selinux", "--absolute-names", "/ws/mnt"),
            attrCmd.getArguments(),
        )

        // KotlinStoreLayout.kt:440 — git --git-dir=mirror -c advice.detachedHead=false worktree add --detach src commit
        val gitWorktreeCmd = io.ltirom.tooling.adapters.git.WorktreeAddCommand(
            gitDir = "/home/lti/LtiRomTools/mirrors/erofs-utils.git",
            config = listOf("advice.detachedHead=false"),
            detach = true,
            path = "/home/lti/LtiRomTools/src/erofs-utils",
            commitIsh = "deadbeef",
        )
        assertEquals(
            listOf(
                "--git-dir=/home/lti/LtiRomTools/mirrors/erofs-utils.git",
                "-c",
                "advice.detachedHead=false",
                "worktree",
                "add",
                "--detach",
                "/home/lti/LtiRomTools/src/erofs-utils",
                "deadbeef",
            ),
            gitWorktreeCmd.getArguments(),
        )

        // KotlinToolStoreAdapter.kt:396 — git ls-remote --tags --heads <repo>
        val gitRemoteCmd = io.ltirom.tooling.adapters.git.LsRemoteCommand(
            tags = true,
            heads = true,
            repoUrl = "https://github.com/example/repo.git",
        )
        assertEquals(
            listOf("ls-remote", "--tags", "--heads", "https://github.com/example/repo.git"),
            gitRemoteCmd.getArguments(),
        )
    }

    @Test
    fun grepGzipHeadAndJavaMatchCallSites() {
        // ContentWorkbench.kt:162 — grep -qE '^classes[0-9]*\.dex$'
        val grepCmd = io.ltirom.tooling.adapters.grep.ExecuteCommand(
            quietExtended = true,
            pattern = "^classes[0-9]*\\.dex$",
        )
        assertEquals(setOf(0, 1), grepCmd.acceptedExitCodes)
        assertEquals(listOf("-qE", "^classes[0-9]*\\.dex$"), grepCmd.getArguments())

        // BootWorkbench.kt:817 — gzip -9nc <in>
        val gzipCmd = io.ltirom.tooling.adapters.gzip.ExecuteCommand(
            bestNoNameStdout = true,
            files = listOf("/ws/ramdisk.cpio"),
        )
        assertEquals(listOf("-9nc", "/ws/ramdisk.cpio"), gzipCmd.getArguments())

        // BuildReport.kt:215 — head -n 1
        assertEquals(
            listOf("-n", "1", "/ws/out/rom.zip.sha256"),
            io.ltirom.tooling.adapters.head.ExecuteCommand(
                lines = "1",
                files = listOf("/ws/out/rom.zip.sha256"),
            ).getArguments(),
        )

        // ToolProbe.kt:46 — run("java", listOf("-jar", binary.path) + args)
        val javaCmd = io.ltirom.tooling.adapters.java.ExecuteCommand(
            jar = "/home/lti/LtiRomTools/bin/apktool/current/apktool.jar",
            appArgs = listOf("--version"),
        )
        assertEquals(
            listOf("-jar", "/home/lti/LtiRomTools/bin/apktool/current/apktool.jar", "--version"),
            javaCmd.getArguments(),
        )
    }

    @Test
    fun kptoolsLnLsAndMakeMatchCallSites() {
        // BootWorkbench.kt:729 — job.tryRun("kptools", "-l", "-i", job.abs(kernel))
        assertEquals(
            listOf("-l", "-i", "/ws/workbench/boot/boot/unpacked/kernel"),
            io.ltirom.tooling.adapters.kptools.ExecuteCommand(
                list = true,
                image = "/ws/workbench/boot/boot/unpacked/kernel",
            ).getArguments(),
        )

        // KotlinStoreLayout.kt:334 — ln -sfn <versionId> <groupDir>/current.tmp
        assertEquals(
            listOf("-sfn", "v1.0", "/home/lti/LtiRomTools/bin/erofs-utils/current.tmp"),
            io.ltirom.tooling.adapters.ln.ExecuteCommand(
                symbolicForceNoDereference = true,
                target = "v1.0",
                linkName = "/home/lti/LtiRomTools/bin/erofs-utils/current.tmp",
            ).getArguments(),
        )

        // ls -1 /var/lib/apt/lists
        assertEquals(
            listOf("-1", "/var/lib/apt/lists"),
            io.ltirom.tooling.adapters.ls.ExecuteCommand(
                onePerLine = true,
                paths = listOf("/var/lib/apt/lists"),
            ).getArguments(),
        )

        // ToolGroupCatalog.kt:482 / KotlinRecipeRunner.kt:446 — make -j8 -C misc fuse2fs
        assertEquals(
            listOf("-j8", "-C", "misc", "fuse2fs"),
            io.ltirom.tooling.adapters.make.ExecuteCommand(
                jobs = "8",
                directory = "misc",
                targets = listOf("fuse2fs"),
            ).getArguments(),
        )
    }

    @Test
    fun md5sumAndOpensslMatchCallSites() {
        // BuildChecks.kt:42 — md5sum "$2"
        val md5Cmd = io.ltirom.tooling.adapters.md5sum.ExecuteCommand(files = listOf("AP_rom.tar"))
        assertEquals(ToolRisk.READ_ONLY, md5Cmd.risk)
        assertEquals(listOf("AP_rom.tar"), md5Cmd.getArguments())

        // WorkspaceKeyProvisioner.kt:66 — openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out $avbPem
        val genpkeyCmd = io.ltirom.tooling.adapters.openssl.GenpkeyCommand(
            algorithm = "RSA",
            pkeyopt = listOf("rsa_keygen_bits:4096"),
            outFile = "/ws/keys/avb.pem",
        )
        assertEquals(
            listOf("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:4096", "-out", "/ws/keys/avb.pem"),
            genpkeyCmd.getArguments(),
        )

        // BuildReport.kt:205 — openssl x509 -in $cert -noout -fingerprint -sha256
        val x509Cmd = io.ltirom.tooling.adapters.openssl.X509Command(
            inFile = "/ws/keys/platform.x509.pem",
            noout = true,
            fingerprint = true,
            sha256 = true,
        )
        assertEquals(ToolRisk.READ_ONLY, x509Cmd.risk)
        assertEquals(
            listOf("x509", "-in", "/ws/keys/platform.x509.pem", "-noout", "-fingerprint", "-sha256"),
            x509Cmd.getArguments(),
        )
    }

    @Test
    fun printenvPrintfReadlinkRealpathMatchCallSites() {
        // WslToolchainProvisioner.kt:901 — toolId = "printenv", arguments = listOf("HOME")
        assertEquals(
            listOf("HOME"),
            io.ltirom.tooling.adapters.printenv.ExecuteCommand(variable = "HOME").getArguments(),
        )
        assertEquals(
            listOf("%s", "hello"),
            io.ltirom.tooling.adapters.printf.ExecuteCommand(
                format = "%s",
                formatArgs = listOf("hello"),
            ).getArguments(),
        )
        // KotlinToolStoreAdapter.kt:767 — exec(listOf("readlink", "$groupDir/current"))
        assertEquals(
            listOf("/home/lti/LtiRomTools/bin/apktool/current"),
            io.ltirom.tooling.adapters.readlink.ExecuteCommand(
                files = listOf("/home/lti/LtiRomTools/bin/apktool/current"),
            ).getArguments(),
        )
        // WorkbenchRunner.kt:147 — realpath -m -- "$1"
        assertEquals(
            listOf("-m", "--", "/ws/work"),
            io.ltirom.tooling.adapters.realpath.ExecuteCommand(
                canonicalizeMissing = true,
                endOfOptions = true,
                files = listOf("/ws/work"),
            ).getArguments(),
        )
    }

    @Test
    fun sdat2imgSedSplitTimeoutMatchCallSites() {
        // BlockOtaExtractor.kt:40 — toolId = "sdat2img.py", args = listOf(transferListPath, newDatPath, outImagePath)
        assertEquals(
            listOf("/ws/raw/system.transfer.list", "/ws/raw/system.new.dat", "/ws/raw/system.img"),
            io.ltirom.tooling.adapters.sdat2imgpy.ExecuteCommand(
                transferList = "/ws/raw/system.transfer.list",
                newDat = "/ws/raw/system.new.dat",
                outImage = "/ws/raw/system.img",
            ).getArguments(),
        )

        // KotlinRecipeRunner.kt:552 — sed -i '1s|...|...|' file
        assertEquals(
            listOf("-i", "1s|^#!/usr/bin/env python$|#!/usr/bin/env python3|", "/out/sdat2img.py"),
            io.ltirom.tooling.adapters.sed.ExecuteCommand(
                inPlace = true,
                script = "1s|^#!/usr/bin/env python$|#!/usr/bin/env python3|",
                files = listOf("/out/sdat2img.py"),
            ).getArguments(),
        )

        // ImageWorkbench.kt:265 — run("split", "-b", "${maxMegabytes}M", "-d", "-a", "$digits", img, prefix)
        assertEquals(
            listOf("-b", "2000M", "-d", "-a", "2", "/ws/out/rom.zip", "/ws/out/parts/rom.zip."),
            io.ltirom.tooling.adapters.split.ExecuteCommand(
                bytes = "2000M",
                numericSuffixes = true,
                suffixLength = "2",
                inputFile = "/ws/out/rom.zip",
                prefix = "/ws/out/parts/rom.zip.",
            ).getArguments(),
        )

        assertEquals(
            listOf("30", "git", "ls-remote", "https://example.test/r.git"),
            io.ltirom.tooling.adapters.timeout.ExecuteCommand(
                duration = "30",
                wrappedCommand = "git",
                wrappedArgs = listOf("ls-remote", "https://example.test/r.git"),
            ).getArguments(),
        )
    }

    @Test
    fun xzZipAndZstdMatchCallSites() {
        // BootWorkbench.kt:820 — xz --check=crc32 -c
        assertEquals(
            listOf("--check=crc32", "-c", "/ws/ramdisk.cpio"),
            io.ltirom.tooling.adapters.xz.ExecuteCommand(
                check = "crc32",
                stdout = true,
                files = listOf("/ws/ramdisk.cpio"),
            ).getArguments(),
        )

        // BuildFlashableZipStage.kt:582 — zip -3 -X -r rom.zip . -x META-INF/com/android/* ...
        assertEquals(
            listOf(
                "-3",
                "-X",
                "-r",
                "rom.zip",
                ".",
                "-x",
                "META-INF/com/android/*",
                "-x",
                "*.new.dat.br",
                "-x",
                "*.patch.dat",
                "-x",
                "rom.zip",
            ),
            io.ltirom.tooling.adapters.zip.ExecuteCommand(
                level3 = true,
                noExtra = true,
                recursePaths = true,
                zipfile = "rom.zip",
                files = listOf("."),
                exclude = listOf("META-INF/com/android/*", "*.new.dat.br", "*.patch.dat", "rom.zip"),
            ).getArguments(),
        )

        // BuildChecks.kt:564 — zip -j -X <images.zip> <filesToPack...>
        assertEquals(
            listOf("-j", "-X", "/ws/out/package/rom-images.zip", "/ws/out/extra/super.img", "/ws/out/images/odm.img"),
            io.ltirom.tooling.adapters.zip.ExecuteCommand(
                junkPaths = true,
                noExtra = true,
                zipfile = "/ws/out/package/rom-images.zip",
                files = listOf("/ws/out/extra/super.img", "/ws/out/images/odm.img"),
            ).getArguments(),
        )

        // ArchiveExtractor — zstd -d -f <in> -o <out>
        assertEquals(
            listOf("-d", "-f", "/ws/super.img.zst", "-o", "/ws/raw/super.img"),
            io.ltirom.tooling.adapters.zstd.ExecuteCommand(
                decompress = true,
                force = true,
                files = listOf("/ws/super.img.zst"),
                output = "/ws/raw/super.img",
            ).getArguments(),
        )
    }

    @Test
    fun sevenZzMatchesArchiveExtractorAndWorkbenchCallSites() {
        assertEquals(ToolId.SEVEN_ZZ, ToolId.fromLogicalNameOrNull("7zz"))

        // ArchiveExtractor.kt:36 — stepCommand("7zz", listOf("x", "-y", "-o$destDir", archivePath), workingDir)
        val extractArchive = io.ltirom.tooling.adapters.sevenzz.ExtractCommand(
            yes = true,
            outputDir = "/ws/firmware/raw",
            archive = "/ws/firmware/rom.7z",
        )
        assertEquals(ToolId.SEVEN_ZZ, extractArchive.toolId)
        assertEquals(ToolRisk.HOST_WRITE, extractArchive.risk)
        assertEquals(setOf(0), extractArchive.acceptedExitCodes)
        assertEquals(
            listOf("x", "-y", "-o/ws/firmware/raw", "/ws/firmware/rom.7z"),
            extractArchive.getArguments(),
        )
        assertEquals(extractArchive.getArguments(), extractArchive.toStep("/ws").args)

        // ContentWorkbench.kt:224 —
        //   tryRun("7zz", "x", "-y", "-o${abs("$tmp/payload")}", abs("$tmp/apex_payload.img"), library)
        val extractLibrary = io.ltirom.tooling.adapters.sevenzz.ExtractCommand(
            yes = true,
            outputDir = "/ws/workbench/apex/foo.apex/payload",
            archive = "/ws/workbench/apex/foo.apex/apex_payload.img",
            files = listOf("lib64/libfoo.so"),
        )
        assertEquals(
            listOf(
                "x",
                "-y",
                "-o/ws/workbench/apex/foo.apex/payload",
                "/ws/workbench/apex/foo.apex/apex_payload.img",
                "lib64/libfoo.so",
            ),
            extractLibrary.getArguments(),
        )

        // ArchiveBrowser.kt:63, 86 & ToolGroupCatalog.kt:398
        val listCmd = io.ltirom.tooling.adapters.sevenzz.ListCommand(
            technicalInfo = true,
            bare = true,
            archive = "/ws/firmware/rom.7z",
        )
        assertEquals(ToolRisk.READ_ONLY, listCmd.risk)
        assertEquals(listOf("l", "-slt", "-ba", "/ws/firmware/rom.7z"), listCmd.getArguments())

        val stdoutCmd = io.ltirom.tooling.adapters.sevenzz.ExtractFlatCommand(
            stdout = true,
            disableWildcards = true,
            archive = "/ws/firmware/rom.7z",
            files = listOf("super.img"),
        )
        assertEquals(ToolRisk.READ_ONLY, stdoutCmd.risk)
        assertEquals(listOf("e", "-so", "-spd", "/ws/firmware/rom.7z", "super.img"), stdoutCmd.getArguments())

        val infoCmd = io.ltirom.tooling.adapters.sevenzz.InfoCommand()
        assertEquals(ToolRisk.READ_ONLY, infoCmd.risk)
        assertEquals(listOf("i"), infoCmd.getArguments())
    }

    @Test
    fun ghFsckErofsAndFindQuitMatchUpdatedSpecCallSites() {
        // GithubReleaseSteps.kt:114 — gh release view <tag> --repo <repo>
        val viewCmd = io.ltirom.tooling.adapters.gh.ReleaseViewCommand(
            repo = "owner/repo",
            json = "assets",
            tag = "v1.0",
        )
        assertEquals(ToolRisk.READ_ONLY, viewCmd.risk)
        assertEquals(
            listOf("release", "view", "--json", "assets", "--repo", "owner/repo", "v1.0"),
            viewCmd.getArguments(),
        )
        val parsedView: String = viewCmd.parseResult(CommandExecutionResult(0, "{\"assets\":[]}", "", 1L))
        assertEquals("{\"assets\":[]}", parsedView)

        // GithubReleaseSteps.kt:115 — gh release create <tag> --repo <repo> --title <tag> --notes <notes>
        val createCmd = io.ltirom.tooling.adapters.gh.ReleaseCreateCommand(
            notes = "LtiRom rom.zip",
            repo = "owner/repo",
            title = "v1.0",
            tag = "v1.0",
        )
        assertEquals(ToolRisk.HOST_WRITE, createCmd.risk)
        assertEquals(
            listOf("release", "create", "--notes", "LtiRom rom.zip", "--repo", "owner/repo", "--title", "v1.0", "v1.0"),
            createCmd.getArguments(),
        )

        // GithubReleaseSteps.kt:135 — gh release upload <tag> <path> --repo <repo> --clobber
        val uploadCmd = io.ltirom.tooling.adapters.gh.ReleaseUploadCommand(
            clobber = true,
            repo = "owner/repo",
            files = listOf("/ws/out/package/rom.zip"),
            tag = "v1.0",
        )
        assertEquals(
            listOf("release", "upload", "--clobber", "--repo", "owner/repo", "v1.0", "/ws/out/package/rom.zip"),
            uploadCmd.getArguments(),
        )

        // GithubReleaseSteps.kt:212 & 226 — gh api -X PUT <endpoint> -f message=...
        val apiPut = io.ltirom.tooling.adapters.gh.ApiCommand(
            field = listOf("message=OTA: rom.zip", "content=abc", "branch=main"),
            method = "PUT",
            endpoint = "repos/owner/repo/contents/ota.json",
        )
        assertEquals(ToolRisk.HOST_WRITE, apiPut.risk)
        assertEquals(
            listOf(
                "api",
                "--field",
                "message=OTA: rom.zip",
                "--field",
                "content=abc",
                "--field",
                "branch=main",
                "--method",
                "PUT",
                "repos/owner/repo/contents/ota.json",
            ),
            apiPut.getArguments(),
        )

        // ContentWorkbench.kt:226 — fsck.erofs --extract=/ws/tmp/payload /ws/tmp/apex_payload.img
        val fsckExtract = io.ltirom.tooling.adapters.fsckerofs.ExecuteCommand(
            extract = "=/ws/tmp/payload",
            positionalArgs = listOf("/ws/tmp/apex_payload.img"),
        )
        assertEquals(
            listOf("--extract=/ws/tmp/payload", "/ws/tmp/apex_payload.img"),
            fsckExtract.getArguments(),
        )

        // ContentWorkbench.kt:292 — find /ws/work -name sales_code.dat -type f -print -quit
        val findQuit = io.ltirom.tooling.adapters.find.ExecuteCommand(
            entryType = "f",
            name = "sales_code.dat",
            printMatches = true,
            quit = true,
            rootPath = "/ws/work",
        )
        assertEquals(
            listOf("/ws/work", "-type", "f", "-name", "sales_code.dat", "-print", "-quit"),
            findQuit.getArguments(),
        )
    }
}
