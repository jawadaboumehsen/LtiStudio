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

import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.toStep
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.toolkit.FormatDetector
import org.ide.lti.core.domain.pipeline.toolkit.JobLock
import org.ide.lti.core.domain.pipeline.toolkit.PackageFormat
import org.ide.lti.core.domain.pipeline.toolkit.withLock
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.requireNoLinkInWorkspace
import org.ide.lti.core.domain.repository.run.RunRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.workspace.Workspace
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.mv.ExecuteCommand as MvCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.xxd.ExecuteCommand as XxdCommand

/** A firmware archive in the workspace folder; [ref] is what `AcquisitionSettings.archiveRef` stores. */
data class FirmwareArchive(
    val ref: String,
    val name: String,
    val sizeBytes: Long,
    val detectedFormat: PackageFormat? = null,
)

/**
 * The firmware archives of a workspace, kept in `firmware/downloaded/` where the Acquire stage looks for them.
 * Importing copies the file inside WSL (from its `/mnt/<drive>` path), so a multi-GB archive never passes
 * through the app's memory.
 */
class FirmwareArchives(
    private val workspaces: WorkspaceRepository,
    private val execution: PipelineExecutionPort,
    /** An import waits for no build: it is refused while one runs, and holds the lock a build start takes. */
    private val runs: RunRepository? = null,
    private val jobLock: JobLock? = null,
    /** A Windows path as WSL sees it (`C:\a.zip` -> `/mnt/c/a.zip`). */
    private val toLinuxPath: (String) -> String,
) {
    /** [localPath] (a Windows path) as WSL sees it. */
    fun linuxPathOf(localPath: String): String = toLinuxPath(localPath)

    /** The archives already in the workspace folder, by name. */
    suspend fun list(workspaceId: String): List<FirmwareArchive> {
        val ws = workspace(workspaceId)
        val dir = "${root(ws)}/$DIR"
        // Listing changes nothing: the folder is made by the first import, which checks the way there.
        if (!execution.stat(ws, DIR).exists) return emptyList()
        val out = run(
            ws,
            FindCommand(
                rootPath = dir,
                expression = listOf("-maxdepth", "1", "-type", "f", "!", "-name", "*.partial"),
                printfFormat = LISTING,
            ),
        )
        return out.lines().mapNotNull { line ->
            val (size, name) = line.split('\t', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
            FirmwareArchive(ref = "$DIR/$name", name = name, sizeBytes = size.toLongOrNull() ?: 0L)
        }.sortedBy { it.name }.map { it.copy(detectedFormat = detect(ws, "$dir/${it.name}")) }
    }

    /** Copies the archive at [localPath] (a path on this computer) into the workspace folder. */
    suspend fun import(workspaceId: String, localPath: String): FirmwareArchive {
        val ws = workspace(workspaceId)
        val lock = jobLock ?: return importHeld(ws, localPath)
        return lock.withLock(
            ws,
            IMPORT_HOLDER,
            onLocked = { error("\"$it\" is changing this workspace; import after it.") },
        ) {
            importHeld(ws, localPath)
        }
    }

    private suspend fun importHeld(ws: Workspace, localPath: String): FirmwareArchive {
        check(
            runs?.latestActive(ws.id) == null,
        ) { "A build is running in this workspace; import when it has finished." }
        execution.requireNoLinkInWorkspace(ws)
        val source = toLinuxPath(localPath)
        val name = source.substringAfterLast('/')
        require(name.isNotBlank() && !name.endsWith(".partial")) { "Not a file: $localPath" }
        val dest = "${root(ws)}/$DIR/$name"
        run(ws, MkdirCommand(parents = true, directories = listOf("${root(ws)}/$DIR")))
        // Copy to a side name of its own first: an interrupted copy never looks like a complete archive.
        val partial = "$dest.${java.util.UUID.randomUUID()}.partial"
        try {
            run(
                ws,
                CpCommand(force = true, endOfOptions = true, paths = listOf(source, partial)),
                timeoutMs = COPY_TIMEOUT_MS,
            )
            run(
                ws,
                MvCommand(force = true, noTargetDirectory = true, endOfOptions = true, paths = listOf(partial, dest)),
            )
        } finally {
            withContext(NonCancellable) {
                runCatchingCancellable {
                    run(ws, RmCommand(force = true, endOfOptions = true, paths = listOf(partial)))
                }
            }
        }
        return FirmwareArchive(
            ref = "$DIR/$name",
            name = name,
            sizeBytes = execution.stat(ws, "$DIR/$name").sizeBytes,
            detectedFormat = detect(ws, dest),
        )
    }

    /** The container format from the file's first bytes (FR-001: content, never the name); null when unknown. */
    private suspend fun detect(ws: Workspace, path: String): PackageFormat? {
        val header = runCatchingCancellable {
            run(ws, XxdCommand(plain = true, length = HEADER_BYTES, file = path))
        }.getOrNull() ?: return null
        return FormatDetector.detect(FormatDetector.fromHex(header)).takeIf { it != PackageFormat.Unknown }
    }

    private suspend fun workspace(id: String): Workspace =
        checkNotNull(workspaces.getWorkspace(id)) { "Workspace $id not found" }

    private fun root(ws: Workspace) = ws.linuxPath ?: ws.path

    private suspend fun run(ws: Workspace, command: PureToolCommand<*>, timeoutMs: Long = QUICK_TIMEOUT_MS): String {
        val result = execution.execute(ws, command.toStep(root(ws), timeout = timeoutMs))
        check(result.exitCode == 0) {
            "${command.toolId.logicalName} failed: ${result.stderr.ifBlank { result.stdout }.trim()}"
        }
        return result.stdout
    }

    companion object {
        const val DIR: String = "firmware/downloaded"
        private const val LISTING = "%s\\t%f\\n" // find -printf: size<TAB>name per file
        private const val QUICK_TIMEOUT_MS = 60_000L
        private const val HEADER_BYTES = "512"
        private const val COPY_TIMEOUT_MS = 3_600_000L
        const val IMPORT_HOLDER: String = "Importing a firmware archive"
    }
}
