/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.usecase.publish

import io.ltirom.tooling.core.PureToolCommand
import io.ltirom.tooling.core.toCheckStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.pipeline.configuration.StageSettingsValidator
import org.ide.lti.core.domain.pipeline.digestToken
import org.ide.lti.core.domain.pipeline.stages.GenerateOtaManifestStage
import org.ide.lti.core.domain.pipeline.toolkit.JobLock
import org.ide.lti.core.domain.pipeline.toolkit.withLock
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.requireNoLinkInWorkspace
import org.ide.lti.core.domain.ports.runToEnd
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.domain.workspace.WorkspaceSettingsStore
import org.ide.lti.core.model.workspace.CollisionPolicy
import org.ide.lti.core.model.workspace.PublishProvider
import org.ide.lti.core.model.workspace.PublishSettings
import org.ide.lti.core.model.workspace.Workspace
import kotlin.time.Duration.Companion.milliseconds
import io.ltirom.tooling.adapters.cp.ExecuteCommand as CpCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.mv.ExecuteCommand as MvCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand

/**
 * The release the last build produced: `out/manifest.json` and the zip it names; [ota] is the A/B OTA built next to
 * it (the manifest's `"ota"` when it is another file).
 */
data class ReleaseFiles(val zip: String, val sha256: String, val size: Long, val ota: ReleaseFiles? = null)

/** What Publish would do now, or why it cannot. */
data class PublishPreflight(
    val release: ReleaseFiles?,
    val problems: List<String>,
    /** Where the release goes, as the service sees it (a WSL path for a local export). */
    val destination: String?,
    val journal: PublishJournal?,
)

/** The running step, and how many of its [total] bytes are through when it moves data (null: not measurable). */
data class PublishTransfer(val stepId: String, val done: Long? = null, val total: Long? = null)

@Serializable
enum class PublishStepState { PENDING, DONE, FAILED }

@Serializable
data class PublishJournalStep(
    val id: String,
    val label: String,
    val state: PublishStepState = PublishStepState.PENDING,
    val detail: String? = null,
    /** Only a completed copy establishes ownership; a failed collision does not. */
    val copiedByAttempt: Boolean = false,
)

/**
 * One publish attempt (`out/publish/journal.json`). Publishing again with the same package and destination resumes
 * it: steps already done are not redone.
 */
@Serializable
data class PublishJournal(
    val provider: PublishProvider,
    val destination: String,
    val zip: String,
    val sha256: String,
    val steps: List<PublishJournalStep>,
    /** "Exported to …" when every step is done; a local export is never "live". */
    val outcome: String? = null,
    /** Includes publication settings and manifest contents; older journals cannot safely resume. */
    val requestKey: String? = null,
) {
    val finished: Boolean get() = steps.all { it.state == PublishStepState.DONE }

    /**
     * Every verify step runs again (the destination is checked anew), and the GitHub manifest is reconciled (it is
     * only written when it lacks this release); a copy whose check fails is made again.
     */
    fun reverifying(): PublishJournal = copy(
        outcome = null,
        steps = steps.map {
            if (it.id.startsWith(
                    "verify-",
                ) || it.id == "publish-manifest"
            ) {
                it.copy(state = PublishStepState.PENDING)
            } else {
                it
            }
        },
    )

    /**
     * A copy that failed verification is copied again: `verify-x` failed means `export-x` runs again too, and a
     * GitHub release whose assets are gone may be gone itself, so it is looked up (and made) again. The package is
     * checked against its manifest again on every resume: it may have changed since.
     */
    fun retryingFailedCopies(): PublishJournal {
        val redo = steps.filter { it.state == PublishStepState.FAILED && it.id.startsWith("verify-") }
            .flatMap {
                if (it.id == "verify-remote") {
                    listOf("create-release", "upload-assets")
                } else {
                    listOf("export-" + it.id.removePrefix("verify-"))
                }
            } + "verify-package"
        return copy(steps = steps.map { if (it.id in redo) it.copy(state = PublishStepState.PENDING) else it })
    }
}

/** What would stop the OTA manifest's last step, found before anything is uploaded. */
private fun otaManifestProblems(settings: PublishSettings, release: ReleaseFiles?): List<String> = buildList {
    if (settings.provider != PublishProvider.GITHUB_RELEASE || settings.manifestRepository.isNullOrBlank()) {
        return@buildList
    }
    if (settings.manifestPath.isNullOrBlank()) add("Set the manifest path, or clear the manifest repository.")
    if (listOfNotNull(release, release?.ota).any { it.size > settings.partSizeBytes }) {
        add("A package in parts cannot be an OTA download: raise the part size, or clear the manifest repository.")
    }
}

/**
 * Publish stage: copies the signed package and its manifest to their destination and verifies them there. It
 * only ever runs when the person confirms it (the build never publishes by itself). Modelled on LtiRom's
 * scripts/release/publish.sh (journal, resume, verify after upload).
 */
@Suppress("TooManyFunctions")
class PublishReleaseUseCase(
    private val workspaces: WorkspaceRepository,
    private val store: WorkspaceSettingsStore,
    private val port: PipelineExecutionPort,
    /** Publishing waits for a running build: it would copy files that build is replacing. */
    private val runs: org.ide.lti.core.domain.repository.run.RunRepository? = null,
    /** Held for the whole publish: a build cannot start (nor an edit run) while its files are being copied. */
    private val jobLock: JobLock? = null,
    /** A Windows folder as WSL sees it (`D:\ROM` -> `/mnt/d/ROM`), as for Acquire's imports. */
    private val toLinuxPath: (String) -> String,
) {
    /** [edited] is the editor's current settings (they may not be saved yet); the saved ones otherwise. */
    suspend fun preflight(workspaceId: String, edited: PublishSettings? = null): PublishPreflight {
        val ws = workspaces.getWorkspace(workspaceId)
            ?: return PublishPreflight(null, listOf("The workspace is not available."), null, null)
        val settings = edited ?: store.current(workspaceId)?.publish ?: PublishSettings()
        // The editor's unsaved values are checked here too: a part size of 0 would fail mid-upload.
        val problems = StageSettingsValidator.validatePublish(settings).errors.map { it.message }.toMutableList()
        runs?.latestActive(workspaceId)?.let {
            problems += "A build is running in this workspace; publish when it has finished."
        }
        jobLock?.currentHolder(ws)?.takeIf { it != PUBLISH_HOLDER }?.let {
            problems += "\"$it\" is changing this workspace; publish when it has finished."
        }
        val release = releaseOf(ws, problems)
        val destination = destinationOf(settings, problems)
        problems += otaManifestProblems(settings, release)
        // A journal of another package or destination says nothing about this one: its "Published" must not show next
        // to a new build, and its "Resume" would really start a new publish.
        val key = requestKey(ws, settings)
        val journal = if (release != null && destination != null) {
            readJournal(ws)?.takeIf { it.matches(settings.provider, destination, release, key) }
        } else {
            null
        }
        return PublishPreflight(release, problems, destination, journal)
    }

    /**
     * Runs (or resumes) the publish; [onProgress] gets the journal when it starts and after every step, [onTransfer]
     * the running step and its bytes. Never throws for a step. Cancelling it stops the running command and journals
     * the step as cancelled, so publishing again resumes there.
     */
    suspend fun publish(
        workspaceId: String,
        edited: PublishSettings? = null,
        onProgress: (PublishJournal) -> Unit = {},
        onTransfer: (PublishTransfer) -> Unit = {},
        reviewed: PublishPreflight? = null,
    ): PublishJournal? {
        val ws = workspaces.getWorkspace(workspaceId) ?: return null
        val lock = jobLock
        return if (lock == null) {
            publishHeld(workspaceId, edited, onProgress, onTransfer, reviewed)
        } else {
            lock.withLock(
                ws,
                PUBLISH_HOLDER,
                onLocked = { null },
            ) { publishHeld(workspaceId, edited, onProgress, onTransfer, reviewed) }
        }
    }

    @Suppress("CyclomaticComplexMethod", "ComplexCondition")
    private suspend fun publishHeld(
        workspaceId: String,
        edited: PublishSettings?,
        onProgress: (PublishJournal) -> Unit,
        onTransfer: (PublishTransfer) -> Unit,
        reviewed: PublishPreflight?,
    ): PublishJournal? {
        val ws = workspaces.getWorkspace(workspaceId)
        val check = preflight(workspaceId, edited)
        val release = check.release
        val destination = check.destination
        if (ws == null || release == null || destination == null || check.problems.isNotEmpty() ||
            (reviewed != null && (reviewed.release != release || reviewed.destination != destination))
        ) {
            return null
        }
        port.requireNoLinkInWorkspace(ws)
        val settings = edited ?: store.current(workspaceId)?.publish ?: PublishSettings()
        val requestKey = requestKey(ws, settings)
        val previous = check.journal
        // A finished publish asked for again checks its destination again: files there may be gone or changed.
        val initialJournal =
            previous?.let { if (it.finished) it.reverifying() else it.retryingFailedCopies() } ?: PublishJournal(
                provider = settings.provider,
                destination = destination,
                zip = release.zip,
                sha256 = release.sha256,
                steps = stepsFor(settings.provider, release).map { (id, label) -> PublishJournalStep(id, label) },
                requestKey = requestKey,
            )
        onProgress(initialJournal)
        return executePublishSteps(ws, settings, release, destination, initialJournal, onProgress, onTransfer)
    }

    private suspend fun executePublishSteps(
        ws: Workspace,
        settings: PublishSettings,
        release: ReleaseFiles,
        destination: String,
        initialJournal: PublishJournal,
        onProgress: (PublishJournal) -> Unit,
        onTransfer: (PublishTransfer) -> Unit,
    ): PublishJournal {
        var journal = initialJournal
        for (step in journal.steps.filter { it.state != PublishStepState.DONE }) {
            onTransfer(PublishTransfer(step.id))
            val report = { done: Long, total: Long -> onTransfer(PublishTransfer(step.id, done, total)) }
            val result = runCatching { runStep(ws, settings, release, destination, step, report) }
            (result.exceptionOrNull() as? CancellationException)?.let { cancelled ->
                val stopped = journal.with(step.copy(state = PublishStepState.FAILED, detail = CANCELLED))
                withContext(NonCancellable) { save(ws, stopped) }
                onProgress(stopped)
                throw cancelled
            }
            val updated = result.fold(
                onSuccess = { step.completed(it) },
                onFailure = { step.copy(state = PublishStepState.FAILED, detail = it.message) },
            )
            journal = journal.with(updated)
            if (journal.finished) journal = journal.copy(outcome = outcomeOf(settings.provider, destination))
            save(ws, journal)
            onProgress(journal)
            if (updated.state == PublishStepState.FAILED) break
        }
        return journal
    }

    private suspend fun requestKey(ws: Workspace, settings: PublishSettings): String = CacheKeys.sha256(
        json.encodeToString(PublishSettings.serializer(), settings.copy(collisionPolicy = CollisionPolicy.FAIL)) +
            "\n" + port.readFile(ws, MANIFEST),
    )

    private fun PublishJournal.with(step: PublishJournalStep) =
        copy(steps = steps.map { if (it.id == step.id) step else it })

    private fun PublishJournal.matches(
        provider: PublishProvider,
        destination: String,
        release: ReleaseFiles,
        requestKey: String,
    ): Boolean = this.provider == provider && this.destination == destination && sha256 == release.sha256 &&
        zip == release.zip && this.requestKey == requestKey

    private fun PublishJournalStep.completed(detail: String) = copy(
        state = PublishStepState.DONE,
        detail = detail,
        copiedByAttempt = copiedByAttempt || (id in PACKAGE_COPIES && detail != "already there, kept"),
    )

    @Suppress("LongParameterList")
    private suspend fun runStep(
        ws: Workspace,
        settings: PublishSettings,
        release: ReleaseFiles,
        dest: String,
        step: PublishJournalStep,
        report: (Long, Long) -> Unit,
    ): String = if (settings.provider == PublishProvider.GITHUB_RELEASE && step.id != "verify-package") {
        GithubReleaseSteps(port, ws, settings, release, report).run(step.id)
    } else {
        runLocalStep(ws, settings, release, dest, step, report)
    }

    @Suppress("LongParameterList")
    private suspend fun runLocalStep(
        ws: Workspace,
        settings: PublishSettings,
        release: ReleaseFiles,
        dest: String,
        step: PublishJournalStep,
        report: (Long, Long) -> Unit,
    ): String = when (step.id) {
        "verify-package" -> {
            listOfNotNull(release, release.ota).forEach { p ->
                val actual = sha256(ws, ws.abs("out/package/${p.zip}"))
                check(actual == p.sha256) { "${p.zip} does not match its manifest (sha256 $actual)." }
                val size = sizeOf(ws, ws.abs("out/package/${p.zip}"))
                check(size == p.size) { "${p.zip} is $size bytes; its manifest says ${p.size}." }
            }
            "sha256 ${release.sha256}"
        }

        "export-zip" -> {
            val policy = if (step.copiedByAttempt) CollisionPolicy.OVERWRITE else settings.collisionPolicy
            export(ws, policy, ws.abs("out/package/${release.zip}"), dest, release.zip) { done ->
                report(done, release.size)
            }
        }

        "verify-zip" -> {
            val actual = sha256(ws, "$dest/${release.zip}")
            check(actual == release.sha256) { "The exported package differs from the built one (sha256 $actual)." }
            "sha256 matches"
        }

        "export-ota" -> {
            val ota = checkNotNull(release.ota)
            val policy = if (step.copiedByAttempt) CollisionPolicy.OVERWRITE else settings.collisionPolicy
            export(ws, policy, ws.abs("out/package/${ota.zip}"), dest, ota.zip) { done -> report(done, ota.size) }
        }

        "verify-ota" -> {
            val ota = checkNotNull(release.ota)
            val actual = sha256(ws, "$dest/${ota.zip}")
            check(actual == ota.sha256) { "The exported OTA differs from the built one (sha256 $actual)." }
            "sha256 matches"
        }

        "export-manifest" -> export(ws, CollisionPolicy.OVERWRITE, ws.abs(MANIFEST), dest, manifestName(release))

        "verify-manifest" -> {
            val built = sha256(ws, ws.abs(MANIFEST))
            check(sha256(ws, "$dest/${manifestName(release)}") == built) { "The exported manifest differs." }
            "sha256 matches"
        }

        else -> error("unknown step ${step.id}")
    }

    /**
     * Copies through a temporary name and renames, so the destination never holds a half-copied file. [copied]
     * gets the temporary file's size while it grows.
     */
    @Suppress("LongParameterList")
    private suspend fun export(
        ws: Workspace,
        policy: CollisionPolicy,
        source: String,
        dest: String,
        name: String,
        copied: (Long) -> Unit = {},
    ): String {
        run(ws, MkdirCommand(parents = true, directories = listOf(dest)))
        val statDest = StatCommand(format = "%s", files = listOf("$dest/$name"))
        val exists = port.runToEnd(ws, statDest).exitCode == 0
        if (exists) {
            when (policy) {
                CollisionPolicy.FAIL -> error("$dest/$name already exists (collision policy: fail).")
                CollisionPolicy.SKIP -> return "already there, kept"
                CollisionPolicy.OVERWRITE -> Unit
            }
        }
        // A name of this attempt's own: two exports to one folder never share a temporary file.
        val partial = "$dest/.$name.${java.util.UUID.randomUUID()}.partial"
        try {
            sampling(sample = { sizeOf(ws, partial) }, report = copied) {
                run(ws, CpCommand(endOfOptions = true, paths = listOf(source, partial)))
            }
            if (policy == CollisionPolicy.OVERWRITE) {
                run(
                    ws,
                    MvCommand(
                        force = true,
                        noTargetDirectory = true,
                        endOfOptions = true,
                        paths = listOf(partial, "$dest/$name"),
                    ),
                )
            } else {
                // No-clobber: a file that appeared there meanwhile is never replaced.
                run(
                    ws,
                    MvCommand(
                        noClobber = true,
                        noTargetDirectory = true,
                        endOfOptions = true,
                        paths = listOf(partial, "$dest/$name"),
                    ),
                )
                check(port.runToEnd(ws, StatCommand(format = "%s", files = listOf(partial))).exitCode != 0) {
                    "$dest/$name appeared while it was being copied (collision policy: ${policy.name.lowercase()})."
                }
            }
        } finally {
            // This attempt's temporary file never stays behind (each attempt has a name of its own); after a rename
            // there is nothing left to remove.
            withContext(NonCancellable) {
                runCatchingCancellable {
                    run(ws, RmCommand(force = true, endOfOptions = true, paths = listOf(partial)))
                }
            }
        }
        return if (exists) "replaced $dest/$name" else "copied to $dest/$name"
    }

    @Suppress("CyclomaticComplexMethod")
    private suspend fun releaseOf(ws: Workspace, problems: MutableList<String>): ReleaseFiles? {
        val text = port.readFile(ws, MANIFEST)
        val entry = text?.let {
            runCatchingCancellable {
                Json.parseToJsonElement(
                    it,
                ).jsonObject.getValue("response").jsonArray.first().jsonObject
            }
                .getOrNull()
        }
        // A field of another type (an object, an array) is simply missing; a name must be a plain file name.
        val zip = entry?.text("filename")?.takeIf(::isPlainName)
        val sha = entry?.text("sha256")
        val size = entry?.text("size")?.toLongOrNull()?.takeIf { it > 0 }
        if (zip == null || sha == null || size == null) {
            problems += if (text == null) {
                "No release yet: run the build through Release metadata first."
            } else {
                "out/manifest.json does not name a package; build Release metadata again."
            }
            return null
        }
        if (port.stat(ws, "out/package/UNSIGNED").exists) problems += "The package is unsigned; it cannot be published."
        // An "ota" that is there but not an object is a broken manifest, not a release without an OTA.
        if (entry["ota"].let { it != null && it !is JsonObject }) {
            problems += "out/manifest.json names an OTA it does not describe; build Release metadata again."
        }
        val ota = (entry["ota"] as? JsonObject)?.let { o ->
            val name = o.text("filename")?.takeIf(::isPlainName)
            val otaSha = o.text("sha256")
            val otaSize = o.text("size")?.toLongOrNull()?.takeIf { it > 0 }
            if (name == null || otaSha == null || otaSize == null) {
                null.also { problems += "out/manifest.json names an incomplete OTA; build Release metadata again." }
            } else {
                ReleaseFiles(name, otaSha, otaSize).takeIf { name != zip }
            }
        }
        listOfNotNull(zip, ota?.zip).filterNot { port.stat(ws, "out/package/$it").exists }
            .forEach { problems += "out/package/$it is missing; build it again." }
        return ReleaseFiles(zip, sha, size, ota)
    }

    private fun destinationOf(settings: PublishSettings, problems: MutableList<String>): String? =
        when (settings.provider) {
            PublishProvider.NONE -> null.also { problems += "Choose where to publish (Provider)." }

            PublishProvider.LOCAL_EXPORT -> settings.localExportFolder?.trim()?.takeIf { WINDOWS_FOLDER.matches(it) }
                ?.let { toLinuxPath(it).trimEnd('/') }
                ?: null.also { problems += "Set the export folder (a Windows folder like D:\\ROM\\releases)." }

            PublishProvider.GITHUB_RELEASE -> settings.repository?.takeIf { it.isNotBlank() }
                ?.let { "github.com/$it" }
                ?: null.also { problems += "Set the release repository (owner/name)." }
        }

    private suspend fun sizeOf(ws: Workspace, path: String): Long? {
        val result = port.execute(
            ws,
            StatCommand(format = "%s", endOfOptions = true, files = listOf(path)).toCheckStep(ws.root).command,
        )
        return result.takeIf { it.exitCode == 0 }?.stdout?.trim()?.toLongOrNull()
    }

    private suspend fun sha256(ws: Workspace, path: String): String {
        val result = port.runToEnd(ws, Sha256sumCommand(endOfOptions = true, files = listOf(path)))
        check(result.exitCode == 0) { "sha256sum $path failed: ${result.stderr.trim()}" }
        return result.stdout.digestToken()
    }

    private suspend fun run(ws: Workspace, command: PureToolCommand<*>) {
        val result = port.runToEnd(ws, command)
        val why = result.stderr.trim().ifEmpty { "exit ${result.exitCode}" }
        check(result.exitCode == 0) {
            "${command.toolId.logicalName} ${command.getArguments().lastOrNull().orEmpty()} failed: $why"
        }
    }

    private suspend fun readJournal(ws: Workspace): PublishJournal? = port.readFile(
        ws,
        JOURNAL,
    )?.let { runCatchingCancellable { json.decodeFromString<PublishJournal>(it) }.getOrNull() }

    /** Throws when the journal is not saved: a step it does not record would be repeated or refused later. */
    private suspend fun save(ws: Workspace, journal: PublishJournal) {
        val bytes = json.encodeToString(PublishJournal.serializer(), journal).encodeToByteArray()
        check(port.uploadFile(ws, JOURNAL, bytes)) { "$JOURNAL could not be saved; publishing stopped." }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.content

    /** A file name of out/package, never a path: no separator, no `..`, not hidden. */
    private fun isPlainName(name: String): Boolean =
        name.isNotBlank() && '/' !in name && '\\' !in name && !name.startsWith(".")

    private val Workspace.root: String get() = checkNotNull(linuxPath) { "workspace $id has no WSL folder" }

    private fun Workspace.abs(rel: String): String = "$root/$rel"

    companion object {
        const val JOURNAL: String = "out/publish/journal.json"
        const val CANCELLED: String = "Cancelled"
        const val PUBLISH_HOLDER: String = "Publishing"
        private const val MANIFEST = GenerateOtaManifestStage.MANIFEST
        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
        }

        private val LOCAL_STEPS = listOf(
            "verify-package" to "Check the package against its manifest",
            "export-zip" to "Copy the package",
            "verify-zip" to "Verify the copied package",
            "export-ota" to "Copy the A/B OTA",
            "verify-ota" to "Verify the copied A/B OTA",
            "export-manifest" to "Copy the OTA manifest",
            "verify-manifest" to "Verify the copied manifest",
        )

        /** `D:\ROM`, `D:/ROM` or `\\wsl.localhost\<distro>\…` (`\\wsl$\…`). */
        private val WINDOWS_FOLDER = Regex("""^([A-Za-z]:[\\/].*|\\\\wsl(\.localhost|[$])\\.+)$""")

        private val PACKAGE_COPIES = setOf("export-zip", "export-ota")

        /** The OTA's steps only when the release has one. */
        private fun stepsFor(provider: PublishProvider, release: ReleaseFiles) =
            (if (provider == PublishProvider.GITHUB_RELEASE) GithubReleaseSteps.STEPS else LOCAL_STEPS)
                .filter { (id, _) -> release.ota != null || !id.endsWith("-ota") }

        /** A local export is "exported"; a GitHub release is "published" (its manifest step says if the OTA is). */
        private fun outcomeOf(provider: PublishProvider, destination: String) =
            if (provider == PublishProvider.GITHUB_RELEASE) "Published to $destination" else "Exported to $destination"

        private fun manifestName(release: ReleaseFiles) = release.zip.removeSuffix(".zip") + ".json"
    }
}

/**
 * Runs [block] while [sample] is read every second and, when it answers, handed to [report]. A sample is only a
 * progress reading: one that fails (even while being cancelled, as a remote query may) never fails [block].
 */
internal suspend fun <T> sampling(sample: suspend () -> Long?, report: (Long) -> Unit, block: suspend () -> T): T =
    coroutineScope {
        val sampler = launch {
            while (true) {
                delay(SAMPLE_MS.milliseconds)
                runCatching { sample() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrNull()?.let(report)
            }
        }
        try {
            block()
        } finally {
            sampler.cancel()
        }
    }

private const val SAMPLE_MS = 1_000L
