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
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toCheckStep
import io.ltirom.tooling.operations.ReleaseOps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.ide.lti.core.domain.pipeline.digestToken
import org.ide.lti.core.domain.pipeline.text.OtaManifestWriter
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.runToEnd
import org.ide.lti.core.model.workspace.CollisionPolicy
import org.ide.lti.core.model.workspace.PublishSettings
import org.ide.lti.core.model.workspace.Workspace
import java.util.Base64
import io.ltirom.tooling.adapters.cat.ExecuteCommand as CatCommand
import io.ltirom.tooling.adapters.find.ExecuteCommand as FindCommand
import io.ltirom.tooling.adapters.gh.ApiCommand as GhApiCommand
import io.ltirom.tooling.adapters.gh.AuthStatusCommand as GhAuthStatusCommand
import io.ltirom.tooling.adapters.gh.ReleaseCreateCommand as GhReleaseCreateCommand
import io.ltirom.tooling.adapters.gh.ReleaseUploadCommand as GhReleaseUploadCommand
import io.ltirom.tooling.adapters.gh.ReleaseViewCommand as GhReleaseViewCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.pgrep.ExecuteCommand as PgrepCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sha256sum.ExecuteCommand as Sha256sumCommand
import io.ltirom.tooling.adapters.split.ExecuteCommand as SplitCommand
import io.ltirom.tooling.adapters.stat.ExecuteCommand as StatCommand

/**
 * GitHub release publishing with `gh` in WSL (signed in with `gh auth login` there; no token is stored by the
 * app), after LtiRom's scripts/release/publish.sh: upload, verify the uploaded digests, then the OTA manifest.
 */
internal class GithubReleaseSteps(
    private val port: PipelineExecutionPort,
    private val ws: Workspace,
    private val settings: PublishSettings,
    private val release: ReleaseFiles,
    /** Bytes uploaded so far of the bytes this upload sends. */
    private val report: (Long, Long) -> Unit = { _, _ -> },
) {
    private val root = checkNotNull(ws.linuxPath) { "workspace ${ws.id} has no WSL folder" }
    private val repo = checkNotNull(settings.repository?.takeIf { it.isNotBlank() }) { "No release repository set." }
    val tag: String = settings.sourceTag?.takeIf { it.isNotBlank() } ?: release.zip.removeSuffix(".zip")

    /** The package and, when built next to it, the A/B OTA. */
    private val packages = listOfNotNull(release, release.ota)
    private val split = packages.any { it.split }
    private val partsDir = "$root/out/publish/parts"

    private val ReleaseFiles.split: Boolean get() = size > settings.partSizeBytes

    suspend fun run(stepId: String): String = when (stepId) {
        "check-auth" -> runTool(GhAuthStatusCommand()).let { "gh is signed in" }
        "prepare-assets" -> prepareAssets()
        "create-release" -> createRelease()
        "upload-assets" -> uploadAssets()
        "verify-remote" -> verifyRemote()
        "publish-manifest" -> publishManifest()
        else -> error("unknown step $stepId")
    }

    /** A package larger than the part size goes up as `<zip>.00`, `.01`, … (GitHub's asset limit is 2 GiB). */
    private suspend fun prepareAssets(): String {
        if (!split) return if (packages.size == 1) "one asset, ${release.size} bytes" else "${packages.size} assets"
        runTool(RmCommand(recursiveForce = true, endOfOptions = true, paths = listOf(partsDir)))
        runTool(MkdirCommand(parents = true, directories = listOf(partsDir)))
        packages.filter { it.split }.forEach {
            // Enough suffix digits for the part count (split stops at 100 with two).
            val count = (it.size + settings.partSizeBytes - 1) / settings.partSizeBytes
            val digits = maxOf(2, count.toString().length).toString()
            runTool(
                SplitCommand(
                    bytes = settings.partSizeBytes.toString(),
                    numericSuffixes = true,
                    suffixLength = digits,
                    inputFile = pathOf(it),
                    prefix = "$partsDir/${it.zip}.",
                ),
            )
        }
        // Counted here, not through assets(): that re-prepares parts that do not add up, which would loop.
        return "${packages.sumOf { if (it.split) partsOf(it).size else 1 }} assets"
    }

    private fun pathOf(p: ReleaseFiles) = "$root/out/package/${p.zip}"

    /** The files to upload; parts that no longer add up to their package (one gone or changed) are made again. */
    private suspend fun assets(): List<String> {
        if (split && packages.filter { it.split }.any { !partsIntact(it) }) prepareAssets()
        return packages.flatMap { p -> if (!p.split) listOf(pathOf(p)) else partsOf(p) }
    }

    /** Every part is there and, joined in order, they are byte for byte the package its manifest names. */
    private suspend fun partsIntact(p: ReleaseFiles): Boolean {
        val parts = partsOf(p)
        if (parts.size.toLong() != (p.size + settings.partSizeBytes - 1) / settings.partSizeBytes) return false
        val joined = port.runToEnd(ws, ReleaseOps.concatSha256(parts.map(::ToolPath)))
        return joined.exitCode == 0 && joined.stdout.digestToken() == p.sha256
    }

    /** `<zip>.<digits>` files, matched literally (a name like `rom[1].zip` is not a find pattern). */
    private suspend fun partsOf(p: ReleaseFiles): List<String> =
        port.runToEnd(ws, FindCommand(rootPath = partsDir, maxdepth = "1", entryType = "f")).stdout
            .lines().filter { path ->
                val name = path.substringAfterLast('/')
                val suffix = name.removePrefix("${p.zip}.")
                name.startsWith("${p.zip}.") && suffix.isNotEmpty() && suffix.all(Char::isDigit)
            }
            .sorted()

    private suspend fun createRelease(): String {
        if (port.runToEnd(ws, GhReleaseViewCommand(repo = repo, tag = tag)).exitCode == 0) return "release $tag exists"
        runTool(
            GhReleaseCreateCommand(
                notes = "LtiRom ${release.zip}",
                repo = repo,
                title = tag,
                tag = tag,
            ),
        )
        return "created release $tag in $repo"
    }

    /**
     * Uploads each asset, reporting the bytes `gh` has read of the ones this run sends (assets kept as they are do
     * not count, so the bar and speed measure real transfer). An asset already up with the local file's digest is
     * kept. The collision policy decides whether any differing or unfinished asset can be replaced, on retries too.
     */
    private suspend fun uploadAssets(): String {
        val remote = remoteAssets()
        val files = assets()
        // path -> clobber (replace the copy there); paths to keep are left out.
        val uploads = files.mapNotNull { path -> uploadMode(path, remote)?.let { path to it } }
        val sizes = uploads.associate { (path, _) ->
            path to runTool(StatCommand(format = "%s", endOfOptions = true, files = listOf(path))).trim().toLong()
        }
        val total = sizes.values.sum()
        var done = 0L
        report(done, total)
        for ((path, clobber) in uploads) {
            val size = sizes.getValue(path)
            val base = done
            sampling(sample = { readBy(path) }, report = { report(base + it.coerceAtMost(size), total) }) {
                runTool(GhReleaseUploadCommand(clobber = clobber, repo = repo, files = listOf(path), tag = tag))
            }
            done += size
            report(done, total)
        }
        return "uploaded ${uploads.size} of ${files.size} assets" +
            if (uploads.size < files.size) " (${files.size - uploads.size} already there)" else ""
    }

    /** Whether [path] is uploaded fresh (false), over the copy there (true), or kept as it is (null). */
    private suspend fun uploadMode(path: String, remote: Map<String, String>): Boolean? {
        val name = path.substringAfterLast('/')
        return when {
            name !in remote -> false

            // The same bytes are already there (an earlier upload of this file): nothing to upload or refuse.
            remote[name] == "sha256:" + runTool(
                Sha256sumCommand(endOfOptions = true, files = listOf(path)),
            ).digestToken() -> null

            settings.collisionPolicy == CollisionPolicy.FAIL ->
                error("$name is already in release $tag (collision policy: fail).")

            settings.collisionPolicy == CollisionPolicy.SKIP -> null

            else -> true
        }
    }

    /** Bytes the running `gh release upload` of [path] has read (`rchar` in /proc/<pid>/io), or null. */
    private suspend fun readBy(path: String): Long? {
        val root = checkNotNull(ws.linuxPath)
        val pid = port.execute(
            ws,
            PgrepCommand(newest = true, full = true, pattern = "release upload.*$tag $path")
                .toCheckStep(root).command,
        ).takeIf { it.exitCode == 0 }?.stdout?.trim()?.lines()?.firstOrNull() ?: return null
        val io = port.execute(ws, CatCommand(files = listOf("/proc/$pid/io")).toCheckStep(root).command)
        return io.stdout.lineSequence().firstOrNull { it.startsWith("rchar:") }
            ?.substringAfter(':')?.trim()?.toLongOrNull()
    }

    /** Every asset's digest on GitHub must be the local file's sha256. */
    private suspend fun verifyRemote(): String {
        val remote = remoteAssets()
        assets().forEach { path ->
            val name = path.substringAfterLast('/')
            val local = runTool(Sha256sumCommand(endOfOptions = true, files = listOf(path))).digestToken()
            val digest = checkNotNull(remote[name]) { "$name is not in release $tag." }
            check(digest == "sha256:$local") { "$name on GitHub has digest $digest, not sha256:$local." }
        }
        return "${remote.size} assets verified"
    }

    /** name -> digest (`sha256:…`) of the release's assets; [UNFINISHED] for one whose upload was cut off. */
    private suspend fun remoteAssets(): Map<String, String> {
        val out = runTool(GhReleaseViewCommand(json = "assets", repo = repo, tag = tag))
        return Json.parseToJsonElement(out).jsonObject.getValue("assets").jsonArray.associate {
            val a = it.jsonObject
            val uploaded = a["state"]?.jsonPrimitive?.content.let { it == null || it == "uploaded" }
            a.getValue("name").jsonPrimitive.content to
                (a["digest"]?.jsonPrimitive?.content?.takeIf { uploaded } ?: UNFINISHED)
        }
    }

    /**
     * Adds this release to the OTA manifest in the manifest repository, keeping the newest [retention] entries
     * for this device and every other device's entries. The write names the version it read, so a concurrent
     * change makes it fail rather than be lost.
     */
    private suspend fun publishManifest(): String {
        val manifestRepo = settings.manifestRepository?.takeIf { it.isNotBlank() }
            ?: return "skipped: no manifest repository set"
        check(!split) { "A package published in parts cannot be an OTA download; raise the part size." }
        val path = checkNotNull(settings.manifestPath?.takeIf { it.isNotBlank() }) { "No manifest path set." }
        val branch = settings.manifestBranch?.takeIf { it.isNotBlank() } ?: "main"
        // Each path segment and the ref are encoded: a '#' or '?' in them must not change the request.
        val endpoint = "repos/$manifestRepo/contents/" + path.split('/').joinToString("/", transform = ::encoded)
        val current = port.runToEnd(ws, GhApiCommand(endpoint = "$endpoint?ref=${encoded(branch)}"))
        val (existing, sha) = if (current.exitCode == 0) {
            val o = Json.parseToJsonElement(current.stdout).jsonObject
            val text = String(Base64.getMimeDecoder().decode(o.getValue("content").jsonPrimitive.content))
            text to o.getValue("sha").jsonPrimitive.content
        } else {
            null to null
        }
        val built = checkNotNull(port.readFile(ws, "out/manifest.json")) { "out/manifest.json is missing." }
        val merged = merge(existing, built)
        // Asked again (a re-check of a finished publish): an entry already there is not committed a second time.
        val unchanged = existing != null && Json.parseToJsonElement(existing) == Json.parseToJsonElement(merged)
        if (!unchanged) {
            val fields = buildList {
                add("message=OTA: ${release.zip}")
                add("content=" + Base64.getEncoder().encodeToString(merged.encodeToByteArray()))
                add("branch=$branch")
                if (sha != null) add("sha=$sha")
            }
            runTool(GhApiCommand(field = fields, method = "PUT", endpoint = endpoint))
        }
        val outcome = if (unchanged) "already lists this release" else "updated"
        return "manifest $manifestRepo/$path $outcome"
    }

    private fun merge(existing: String?, built: String): String {
        val entry = Json.parseToJsonElement(built).jsonObject.getValue("response").jsonArray.first().jsonObject
        val base = "https://github.com/$repo/releases/download/${OtaManifestWriter.urlSegment(tag)}"
        fun withUrl(o: JsonObject): JsonObject {
            val url = "$base/${OtaManifestWriter.urlSegment(o.getValue("filename").jsonPrimitive.content)}"
            return JsonObject(o + ("urls" to JsonArray(listOf(JsonPrimitive(url)))))
        }
        val ota = entry["ota"]?.jsonObject?.let(::withUrl)
        val newEntry = withUrl(entry).let { if (ota == null) it else JsonObject(it + ("ota" to ota)) }
        val device = entry["device"]?.jsonPrimitive?.content
        val old = existing?.let { Json.parseToJsonElement(it).jsonObject["response"]?.jsonArray }.orEmpty()
            .map { it.jsonObject }
        val (mine, others) = old.partition { it["device"]?.jsonPrimitive?.content == device }
        // Replaces this device's entry of that id; another device's is not this publish's to touch.
        val kept = (listOf(newEntry) + mine.filter { it["id"] != newEntry["id"] })
            .sortedByDescending { it["datetime"]?.jsonPrimitive?.longOrNull ?: 0L }
            .take(settings.retentionPerDevice.coerceAtLeast(1))
        return pretty.encodeToString(JsonObject.serializer(), JsonObject(mapOf("response" to JsonArray(others + kept))))
    }

    private fun encoded(segment: String) = OtaManifestWriter.urlSegment(segment)

    private suspend fun runTool(command: PureToolCommand<*>): String {
        val result = port.runToEnd(ws, command)
        val why = result.stderr.trim().ifEmpty { "exit ${result.exitCode}" }
        check(result.exitCode == 0) {
            "${command.toolId.logicalName} ${command.getArguments().take(2).joinToString(" ")} failed: $why"
        }
        return result.stdout
    }

    companion object {
        val STEPS = listOf(
            "verify-package" to "Check the package against its manifest",
            "check-auth" to "Check the GitHub sign-in (gh auth status)",
            "prepare-assets" to "Prepare the upload (split when larger than the part size)",
            "create-release" to "Create the GitHub release",
            "upload-assets" to "Upload the package (and the A/B OTA)",
            "verify-remote" to "Verify the uploaded digests",
            "publish-manifest" to "Update the OTA manifest",
        )
        private val pretty = Json { prettyPrint = true }
    }
}

private const val UNFINISHED = ""
