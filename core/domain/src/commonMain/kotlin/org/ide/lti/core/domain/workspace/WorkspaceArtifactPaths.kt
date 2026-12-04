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

private const val UNC_HOST_AND_SHARE_SEGMENTS = 2

/**
 * Resolves container/WSL Linux artifact paths into host OS paths suitable for revealing in
 * Explorer/Finder or copying to the user's clipboard.
 */
object WorkspaceArtifactPaths {
    fun resolveHostPath(workspace: Workspace?, linuxPath: String): String? {
        val cleanTarget = linuxPath.trim()
        val hostRoot = workspace?.path?.trim().orEmpty()
        return when {
            cleanTarget.isEmpty() -> null
            isWindowsHostPath(cleanTarget) -> cleanTarget.replace('/', '\\')
            hostRoot.isEmpty() -> null
            !isWindowsHostPath(hostRoot) -> resolvePosixHostPath(hostRoot, workspace?.linuxPath, cleanTarget)
            else -> resolveWindowsHostPath(hostRoot, workspace?.linuxPath, cleanTarget)
        }
    }

    private fun resolvePosixHostPath(hostRoot: String, linuxPath: String?, cleanTarget: String): String {
        val linuxRoot = linuxPath?.trim()?.trimEnd('/')
        val prefix = linuxRoot?.let { "$it/" }
        return when {
            linuxRoot.isNullOrEmpty() || cleanTarget == linuxRoot -> hostRoot
            prefix != null && cleanTarget.startsWith(prefix) ->
                hostRoot.trimEnd('/') + "/" + cleanTarget.removePrefix(prefix)
            else -> cleanTarget
        }
    }

    private fun resolveWindowsHostPath(hostRoot: String, linuxPath: String?, cleanTarget: String): String? {
        val linuxRoot = linuxPath?.trim()?.trimEnd('/')
        val prefix = linuxRoot?.let { "$it/" }
        val uncRoot = extractWslUncRoot(hostRoot)
        return when {
            !linuxRoot.isNullOrEmpty() && cleanTarget == linuxRoot -> hostRoot
            prefix != null && cleanTarget.startsWith(prefix) ->
                hostRoot.trimEnd('\\', '/') + "\\" + cleanTarget.removePrefix(prefix).replace('/', '\\')
            uncRoot != null && cleanTarget.startsWith("/") -> uncRoot + cleanTarget.replace('/', '\\')
            else -> null
        }
    }

    private fun isWindowsHostPath(path: String): Boolean {
        val hasDrivePrefix = path.length >= 2 && path[0].isLetter() && path[1] == ':'
        val isUnc = path.startsWith("\\\\") || path.startsWith("//")
        return hasDrivePrefix || isUnc
    }

    private fun extractWslUncRoot(path: String): String? {
        val normalized = path.replace('/', '\\')
        val parts = if (normalized.startsWith("\\\\")) {
            normalized.removePrefix("\\\\").split('\\').filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        val host = parts.firstOrNull()?.lowercase()
        val isWslHost = host == "wsl.localhost" || host == "wsl$"
        return if (parts.size >= UNC_HOST_AND_SHARE_SEGMENTS && isWslHost) {
            "\\\\${parts[0]}\\${parts[1]}"
        } else {
            null
        }
    }
}
