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

import io.ltirom.tooling.client.RemoteToolRunAdapter
import io.ltirom.tooling.client.resilience.DaemonHeartbeatMonitor
import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.CommandRunOptions
import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.RemoteCancellationUnconfirmedException
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRunPort
import io.ltirom.tooling.core.ports.RemoteTransportPort
import io.ltirom.tooling.core.remote.RunPurpose
import io.ltirom.tooling.operations.ToolStore
import io.ltirom.tooling.operations.ToolStoreOps
import io.ltirom.tooling.operations.ToolStoreSwitchSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.data.tools.KotlinStoreLayout.shellQuote
import org.ide.lti.core.data.tools.KotlinStoreLayout.toDomain
import org.ide.lti.core.data.tools.KotlinStoreLayout.validateGroupId
import org.ide.lti.core.data.tools.KotlinStoreLayout.validateOpId
import org.ide.lti.core.data.tools.KotlinStoreLayout.validateVersionId
import org.ide.lti.core.domain.setup.RecipeConfig
import org.ide.lti.core.domain.setup.ToolGroupCatalog
import org.ide.lti.core.domain.setup.ToolGroupId
import org.ide.lti.core.domain.setup.ToolSource
import org.ide.lti.core.domain.tools.BranchRefInfo
import org.ide.lti.core.domain.tools.ChoiceUpdate
import org.ide.lti.core.domain.tools.DurableOperationResult
import org.ide.lti.core.domain.tools.GroupLinks
import org.ide.lti.core.domain.tools.GroupState
import org.ide.lti.core.domain.tools.InitInfo
import org.ide.lti.core.domain.tools.InstallEvent
import org.ide.lti.core.domain.tools.InstallRequest
import org.ide.lti.core.domain.tools.InterruptedOp
import org.ide.lti.core.domain.tools.PinnedTools
import org.ide.lti.core.domain.tools.RefListing
import org.ide.lti.core.domain.tools.ResolvedSource
import org.ide.lti.core.domain.tools.ResolvedSourceCheck
import org.ide.lti.core.domain.tools.Selection
import org.ide.lti.core.domain.tools.TagRefInfo
import org.ide.lti.core.domain.tools.ToolError
import org.ide.lti.core.domain.tools.ToolInventory
import org.ide.lti.core.domain.tools.ToolStorePort
import org.ide.lti.core.model.setup.ToolRef
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import io.ltirom.tooling.adapters.cat.ExecuteCommand as CatCommand
import io.ltirom.tooling.adapters.git.LsRemoteCommand as GitLsRemoteCommand
import io.ltirom.tooling.adapters.git.LsTreeCommand as GitLsTreeCommand
import io.ltirom.tooling.adapters.git.RevParseCommand as GitRevParseCommand
import io.ltirom.tooling.adapters.readlink.ExecuteCommand as ReadlinkCommand

typealias ToolErrorException = org.ide.lti.core.domain.tools.ToolErrorException

@Suppress("LargeClass")
class KotlinToolStoreAdapter(
    private val transport: RemoteTransportPort,
    private val heartbeatMonitor: DaemonHeartbeatMonitor? = null,
    private val serverDirProvider: suspend () -> String,
    private val catalog: ToolGroupCatalog = ToolGroupCatalog,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        },
    private val freeSpaceThresholdKbProvider: suspend (ToolGroupId) -> Long = { group ->
        if (group.value == "android-tools") 8L * 1024 * 1024 else 2L * 1024 * 1024
    },
    private val commandRunner: RemoteCommandRunner = RemoteCommandRunner(transport),
    private val toolRun: ToolRunPort = RemoteToolRunAdapter(transport),
) : ToolStorePort {
    private val recipeRunner = KotlinRecipeRunner(transport, commandRunner, toolRun)
    private val activeOperations = ConcurrentHashMap<ToolGroupId, String>()
    private val activeJobs = ConcurrentHashMap<ToolGroupId, Job>()
    private val unconfirmedCancellations = UnconfirmedCancellations(transport)
    private val cancelledGroups = ConcurrentHashMap.newKeySet<ToolGroupId>()

    /**
     * Held while a group's folders and `current` link change (publish, switch, remove): their filesystem checks
     * and the changes that follow must not interleave, or a removal could delete the version just switched to.
     */
    private val groupLock = GroupLocks()

    private val installer = KotlinToolInstaller(
        object : ToolInstallHost {
            override val catalog get() = this@KotlinToolStoreAdapter.catalog
            override val json get() = this@KotlinToolStoreAdapter.json
            override val commandRunner get() = this@KotlinToolStoreAdapter.commandRunner
            override val recipeRunner get() = this@KotlinToolStoreAdapter.recipeRunner
            override val unconfirmedCancellations get() = this@KotlinToolStoreAdapter.unconfirmedCancellations
            override val activeOperations get() = this@KotlinToolStoreAdapter.activeOperations
            override val activeJobs get() = this@KotlinToolStoreAdapter.activeJobs
            override val cancelledGroups get() = this@KotlinToolStoreAdapter.cancelledGroups

            override fun ensureNotCancelled(group: ToolGroupId) {
                this@KotlinToolStoreAdapter.ensureNotCancelled(group)
            }

            override suspend fun homeDir(): String = this@KotlinToolStoreAdapter.homeDir()

            override suspend fun toolsBaseDir(): String = this@KotlinToolStoreAdapter.toolsBaseDir()

            override suspend fun requiredFreeSpaceKb(group: ToolGroupId): Long = freeSpaceThresholdKbProvider(group)

            override suspend fun <R> exec(
                command: PureToolCommand<R>,
                workDir: String?,
                timeoutSeconds: Long,
            ): Result<R> = this@KotlinToolStoreAdapter.exec(command, workDir, timeoutSeconds)

            override suspend fun <R> exec(
                operation: PureToolOperation<R>,
                workDir: String?,
                timeoutSeconds: Long,
            ): Result<R> = this@KotlinToolStoreAdapter.exec(operation, workDir, timeoutSeconds)

            override suspend fun withGroupLock(group: ToolGroupId, block: suspend () -> Unit) {
                groupLock(group).withLock { block() }
            }

            override suspend fun switchVersion(
                group: ToolGroupId,
                versionId: String,
                choice: ChoiceUpdate,
            ): Result<Unit> = useInternal(group, versionId, choice).map { }

            override suspend fun writeResultFile(
                opId: String,
                group: String,
                versionId: String?,
                reused: Boolean,
                ok: Boolean,
                error: String?,
            ) {
                this@KotlinToolStoreAdapter.writeResultFile(opId, group, versionId, reused, ok, error)
            }
        },
    )

    /** Cancel can arrive between two commands; every phase boundary asks before it goes on. */
    private fun ensureNotCancelled(group: ToolGroupId) {
        if (group in cancelledGroups) throw CancellationException("Installation of ${group.value} was cancelled")
    }

    private suspend fun homeDir(): String {
        val serverDir = serverDirProvider()
        return serverDir.substringBeforeLast("/.ltirom/", missingDelimiterValue = serverDir)
    }

    private suspend fun toolsBaseDir(): String = "${homeDir()}/LtiRomTools"

    private suspend fun hasCommandAdmission(): Boolean = heartbeatMonitor?.let {
        val acknowledged = it.awaitInitialHeartbeat()
        if (acknowledged) it.start()
        acknowledged
    } ?: true

    private suspend fun <R> exec(
        command: PureToolCommand<R>,
        workDir: String? = null,
        timeoutSeconds: Long = 30L,
    ): Result<R> = execTyped(
        toolLabel = command.toolId.logicalName,
        args = command.getArguments(),
        acceptedExitCodes = command.acceptedExitCodes,
        workDir = workDir,
        parse = command::parseResult,
    ) { wd ->
        toolRun.executeRaw(
            command,
            CommandRunOptions(
                workingDirectory = wd,
                timeoutMs = timeoutSeconds * 1_000L,
                purpose = RunPurpose.SETUP,
            ),
        )
    }

    private suspend fun <R> exec(
        operation: PureToolOperation<R>,
        workDir: String? = null,
        timeoutSeconds: Long = 30L,
    ): Result<R> = execTyped(
        toolLabel = operation.toolName,
        args = operation.getArguments(),
        acceptedExitCodes = operation.acceptedExitCodes,
        workDir = workDir,
        parse = operation::parseResult,
    ) { wd ->
        toolRun.executeRaw(
            operation,
            CommandRunOptions(
                workingDirectory = wd,
                timeoutMs = timeoutSeconds * 1_000L,
                purpose = RunPurpose.SETUP,
            ),
        )
    }

    @Suppress("LongParameterList")
    private suspend fun <R> execTyped(
        toolLabel: String,
        args: List<String>,
        acceptedExitCodes: Set<Int>,
        workDir: String?,
        parse: (CommandExecutionResult) -> R,
        invoke: suspend (String) -> CommandExecutionResult,
    ): Result<R> {
        if (!hasCommandAdmission()) {
            val admissionErr = ToolError.AdmissionRequired("Build service did not acknowledge client heartbeat")
            return Result.failure(ToolErrorException(admissionErr))
        }
        val wd = workDir ?: homeDir()
        val res = invoke(wd)
        return if (res.exitCode in acceptedExitCodes) {
            Result.success(parse(res))
        } else {
            val cmdStr = (listOf(toolLabel) + args).take(2).joinToString(" ")
            val errOutput = res.stderr.ifBlank { res.stdout }
            val failErr = ToolError.BuildFailed("Command '$cmdStr' failed with exit ${res.exitCode}: $errOutput")
            Result.failure(ToolErrorException(failErr))
        }
    }

    override suspend fun init(): Result<InitInfo> = try {
        val base = toolsBaseDir()
        val legacyOutputs =
            ToolGroupCatalog.allOutputs
                .flatMap { listOf(it.file, it.toolId) + it.aliases.keys }
                .toSet()
        val out = exec(
            ToolStoreOps.initWorkspace(
                baseDir = ToolPath(base),
                groupIds = ToolGroupCatalog.allGroups.map { it.id.value },
                legacyOutputNames = legacyOutputs.sorted(),
            ),
        ).getOrThrow()
        Result.success(InitInfo(legacyBinMovedTo = out.legacyBinMovedTo, deletedPaths = out.deletedPaths))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
    override suspend fun status(catalog: ToolGroupCatalog): Result<ToolInventory> = try {
        val base = toolsBaseDir()
        val sFile = ToolSettingsFile(commandRunner, base)
        val settingsRes = sFile.readSettings()
        if (settingsRes.isFailure) {
            val ex = settingsRes.exceptionOrNull()
            return Result.failure(ex ?: ToolErrorException(ToolError.Internal("$base/settings.json can't be read")))
        }
        val selections = settingsRes.getOrThrow().picks
        val unreadablePicks = settingsRes.getOrThrow().unreadable
        val groupStates = mutableMapOf<ToolGroupId, GroupState>()

        val interruptedByGroup = exec(ToolStore.interrupted(ToolPath(base)))
            .getOrNull().orEmpty()
            .entries.associate { (grp, op) ->
                ToolGroupId(grp) to InterruptedOp(opId = op.opId, versionId = op.versionId, startedAt = op.startedAt)
            }

        for (group in catalog.allGroups) {
            val groupDir = "$base/bin/${group.id.value}"
            val inspection = exec(ToolStore.inspect(ToolPath(groupDir))).getOrThrow()
            val groupSelection = selections[group.id]?.let { Selection(it.first, it.second) }
            val interruptedOp = if (!activeOperations.containsKey(group.id)) interruptedByGroup[group.id] else null
            if (inspection.absent) {
                groupStates[group.id] =
                    GroupState(
                        group = group.id,
                        installed = emptyList(),
                        current = null,
                        selection = groupSelection,
                        interrupted = interruptedOp,
                    )
                continue
            }

            val rawCurrent = inspection.currentVersion
            val installedList =
                KotlinStoreLayout.verifyInstalledVersions(
                    groupDir = groupDir,
                    blocks = inspection.versions,
                    groupId = group.id,
                    catalog = catalog,
                    json = json,
                    exec = { exec(it) },
                    probeVersion = rawCurrent,
                )
            val currentVer = installedList.firstOrNull { it.id == rawCurrent }
            val isKnownSelection = groupSelection != null && groupSelection.id == rawCurrent
            val isKnownPinned =
                when (val src = group.source) {
                    is ToolSource.Git -> {
                        val resolved = ResolvedSource.Git(src.recommendedUrl, src.pinnedRef, src.pinnedCommit)
                        KotlinStoreLayout.computeVersionId(resolved) == rawCurrent
                    }

                    is ToolSource.Release -> {
                        (group.recipe as? RecipeConfig.Release)?.versions?.any { it.version == rawCurrent } == true
                    }
                }
            val defaultGroup = ToolGroupCatalog.DEFAULT_GROUPS.firstOrNull { it.id == group.id }
            val isDefaultPinned =
                when (val src = defaultGroup?.source) {
                    is ToolSource.Git -> {
                        val resolved = ResolvedSource.Git(src.recommendedUrl, src.pinnedRef, src.pinnedCommit)
                        KotlinStoreLayout.computeVersionId(resolved) == rawCurrent
                    }

                    is ToolSource.Release -> {
                        (defaultGroup.recipe as? RecipeConfig.Release)?.versions?.any {
                            it.version == rawCurrent
                        } == true
                    }

                    null -> false
                }
            // A damaged pick is reported like an unknown selection: this group needs an explicit choice, the rest work.
            val currentUnknown =
                group.id in unreadablePicks ||
                    (
                        rawCurrent != null && currentVer == null && !isKnownSelection &&
                            !isKnownPinned && !isDefaultPinned
                        )
            groupStates[group.id] =
                GroupState(
                    group = group.id,
                    installed = installedList,
                    current = currentVer,
                    selection = groupSelection,
                    currentUnknown = currentUnknown,
                    interrupted = interruptedOp,
                )
        }
        Result.success(ToolInventory(groups = groupStates))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    @Suppress("NestedBlockDepth")
    override suspend fun refs(group: ToolGroupId, repoUrl: String): Result<RefListing> = try {
        validateGroupId(group)
        validateRepoUrl(repoUrl)
        val out =
            commandRunner.streamCollect(
                command = GitLsRemoteCommand(tags = true, heads = true, repoUrl = repoUrl),
                category = CommandCategory.NETWORK,
                timeoutSeconds = CommandCategory.NETWORK.defaultTimeoutSeconds,
                cwd = homeDir(),
            ).getOrThrow()

        val tagsMap = mutableMapOf<String, String>()
        val branches = mutableListOf<BranchRefInfo>()
        for (line in out.lines()) {
            val parts = line.split(Regex("""\s+"""), limit = 2)
            if (parts.size == 2) {
                val commit = parts[0].trim()
                val ref = parts[1].trim()
                if (ref.startsWith("refs/tags/")) {
                    val isPeeled = ref.endsWith("^{}")
                    val name = ref.removePrefix("refs/tags/").removeSuffix("^{}")
                    if (isPeeled || !tagsMap.containsKey(name)) {
                        tagsMap[name] = commit
                    }
                } else if (ref.startsWith("refs/heads/")) {
                    val name = ref.removePrefix("refs/heads/")
                    branches.add(BranchRefInfo(name, commit))
                }
            }
        }
        val tags = tagsMap.map { (name, commit) -> TagRefInfo(name, commit) }
        Result.success(RefListing(tags = tags, branches = branches.distinctBy { it.name }))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
    override suspend fun resolve(group: ToolGroupId, repoUrl: String, ref: ToolRef): Result<ResolvedSourceCheck> = try {
        validateGroupId(group)
        validateRepoUrl(repoUrl)
        val base = toolsBaseDir()
        val mirrorDir = KotlinStoreLayout.mirrorPath(base, group.value, repoUrl)
        val targetRef =
            when (ref) {
                is ToolRef.Tag -> "refs/tags/${ref.name}^{commit}"
                is ToolRef.Branch -> "refs/heads/${ref.name}^{commit}"
                is ToolRef.Commit -> "${ref.sha}^{commit}"
                is ToolRef.ReleaseVersion -> "refs/tags/${ref.version}^{commit}"
            }
        val prepRes =
            commandRunner.streamCollect(
                operation = ToolStoreOps.mirrorGitRepo(
                    baseDir = ToolPath(base),
                    mirrorDir = ToolPath(mirrorDir),
                    repoUrl = repoUrl,
                    lenientFetch = false,
                ),
                category = CommandCategory.NETWORK,
                timeoutSeconds = CommandCategory.NETWORK.defaultTimeoutSeconds,
                cwd = homeDir(),
                maxOutputChars = RemoteCommandRunner.MAX_DIAGNOSTIC_CHARS,
            )
        if (prepRes.isFailure) {
            return Result.failure(prepRes.exceptionOrNull()!!)
        }

        val revParseRes = exec(GitRevParseCommand(gitDir = mirrorDir, revs = listOf(targetRef)))
        if (revParseRes.isFailure) {
            throw ToolErrorException(ToolError.RefNotFound("Could not resolve ref $ref in $repoUrl"))
        }
        val revOut = revParseRes.getOrThrow()
        val commit =
            revOut.lines().map { it.trim() }.lastOrNull { it.matches(Regex("^[a-fA-F0-9]{40}$")) }
                ?: throw ToolErrorException(ToolError.RefNotFound("Could not resolve ref $ref in $repoUrl"))

        // Layout check
        val missingPaths =
            findMissingLayoutPaths(catalog, group) { cp ->
                exec(ToolStoreOps.gitLsTreePathExists(ToolPath(mirrorDir), commit, cp)).getOrDefault(false)
            }
        if (missingPaths.isNotEmpty()) {
            throw ToolErrorException(ToolError.UnsupportedLayout(missingPaths))
        }

        // Submodules: resolve gitlink commit SHAs (mode 160000) from git tree
        val submodules = mutableMapOf<String, String>()
        // Not "no submodules": if the tree cannot be read, the reviewed input was not captured, so the
        // resolution fails instead of reporting an empty (and wrong) submodule set.
        val lsTreeOut =
            exec(GitLsTreeCommand(gitDir = mirrorDir, recursive = true, treeIsh = commit)).getOrElse {
                throw ToolErrorException(
                    ToolError.Network("Could not read the submodules of $commit in $repoUrl: ${it.message}"),
                )
            }
        run {
            for (line in lsTreeOut.lines()) {
                val tabParts = line.split('\t', limit = 2)
                if (tabParts.size == 2) {
                    val metaParts = tabParts[0].trim().split(Regex("\\s+"))
                    if (metaParts.size >= 3 && metaParts[0] == "160000" && metaParts[1] == "commit") {
                        val subSha = metaParts[2]
                        val subPath = tabParts[1].trim()
                        submodules[subPath] = subSha
                    }
                }
            }
        }

        Result.success(ResolvedSourceCheck(commit = commit, submodules = submodules, layoutMissing = emptyList()))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    override fun install(request: InstallRequest): Flow<InstallEvent> = installer.install(request)

    private suspend fun writeResultFile(
        opId: String,
        group: String,
        versionId: String?,
        reused: Boolean,
        ok: Boolean = true,
        error: String? = null,
        budgetMs: Long? = null,
    ) = withContext(NonCancellable) {
        val base = toolsBaseDir()
        val jsonPayload =
            buildString {
                append("""{"schema":1,"ok":$ok,"opId":"$opId","group":"$group",""")
                if (versionId != null) append(""""versionId":"$versionId",""")
                if (error != null) append(""""message":${json.encodeToString(String.serializer(), error)},""")
                append(""""reused":$reused}""")
            }
        val writeOp = ToolStoreOps.writeResultFile(ToolPath(base), opId, jsonPayload)
        if (budgetMs == null) {
            exec(writeOp).getOrThrow()
        } else {
            withTimeoutOrNull(budgetMs.milliseconds) { exec(writeOp).getOrThrow() }
        }
    }

    override suspend fun result(opId: String): Result<DurableOperationResult?> = try {
        validateOpId(opId)
        val base = toolsBaseDir()
        val res = exec(CatCommand(files = listOf("$base/results/$opId.json")))
        if (res.isFailure) {
            val exists = exec(ToolStore.checkResultFile(ToolPath("$base/results/$opId.json"))).getOrDefault(false)
            if (!exists) {
                Result.success(null)
            } else {
                Result.failure(
                    res.exceptionOrNull() ?: ToolErrorException(
                        ToolError.Internal("Failed to read result file for $opId"),
                    ),
                )
            }
        } else {
            val stdout = res.getOrThrow()
            if (stdout.isNotBlank()) {
                val parsed = json.decodeFromString<HelperInstallResult>(stdout)
                if (parsed.ok) {
                    Result.success(DurableOperationResult(parsed.versionId, parsed.opId, parsed.reused))
                } else {
                    val errMsg = parsed.message ?: "Operation $opId failed"
                    Result.failure(ToolErrorException(ToolError.BuildFailed(errMsg)))
                }
            } else {
                Result.failure(ToolErrorException(ToolError.Internal("Result file for $opId is empty")))
            }
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    override suspend fun cancel(group: ToolGroupId, budgetMs: Long): Result<Unit> = withContext(NonCancellable) {
        validateGroupId(group)
        val opId = activeOperations[group]
        val job = activeJobs[group]
        if (opId == null && job == null) {
            return@withContext Result.success(Unit)
        }
        // One deadline for everything below: this runs uninterruptibly (a cancel must finish its bookkeeping), so
        // each wait is cut to what is left of the budget instead of adding its own full wait.
        val end = System.nanoTime() + budgetMs * NANOS_PER_MS

        fun leftMs() = ((end - System.nanoTime()) / NANOS_PER_MS).coerceAtLeast(0L)
        cancelledGroups.add(group)
        withTimeoutOrNull(leftMs().milliseconds) { commandRunner.cancelActive(group.value) }
        if (job != null) {
            val joined =
                withTimeoutOrNull((leftMs() * JOIN_SHARE_PERCENT / PERCENT).milliseconds) {
                    job.join()
                    true
                } ?: false
            if (!joined) {
                job.cancel()
                val forceJoined =
                    withTimeoutOrNull(leftMs().milliseconds) {
                        job.join()
                        true
                    } ?: false
                if (!forceJoined) {
                    return@withContext Result.failure(
                        IllegalStateException("Cancellation has not finished; workspace retained"),
                    )
                }
            }
        }
        (unconfirmedCancellations.recheck(group) as? Recheck.Blocked)?.let { blocked ->
            return@withContext Result.failure(RemoteCancellationUnconfirmedException(blocked.executionId))
        }
        if (opId != null) {
            runCatching {
                writeResultFile(
                    opId,
                    group.value,
                    null,
                    reused = false,
                    ok = false,
                    error = "Operation cancelled",
                    budgetMs = leftMs().coerceAtMost(RESULT_WRITE_BUDGET_MS),
                )
            }
            activeOperations.remove(group, opId)
        }
        if (job != null) activeJobs.remove(group, job)
        Result.success(Unit)
    }

    override suspend fun cancelAll(budgetMs: Long): List<Result<Unit>> = coroutineScope {
        // In parallel: groups are independent, and one overall budget has to cover all of them.
        activeOperations.keys().toList().map { async { cancel(it, budgetMs) } }.awaitAll()
    }

    override suspend fun use(group: ToolGroupId, versionId: String, choice: ChoiceUpdate): Result<GroupLinks> {
        if (activeOperations.containsKey(group)) {
            val err = ToolError.Busy("An operation is already active for ${group.value}")
            return Result.failure(ToolErrorException(err))
        }
        return groupLock(group).withLock { useInternal(group, versionId, choice) }
    }

    private suspend fun useInternal(group: ToolGroupId, versionId: String, choice: ChoiceUpdate): Result<GroupLinks> =
        try {
            validateGroupId(group)
            validateVersionId(versionId)
            val base = toolsBaseDir()
            val groupDir = "$base/bin/${group.value}"
            val targetVerDir = "$groupDir/$versionId"
            val groupDef = catalog.group(group)

            val outputsToCheck = groupDef?.outputs ?: emptyList()
            val supportToCheck = groupDef?.allSupportFiles().orEmpty()
            val outputSpecs = outputsToCheck.map { it.toSpec() }
            val precheckOk =
                exec(ToolStoreOps.checkContainment(ToolPath(targetVerDir), ToolPath(groupDir))).getOrDefault(false) &&
                    exec(
                        ToolStore.check(
                            versionDir = ToolPath(targetVerDir),
                            outputs = outputSpecs,
                            supportFiles = supportToCheck,
                            probe = true,
                        ),
                    ).getOrDefault(false)
            if (!precheckOk) {
                val msg = "Target version does not exist, has broken outputs, or escapes tree: $versionId"
                val err = ToolError.UnsupportedLayout(listOf(msg))
                return Result.failure(ToolErrorException(err))
            }

            val sFile = ToolSettingsFile(commandRunner, base)
            // The pick is written before the link moves (a crash in between is reconciled by the next setup,
            // which finds the picked version and switches to it); a failed switch puts the old pick back.
            val previousPick =
                if (choice == ChoiceUpdate.Keep) null else sFile.readSettings().getOrNull()?.picks?.get(group)
            val recordedSource =
                if (choice == ChoiceUpdate.Record) {
                    val vJson = exec(CatCommand(files = listOf("$groupDir/$versionId/version.json"))).getOrNull()
                    val vData = vJson?.let {
                        runCatchingCancellable {
                            json.decodeFromString<VersionData>(
                                it,
                            )
                        }.getOrNull()
                    }
                    vData?.toDomain(group, groupDef)?.source
                } else {
                    null
                }
            sFile.applyChoice(choice, group, versionId, recordedSource).onFailure { return Result.failure(it) }

            val toolsDDir = shellQuote("${homeDir()}/.ltirom/tools.d")
            val switchOp = ToolStoreOps.switchVersion(
                ToolStoreSwitchSpec(
                    targetVerDir = ToolPath(targetVerDir),
                    groupDir = ToolPath(groupDir),
                    versionId = versionId,
                    outputs = outputSpecs,
                    supportFiles = supportToCheck,
                    hasGroupDef = groupDef != null,
                    toolsDDir = toolsDDir,
                ),
            )
            val res = exec(switchOp)
            if (res.isFailure) {
                val restored =
                    if (choice != ChoiceUpdate.Keep) sFile.restore(group, previousPick) else Result.success(Unit)
                val msg =
                    if (restored.isSuccess) {
                        "Failed to switch current link to $versionId"
                    } else {
                        // The next setup would activate the pick that this failed switch was supposed to undo.
                        "Failed to switch current link to $versionId, and the saved pick for ${group.value} could " +
                            "not be put back (${restored.exceptionOrNull()?.message}): settings.json still names " +
                            "$versionId while ${group.value} keeps its previous version. Choose a version again."
                    }
                val err = ToolError.UnsupportedLayout(listOf(msg))
                Result.failure(ToolErrorException(err))
            } else {
                transport.registrationOutcome(groupDef, versionId)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }

    override suspend fun remove(group: ToolGroupId, versionId: String): Result<Unit> = groupLock(group).withLock {
        try {
            validateGroupId(group)
            validateVersionId(versionId)
            if (activeOperations.containsKey(group)) {
                val err = ToolError.Busy("An operation is already active for ${group.value}")
                return Result.failure(ToolErrorException(err))
            }
            val base = toolsBaseDir()
            val sFile = ToolSettingsFile(commandRunner, base)
            // Lenient: another group's damaged pick must not stop this group's removal; only this group's pick matters.
            val settingsRes = sFile.readSettings()
            if (settingsRes.isFailure) {
                return Result.failure(settingsRes.exceptionOrNull()!!)
            }
            val selections = settingsRes.getOrThrow().picks
            if (selections[group]?.first == versionId || group in settingsRes.getOrThrow().unreadable) {
                val err = ToolError.InUse("Cannot remove picked version $versionId")
                return Result.failure(ToolErrorException(err))
            }

            val groupDir = "$base/bin/${group.value}"
            val targetVerDir = "$groupDir/$versionId"

            val removed = exec(
                ToolStoreOps.removeVersion(
                    groupDir = ToolPath(groupDir),
                    targetDir = ToolPath(targetVerDir),
                    versionId = versionId,
                ),
            )
            if (!removed.getOrDefault(false)) {
                val err = ToolError.InUse("Cannot remove active version or invalid target $versionId")
                Result.failure(ToolErrorException(err))
            } else {
                Result.success(Unit)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    override suspend fun paths(catalog: ToolGroupCatalog): Result<PinnedTools> = try {
        val base = toolsBaseDir()
        val pathMap = mutableMapOf<String, String>()
        val verMap = mutableMapOf<String, String>()
        for (group in catalog.allGroups) {
            val groupDir = "$base/bin/${group.id.value}"
            val readlinkRes = exec(ReadlinkCommand(files = listOf("$groupDir/current")))
            val currVer = readlinkRes.getOrNull()?.trim().orEmpty()
            if (currVer.isBlank()) {
                throw ToolErrorException(ToolError.NotFound("No selected version for ${group.id.value}"))
            }
            if (currVer.isNotBlank()) {
                validateVersionId(currVer)
                val targetDir = "$groupDir/$currVer"
                val contOk = exec(ToolStoreOps.checkContainment(ToolPath(targetDir), ToolPath(groupDir)))
                    .getOrDefault(false)
                if (!contOk) {
                    val msg = "Target version directory invalid or escapes layout: $targetDir"
                    throw ToolErrorException(ToolError.UnsupportedLayout(listOf(msg)))
                }
                // The same validator as activation and the setup check: outputs, support files and the probes, so a
                // version damaged after setup passed (a deleted support directory) is not pinned into a new job.
                val intact = exec(
                    ToolStore.check(
                        versionDir = ToolPath(targetDir),
                        outputs = group.outputs.map { it.toSpec() },
                        supportFiles = group.allSupportFiles(),
                        probe = true,
                    ),
                ).getOrDefault(false)
                if (!intact) {
                    val msg = "Installed ${group.id.value} $currVer is damaged (outputs, support files or probes)"
                    throw ToolErrorException(ToolError.UnsupportedLayout(listOf(msg)))
                }
                for (out in group.outputs) {
                    pathMap[out.toolId] = "$targetDir/${out.file}"
                    verMap[out.toolId] = currVer
                }
            }
        }
        Result.success(PinnedTools(paths = pathMap, versions = verMap))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    private companion object {
        private const val NANOS_PER_MS = 1_000_000L
        private const val JOIN_SHARE_PERCENT = 80L
        private const val PERCENT = 100L
        private const val RESULT_WRITE_BUDGET_MS = 2_000L
    }
}
