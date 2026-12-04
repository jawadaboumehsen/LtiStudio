/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workspace

import org.ide.lti.core.model.workspace.Workspace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspaceArtifactPathsTest {
    @Test
    fun resolvesWslWorkspaceRelativeArtifactToUncPath() {
        val workspace = Workspace(
            id = "ws-1",
            name = "Astra",
            path = """\\wsl.localhost\Ubuntu\home\dev\lti\work\astra""",
            linuxPath = "/home/dev/lti/work/astra",
        )

        val resolved = WorkspaceArtifactPaths.resolveHostPath(
            workspace = workspace,
            linuxPath = "/home/dev/lti/work/astra/out/target/flashable.zip",
        )

        assertEquals(
            """\\wsl.localhost\Ubuntu\home\dev\lti\work\astra\out\target\flashable.zip""",
            resolved,
        )
    }

    @Test
    fun fallsBackToWslDistroRootWhenArtifactIsOutsideWorkspaceFolder() {
        val workspace = Workspace(
            id = "ws-2",
            name = "Astra",
            path = """\\wsl.localhost\Ubuntu\home\dev\lti\work\astra""",
            linuxPath = "/home/dev/lti/work/astra",
        )

        val resolved = WorkspaceArtifactPaths.resolveHostPath(
            workspace = workspace,
            linuxPath = "/home/dev/lti/shared/out/rom.zip",
        )

        assertEquals("""\\wsl.localhost\Ubuntu\home\dev\lti\shared\out\rom.zip""", resolved)
    }

    @Test
    fun passesThroughWindowsHostPathsAndRejectsUnmappedLinuxPathsOnDriveWorkspaces() {
        val driveWorkspace = Workspace(
            id = "ws-3",
            name = "DriveWs",
            path = """C:\LtiRom\astra""",
            linuxPath = "/mnt/c/LtiRom/astra",
        )

        assertEquals(
            """C:\LtiRom\astra\out\boot.img""",
            WorkspaceArtifactPaths.resolveHostPath(driveWorkspace, "/mnt/c/LtiRom/astra/out/boot.img"),
        )
        assertEquals(
            """C:\Direct\rom.zip""",
            WorkspaceArtifactPaths.resolveHostPath(driveWorkspace, "C:/Direct/rom.zip"),
        )
        assertNull(WorkspaceArtifactPaths.resolveHostPath(driveWorkspace, "/tmp/unmapped.zip"))
    }
}
