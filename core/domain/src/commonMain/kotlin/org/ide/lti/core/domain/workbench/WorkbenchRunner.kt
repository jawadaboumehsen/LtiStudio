/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workbench

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolId
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.WorkbenchOps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.ToolResult
import org.ide.lti.core.domain.pipeline.toolkit.AckStore
import org.ide.lti.core.domain.pipeline.toolkit.JobLock
import org.ide.lti.core.domain.pipeline.toolkit.LockResult
import org.ide.lti.core.domain.pipeline.toolkit.Refusal
import org.ide.lti.core.domain.pipeline.toolkit.RefusalCatalog
import org.ide.lti.core.domain.pipeline.toolkit.RefusalException
import org.ide.lti.core.domain.pipeline.toolkit.RestorePoint
import org.ide.lti.core.domain.pipeline.toolkit.RestorePointStore
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.linkInWorkspace
import org.ide.lti.core.domain.ports.runToEnd
import org.ide.lti.core.domain.repository.run.RunRepository
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.run.StepCommand
import org.ide.lti.core.model.workspace.Workspace
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand

/**
 * Runs the interactive ROM tools (boot, images, content, restore) in a workspace's WSL folder through the
 * build service. One editing job per workspace at a time (FR-039); every command is cancellable (FR-036) and
 * every failure is a [Refusal] naming cause, item and next step (FR-037).
 */
class WorkbenchRunner(
    private val workspaces: WorkspaceRepository,
    private val port: PipelineExecutionPort,
    private val lock: JobLock,
    private val restorePoints: RestorePointStore,
    private val acknowledgements: AckStore,
    /** A workbench job never changes a workspace while one of its builds is queued or running. */
    private val runs: RunRepository? = null,
    /** The active WSL distribution: a workspace found in the work folder records none of its own. */
    private val distro: () -> String? = { null },
    /** Where every job's start, end and reported lines go (the Studio's Output panel). */
    val log: WorkbenchLog = WorkbenchLog(),
) {
    private val activeJobCount = MutableStateFlow(0)

    /** Number of interactive workbench jobs currently running across workspaces. */
    val activeJobs: StateFlow<Int> = activeJobCount.asStateFlow()

    /** Whether [feature] (a [RiskyFeature]) was acknowledged in [workspaceId]; asked once per workspace (FR-035). */
    suspend fun isAcknowledged(workspaceId: String, feature: String): Boolean =
        acknowledgements.isAcknowledged(workspace(workspaceId), feature)

    suspend fun acknowledge(workspaceId: String, feature: String) {
        acknowledgements.acknowledge(workspace(workspaceId), feature, Clock.System.now().toString())
    }

    private suspend fun workspace(id: String): Workspace =
        checkNotNull(workspaces.getWorkspace(id)) { "Workspace $id not found" }

    /**
     * Runs [block] holding [workspaceId]'s job lock as [jobName]; refuses when another job holds it. Also refused
     * while the workspace holds a link where the tools work ([checkLinks]: only freeing a folder goes without).
     */
    suspend fun <T> job(
        workspaceId: String,
        jobName: String,
        checkLinks: Boolean = true,
        block: suspend Job.() -> T,
    ): T {
        val ws = workspace(workspaceId)
        return when (val acquired = lock.acquire(ws, jobName)) {
            is LockResult.Locked -> throw RefusalException(RefusalCatalog.workspaceLocked(holder = acquired.holderName))

            is LockResult.Acquired -> {
                activeJobCount.update { it + 1 }
                try {
                    log.add(LogLevel.INF, "$jobName: started in ${ws.name}")
                    refuseDuringBuild(workspaceId)
                    val job = Job(ws)
                    if (checkLinks) job.requireNoLinks()
                    job.block().also { log.add(LogLevel.OK, "$jobName: done") }
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    when (e) {
                        is CancellationException -> log.add(LogLevel.WRN, "$jobName: cancelled")
                        is RefusalException -> log.add(LogLevel.ERR, "$jobName: ${e.refusal.cause} (${e.refusal.item})")
                        else -> log.add(LogLevel.ERR, "$jobName: ${e.message ?: e::class.simpleName}")
                    }
                    throw e
                } finally {
                    activeJobCount.update { (it - 1).coerceAtLeast(0) }
                    // Released even when the job was cancelled: a cancelled coroutine cannot run the remote delete.
                    withContext(NonCancellable) { acquired.handle.release() }
                }
            }
        }
    }

    /**
     * Reads without the job lock or the service's workspace lock (listing, viewing): a build's next step must never
     * find the workspace held by a page that only looks at it. Its commands are refused while a build runs.
     */
    suspend fun <T> read(workspaceId: String, block: suspend Job.() -> T): T =
        Job(workspace(workspaceId), exclusive = false).block()

    private suspend fun refuseDuringBuild(workspaceId: String) {
        runs?.latestActive(workspaceId)?.let { throw RefusalException(RefusalCatalog.buildRunning(it.id)) }
    }

    inner class Job internal constructor(val ws: Workspace, private val exclusive: Boolean = true) {
        val root: String = checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }

        fun abs(rel: String): String = if (rel.startsWith("/")) rel else "$root/$rel"

        /** A line of this job's own in the Output panel. */
        fun report(level: LogLevel, text: String) {
            log.add(level, text)
        }

        /** Runs typed [command] to the end (cancelling the job stops it); refuses with its error output on failure. */
        suspend fun <R> run(command: PureToolCommand<R>): R {
            val result = runChecked(command)
            return command.parseResult(
                CommandExecutionResult(
                    exitCode = result.exitCode,
                    stdout = result.stdout,
                    stderr = result.stderr,
                    durationMs = 0L,
                ),
            )
        }

        /** Runs typed [command] and returns its checked raw stdout text. */
        suspend fun runStdout(command: PureToolCommand<*>): String = runChecked(command).stdout

        /** Runs typed [operation] to the end (cancelling stops it); refuses with its error output on failure. */
        suspend fun <R> run(operation: PureToolOperation<R>): R {
            val result = runChecked(operation)
            return operation.parseResult(
                CommandExecutionResult(
                    exitCode = result.exitCode,
                    stdout = result.stdout,
                    stderr = result.stderr,
                    durationMs = 0L,
                ),
            )
        }

        /** Runs typed [operation] and returns its checked raw stdout text. */
        suspend fun runStdout(operation: PureToolOperation<*>): String = runChecked(operation).stdout

        suspend fun tryRun(command: PureToolCommand<*>): ToolResult {
            if (!exclusive) refuseDuringBuild(ws.id)
            return port.runToEnd(ws, command, exclusive = exclusive)
        }

        suspend fun tryRun(operation: PureToolOperation<*>): ToolResult {
            if (!exclusive) refuseDuringBuild(ws.id)
            val pinned = resolvePinnedTools(operation)
            return port.runToEnd(ws, operation, exclusive = exclusive, pinnedTools = pinned)
        }

        suspend fun tryRun(step: StepCommand): ToolResult {
            if (!exclusive) refuseDuringBuild(ws.id)
            return port.runToEnd(ws, step.copy(exclusive = exclusive))
        }

        private suspend fun resolvePinnedTools(operation: PureToolOperation<*>): Map<String, String> {
            val ids = operation.pinnedToolArguments.values.distinct()
            if (ids.isEmpty()) return emptyMap()
            return buildMap {
                for (id in ids) {
                    val resolved = if (id == ToolId.MKDTBOIMG) {
                        runCatchingCancellable { toolPath(id.logicalName) }.getOrNull().orEmpty()
                    } else {
                        toolPath(id.logicalName)
                    }
                    put(id.logicalName, resolved)
                }
            }
        }

        /**
         * Whether the folder holding [rel], with every link on its way followed, lies inside [base] (workspace-
         * relative, "" for the workspace), and [base], resolved the same way, inside the workspace: a link at the
         * base would otherwise move both out together. [rel] itself may be a link, which this does not judge: the
         * caller replaces it (`rm` first, or `mv -T`), never writes through it. Folders that do not exist yet are
         * judged by the part that does.
         */
        suspend fun folderResolvesInside(rel: String, base: String): Boolean = tryRun(
            WorkbenchOps.folderResolvesInside(
                target = ToolPath(abs(rel)),
                base = ToolPath(abs(base).trimEnd('/')),
                root = ToolPath(root),
            ),
        ).exitCode == 0

        /**
         * The tools clear and write `workbench/` freely, so it must hold only their own folders and files: a link
         * there would take an `rm -rf` or a redirect out of the workspace. Checked once for every tool, before any
         * of them runs. Ramdisk and APEX contents are firmware, where links are normal; they are read or replaced
         * as files (`find -type f`), never written through. The rest of the workspace is [linkInWorkspace]'s.
         */
        internal suspend fun requireNoLinks() {
            val link = scratchLink(this) ?: port.linkInWorkspace(ws) ?: return
            throw RefusalException(
                Refusal(
                    "The workspace holds a link where the tools work, which could lead them out of it.",
                    link.removePrefix("$root/"),
                    "Remove it, or free the folder in Workspace > Disk usage; nothing was changed.",
                ),
            )
        }

        /** Refuses a write to [rel] unless [folderResolvesInside]. */
        suspend fun requireFolderInside(rel: String, base: String) {
            if (!folderResolvesInside(rel, base)) {
                throw RefusalException(
                    Refusal(
                        "This path leaves the workspace through a link.",
                        rel,
                        "Remove the link and try again; nothing was changed.",
                    ),
                )
            }
        }

        /** [rel] as Windows sees it (`\\wsl.localhost\<distro>\…`), for opening in Explorer; null without a distro. */
        fun hostPath(rel: String): String? = (ws.environmentId?.distro ?: distro())?.let { name ->
            "\\\\wsl.localhost\\$name\\" + abs(rel).trim('/').replace('/', '\\')
        }

        /**
         * The executable the build service runs for [toolId] (its `~/.ltirom/tools.d/<id>.json` manifest), for a
         * script that needs the tool or a file shipped beside it.
         */
        suspend fun toolPath(toolId: String): String =
            run(WorkbenchOps.toolPath(toolId)).ifEmpty { throw RefusalException(RefusalCatalog.toolMissing(toolId)) }

        suspend fun exists(rel: String): Boolean = port.stat(ws, rel).exists

        suspend fun readText(rel: String): String? = port.readFile(ws, rel)

        suspend fun writeText(rel: String, text: String) {
            check(port.uploadFile(ws, rel, text.encodeToByteArray())) { "Could not write $rel" }
        }

        /**
         * Copies [itemRel] (file or folder) to `restore/<tool>/<stamp>/<itemRel>` and records it in the workspace
         * restore index before a destructive change (FR-038).
         */
        suspend fun backup(tool: String, itemRel: String): RestorePoint {
            val now = Clock.System.now()
            val backupRel = "restore/$tool/${now.toEpochMilliseconds()}/$itemRel"
            // An item the tool is about to create has nothing to copy: its point records that it was added.
            val added = !exists(itemRel)
            if (!added) {
                run(WorkbenchOps.backupCopy(ToolPath(abs(itemRel)), ToolPath(abs(backupRel))))
            }
            val point = RestorePoint(
                id = "$tool:${now.toEpochMilliseconds()}:$itemRel",
                tool = tool,
                itemPath = itemRel,
                createdAt = now.toString(),
                backupPath = backupRel,
                added = added,
            )
            restorePoints.addRestorePoint(ws, point)
            return point
        }
    }
}

private const val DETAILS_LIMIT = 4_000
private const val SCRATCH = "workbench"

private suspend fun WorkbenchRunner.Job.runChecked(operation: PureToolOperation<*>): ToolResult = requireAccepted(
    root = root,
    result = tryRun(operation),
    accepted = operation.acceptedExitCodes,
    name = operation::class.simpleName ?: "operation",
    args = operation.getArguments(),
)

private suspend fun WorkbenchRunner.Job.runChecked(command: PureToolCommand<*>): ToolResult = requireAccepted(
    root = root,
    result = tryRun(command),
    accepted = command.acceptedExitCodes,
    name = command.toolId.logicalName,
    args = command.getArguments(),
)

private suspend fun scratchLink(job: WorkbenchRunner.Job): String? {
    if (!job.exists(SCRATCH)) return null
    val scan = job.tryRun(
        FindCommand(
            rootPath = job.abs(SCRATCH),
            expression = listOf(
                "(",
                "-path",
                "*/$SCRATCH/boot/*/ramdisk/*",
                "-o",
                "-path",
                "*/$SCRATCH/apex/*/*",
                "-o",
                "-path",
                "*/$SCRATCH/browse/*.f2fs/*",
                ")",
                "-prune",
                "-o",
                "-type",
                "l",
                "-print",
            ),
        ),
    )
    check(scan.exitCode == 0) { "The scratch folder could not be checked for links: ${scan.stderr.trim()}" }
    return scan.stdout.lineSequence().firstOrNull(String::isNotBlank)
}

private fun requireAccepted(
    root: String,
    result: ToolResult,
    accepted: Set<Int>,
    name: String,
    args: List<String>,
): ToolResult {
    if (result.exitCode !in accepted) {
        throw RefusalException(
            Refusal(
                cause = "$name failed (exit ${result.exitCode}).",
                item = args.lastOrNull { it.startsWith("/") }?.removePrefix("$root/") ?: name,
                nextStep = "Check the details, fix the input and try again.",
                details = result.stderr.ifBlank { result.stdout }.trim().takeLast(DETAILS_LIMIT),
            ),
        )
    }
    return result
}

/** Features that change what the device boots and so are acknowledged before their first use in a workspace. */
object RiskyFeature {
    const val ROOT_PATCH: String = "root-patch"
    const val VBMETA_FLAGS: String = "vbmeta-flags"
    const val KERNEL_OVERRIDE: String = "kernel-override"
    const val LIBRARY_PATCH: String = "library-patch"
    const val PACKAGE_REBUILD: String = "package-rebuild"
}
