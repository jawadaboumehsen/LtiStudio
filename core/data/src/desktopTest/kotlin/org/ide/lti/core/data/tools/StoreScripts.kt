/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.tools

import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.ToolStore
import io.ltirom.tooling.operations.ToolStoreGitWorktreeSpec
import io.ltirom.tooling.operations.ToolStoreOps
import io.ltirom.tooling.operations.ToolStoreSwitchSpec
import org.ide.lti.core.domain.setup.ToolGroup
import org.ide.lti.core.domain.setup.ToolOutput

/** The script a `sh -c` store operation runs (its values are quoted into it), for tests that run it themselves. */
internal fun PureToolOperation<*>.script(): String = getArguments()[1]

internal fun switchScript(
    targetVerDir: String,
    groupDir: String,
    versionId: String,
    group: ToolGroup,
    toolsDDir: String,
) = ToolStoreOps.switchVersion(
    ToolStoreSwitchSpec(
        targetVerDir = ToolPath(targetVerDir),
        groupDir = ToolPath(groupDir),
        versionId = versionId,
        outputs = group.outputs.map { it.toSpec() },
        supportFiles = emptyList(),
        hasGroupDef = true,
        toolsDDir = toolsDDir,
    ),
).script()

internal fun gitPrepScript(
    base: String,
    group: String,
    repoUrl: String,
    commit: String,
    srcDir: String,
    submodules: Map<String, String> = emptyMap(),
) = ToolStoreOps.prepareGitWorktree(
    ToolStoreGitWorktreeSpec(
        baseDir = ToolPath(base),
        mirrorDir = ToolPath(KotlinStoreLayout.mirrorPath(base, group, repoUrl)),
        submoduleCacheDir = ToolPath(KotlinStoreLayout.submoduleCachePath(base, group, repoUrl)),
        repoUrl = repoUrl,
        commit = commit,
        srcDir = ToolPath(srcDir),
        submodules = submodules,
    ),
).script()

internal fun versionCheckScript(dir: String, outputs: List<ToolOutput>, supportFiles: List<String>, probe: Boolean) =
    ToolStore.check(ToolPath(dir), outputs.map { it.toSpec() }, supportFiles, probe).script()
