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
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.core.toStep
import org.ide.lti.core.model.setup.Need
import org.ide.lti.core.model.setup.RequirementCheck
import org.ide.lti.core.model.setup.SystemRequirement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetupAndRecipeOperationsGoldenTest {
    private val reqs = listOf(
        SystemRequirement(
            id = "git",
            check = RequirementCheck.Command("git"),
            aptPackages = listOf("git"),
            neededBy = Need.BUILD,
        ),
        SystemRequirement(
            id = "py_lz4",
            check = RequirementCheck.PythonImport(listOf("lz4")),
            aptPackages = listOf("python3-lz4"),
            neededBy = Need.BUILD,
        ),
        SystemRequirement(
            id = "pkg_e2fs",
            check = RequirementCheck.Package("e2fsprogs"),
            aptPackages = listOf("e2fsprogs"),
            neededBy = Need.BUILD,
        ),
    )

    @Test
    fun `HostPrerequisites and AvbKeyOps match remote and WSL scripts byte for byte`() {
        val remoteOp = HostPrerequisites.probe(reqs, compressedLists = true)
        val expectedRemote = """
fresh=0
for f in /var/lib/apt/lists/*_Packages /var/lib/apt/lists/*_Packages.lz4 /var/lib/apt/lists/*_Packages.gz /var/lib/apt/lists/*_Packages.xz; do
  if [ -e "${'$'}f" ]; then fresh=1; break; fi
done
echo PACKAGES_FRESH=${'$'}fresh
policy() {
  for p in "${'$'}@"; do
    c=${'$'}(apt-cache policy "${'$'}p" 2>/dev/null | sed -n 's/^ *Candidate: *//p')
    echo "APT_POLICY:${'$'}p:${'$'}{c:-none}"
  done
}
if command -v git >/dev/null 2>&1; then echo 'git=present'; else echo 'git=missing'; policy git; fi
if python3 -c 'import lz4' >/dev/null 2>&1; then echo 'py_lz4=present'; else echo 'py_lz4=missing'; policy python3-lz4; fi
if dpkg-query -W -f='${'$'}{Status}' e2fsprogs 2>/dev/null | grep -Eq ' ok installed$'; then echo 'pkg_e2fs=present'; else echo 'pkg_e2fs=missing'; policy e2fsprogs; fi
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedRemote), remoteOp.toStep().args)

        val wslOp = HostPrerequisites.probe(reqs, compressedLists = false)
        val expectedWsl = """
if ls /var/lib/apt/lists/*_Packages >/dev/null 2>&1; then echo PACKAGES_FRESH=1; else echo PACKAGES_FRESH=0; fi
policy() { for p in "${'$'}@"; do c=${'$'}(apt-cache policy "${'$'}p" 2>/dev/null | sed -n 's/^ *Candidate: *//p'); echo "APT_POLICY:${'$'}p:${'$'}{c:-none}"; done; }
if command -v git >/dev/null 2>&1; then echo 'git=present'; else echo 'git=missing'; policy git; fi
if python3 -c 'import lz4' >/dev/null 2>&1; then echo 'py_lz4=present'; else echo 'py_lz4=missing'; policy python3-lz4; fi
if dpkg-query -W -f='${'$'}{Status}' e2fsprogs 2>/dev/null | grep -Eq ' ok installed$'; then echo 'pkg_e2fs=present'; else echo 'pkg_e2fs=missing'; policy e2fsprogs; fi
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedWsl), wslOp.toStep().args)

        val parsed = wslOp.parseResult(
            CommandExecutionResult(
                0,
                "PACKAGES_FRESH=1\ngit=present\npy_lz4=missing\nAPT_POLICY:python3-lz4:none\n",
                "",
                1L,
            ),
        )
        assertTrue(parsed.packageListsFresh)
        assertEquals(true, parsed.isPresent(reqs[0]))
        assertEquals(false, parsed.isPresent(reqs[1]))
        assertNull(parsed.isPresent(reqs[2]))
        assertTrue(parsed.isUnavailable(reqs[1].aptPackages))

        val genOp = AvbKeyOps.generate(ToolPath("/home/u/key.pem.partial"))
        assertEquals(
            listOf(
                "-c",
                "umask 077 && rm -f \"\$1\" && openssl genpkey -algorithm RSA " +
                    "-pkeyopt rsa_keygen_bits:4096 -out \"\$1\" 2>/dev/null && chmod 600 \"\$1\"",
                "sh",
                "/home/u/key.pem.partial",
            ),
            genOp.toCheckStep().command.args,
        )
        assertTrue(genOp.parseResult(CommandExecutionResult(0, "", "", 1L)))
        assertFalse(genOp.parseResult(CommandExecutionResult(1, "", "", 1L)))

        val checkOp = AvbKeyOps.check(ToolPath("/home/u/key.pem"))
        assertEquals(ToolRisk.READ_ONLY, checkOp.risk)
        assertEquals(
            listOf(
                "-c",
                "[ -f \"\$1\" ] && [ \"\$(stat -c %a \"\$1\")\" = 600 ] && " +
                    "openssl rsa -in \"\$1\" -check -noout >/dev/null 2>&1 && " +
                    "openssl rsa -in \"\$1\" -noout -text 2>/dev/null | grep -q '(4096 bit'",
                "sh",
                "/home/u/key.pem",
            ),
            checkOp.toCheckStep().command.args,
        )
    }

    @Test
    fun `ToolStoreOps lifecycle and git scripts match byte for byte`() {
        val initOp = ToolStoreOps.initWorkspace(
            ToolPath("/home/u/LtiRomTools"),
            listOf("android-tools"),
            listOf("avbtool"),
        )
        val expectedInit = """
set -e
mkdir -p '/home/u/LtiRomTools'/src '/home/u/LtiRomTools'/work '/home/u/LtiRomTools'/results
for old in '/home/u/LtiRomTools'/bin.old-*; do
  if [ -e "${'$'}old" ] || [ -L "${'$'}old" ]; then
    rm -rf "${'$'}old"
    echo "DELETED=${'$'}old"
  fi
done
mkdir -p '/home/u/LtiRomTools'/bin
rm -rf '/home/u/LtiRomTools'/src/'android-tools' '/home/u/LtiRomTools'/src/'android-tools-modules'
if [ -f '/home/u/LtiRomTools'/bin/'avbtool' ] || [ -L '/home/u/LtiRomTools'/bin/'avbtool' ]; then
  rm -f '/home/u/LtiRomTools'/bin/'avbtool'
  echo "DELETED=/home/u/LtiRomTools/bin/avbtool"
fi
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedInit), initOp.toStep().args)
        val initOut = initOp.parseResult(
            CommandExecutionResult(0, "DELETED=/home/u/LtiRomTools/bin/avbtool\nLEGACY_MOVED=/tmp/old\n", "", 1L),
        )
        assertEquals(listOf("/home/u/LtiRomTools/bin/avbtool"), initOut.deletedPaths)
        assertEquals("/tmp/old", initOut.legacyBinMovedTo)

        val readOp = ToolStoreOps.readFileOrMissing(ToolPath("/home/u/.ltirom/tool-settings.json"))
        assertEquals(
            listOf(
                "-c",
                "if [ -f '/home/u/.ltirom/tool-settings.json' ]; then cat '/home/u/.ltirom/tool-settings.json'; else exit 44; fi",
            ),
            readOp.toCheckStep().command.args,
        )
        assertNull(readOp.parseResult(CommandExecutionResult(44, "", "", 1L)))
        assertEquals("{}", readOp.parseResult(CommandExecutionResult(0, "{}", "", 1L)))

        val writeB64Op = ToolStoreOps.writeBase64Atomic(
            ToolPath("/home/u/.ltirom"),
            ToolPath("/home/u/.ltirom/tool-settings.json.tmp."),
            ToolPath("/home/u/.ltirom/tool-settings.json"),
            "e30=",
        )
        val expectedWriteB64 = """
mkdir -p '/home/u/.ltirom' && \
echo 'e30=' | base64 -d > '/home/u/.ltirom/tool-settings.json.tmp.'${'$'}${'$'} && \
mv -T '/home/u/.ltirom/tool-settings.json.tmp.'${'$'}${'$'} '/home/u/.ltirom/tool-settings.json'
        """.trimIndent()
        assertEquals(listOf("-c", expectedWriteB64), writeB64Op.toStep().args)

        val containmentOp = ToolStoreOps.checkContainment(
            ToolPath("/home/u/LtiRomTools/bin/avbtool/v1"),
            ToolPath("/home/u/LtiRomTools/bin/avbtool"),
        )
        val expectedContainment = """
if [ ! -d '/home/u/LtiRomTools/bin/avbtool/v1' ] || [ -L '/home/u/LtiRomTools/bin/avbtool/v1' ]; then exit 1; fi
real=${'$'}(realpath -m '/home/u/LtiRomTools/bin/avbtool/v1' 2>/dev/null || echo '')
case "${'$'}real" in '/home/u/LtiRomTools/bin/avbtool'/*) ;; *) exit 2 ;; esac
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedContainment), containmentOp.toCheckStep().command.args)

        val pkgCheck = ToolStoreOps.checkPackageInstalled("cmake")
        assertEquals(
            listOf(
                "-c",
                "command -v 'cmake' >/dev/null 2>&1 || dpkg-query -W -f='\${Status}' 'cmake' 2>/dev/null | grep -Eq ' ok installed$'",
            ),
            pkgCheck.toCheckStep().command.args,
        )

        val mirrorOp = ToolStoreOps.mirrorGitRepo(
            ToolPath("/home/u/LtiRomTools"),
            ToolPath("/home/u/LtiRomTools/src/avbtool-123"),
            "https://example.com/repo.git",
            lenientFetch = false,
        )
        val expectedMirror = """
set -e
export GIT_HTTP_LOW_SPEED_LIMIT=1000 GIT_HTTP_LOW_SPEED_TIME=120
mkdir -p '/home/u/LtiRomTools/src'
if [ ! -d '/home/u/LtiRomTools/src/avbtool-123' ]; then
  git clone --mirror --filter=blob:none 'https://example.com/repo.git' '/home/u/LtiRomTools/src/avbtool-123'
fi
git --git-dir='/home/u/LtiRomTools/src/avbtool-123' remote set-url origin 'https://example.com/repo.git'
git --git-dir='/home/u/LtiRomTools/src/avbtool-123' fetch origin '+refs/heads/*:refs/heads/*' '+refs/tags/*:refs/tags/*'
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedMirror), mirrorOp.toStep().args)
    }

    @Test
    fun `Aosp and ToolBuild operations match recipe scripts byte for byte`() {
        val fetchOp = Aosp.fetchProject(ToolPath("/src/aosp/core"), "https://aosp/core", "abc123")
        assertEquals(
            listOf("-c", Aosp.FETCH_PROJECT_SCRIPT, "sh", "/src/aosp/core", "https://aosp/core", "abc123"),
            fetchOp.toStep().args,
        )

        val writeOp = Aosp.writeBase64File(ToolPath("/src/CMakeLists.txt"), "Y21ha2U=")
        assertEquals(
            listOf("-c", Aosp.WRITE_FILE_SCRIPT, "sh", "/src/CMakeLists.txt", "Y21ha2U="),
            writeOp.toStep().args,
        )

        assertEquals(
            listOf("-c", "cmake --build '/work/build' -j\$(nproc)"),
            ToolBuild.cmakeBuild(ToolPath("/work/build")).toStep().args,
        )

        assertEquals(
            listOf(
                "-c",
                "./autogen.sh && './configure' 'CC=clang' '--enable-static' && " +
                    "make -j\$(nproc) && make -j\$(nproc) install",
            ),
            ToolBuild.autotoolsBuild(true, listOf("--enable-static"), listOf("", "install")).toStep().args,
        )

        assertEquals(
            listOf("-c", "curl -fsSL --retry 3 'https://example.com/tool.tar.gz' -o '/tmp/tool.dl'"),
            ToolBuild.downloadReleaseArchive("https://example.com/tool.tar.gz", ToolPath("/tmp/tool.dl")).toStep().args,
        )

        val gradleOp = ToolBuild.gradleBuild(useWrapper = true, task = "shadowJar")
        val expectedGradle = """
jdk="${'$'}(dirname "${'$'}(dirname "${'$'}(readlink -f "${'$'}(which javac 2>/dev/null)" 2>/dev/null)" 2>/dev/null)" 2>/dev/null)"
if [ -z "${'$'}jdk" ] || [ ! -d "${'$'}jdk" ]; then
  jdk=${'$'}(find /usr/lib/jvm -maxdepth 1 -name '*openjdk*' -type d 2>/dev/null | head -n 1)
fi
if [ -n "${'$'}jdk" ] && [ -d "${'$'}jdk" ]; then
  export JAVA_HOME="${'$'}jdk"
  export PATH="${'$'}JAVA_HOME/bin:${'$'}PATH"
fi
./gradlew shadowJar --no-daemon
        """.trimIndent() + "\n"
        assertEquals(listOf("-c", expectedGradle), gradleOp.toStep().args)
    }
}
