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
import io.ltirom.tooling.operations.ToolStoreOutputSpec
import io.ltirom.tooling.operations.ToolStoreRawVersion
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import org.ide.lti.core.domain.setup.RecipeConfig
import org.ide.lti.core.domain.setup.ToolGroup
import org.ide.lti.core.domain.setup.ToolGroupCatalog
import org.ide.lti.core.domain.setup.ToolGroupId
import org.ide.lti.core.domain.setup.ToolOutput
import org.ide.lti.core.domain.setup.ToolOutputKind
import org.ide.lti.core.domain.setup.ToolProbe
import org.ide.lti.core.domain.setup.ToolSource
import org.ide.lti.core.domain.tools.InstalledOutput
import org.ide.lti.core.domain.tools.InstalledVersion
import org.ide.lti.core.domain.tools.RecipeSummary
import org.ide.lti.core.domain.tools.ResolvedSource
import org.ide.lti.core.domain.tools.ToolError
import org.ide.lti.core.model.setup.ToolRef

@Suppress("TooManyFunctions")
object KotlinStoreLayout {
    private val SANITIZE_REGEX = Regex("""[^a-zA-Z0-9._-]+""")
    private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val RESERVED_NAMES = setOf(".", "..", "current", "previous")

    fun sanitizeId(raw: String): String {
        var sanitized = raw.replace(SANITIZE_REGEX, "_").trim('_', '.')
        while (sanitized.contains("..")) {
            sanitized = sanitized.replace("..", "_")
        }
        return when {
            sanitized.isBlank() || sanitized == "." || sanitized == ".." -> "ver"
            sanitized == "current" || sanitized == "previous" -> "${sanitized}_ver"
            else -> sanitized
        }
    }

    fun validateVersionId(versionId: String) {
        if (versionId.isBlank() ||
            versionId in RESERVED_NAMES ||
            versionId.contains("..") ||
            !VALID_ID_REGEX.matches(versionId)
        ) {
            val err = ToolError.UnsupportedLayout(listOf("Invalid or reserved version ID: $versionId"))
            throw ToolErrorException(err)
        }
    }

    fun validateGroupId(group: ToolGroupId) {
        if (group.value.isBlank() ||
            group.value in RESERVED_NAMES ||
            group.value.contains("..") ||
            !VALID_ID_REGEX.matches(group.value)
        ) {
            val err = ToolError.UnsupportedLayout(listOf("Invalid group ID: ${group.value}"))
            throw ToolErrorException(err)
        }
    }

    fun validateOpId(opId: String) {
        if (opId.isBlank() ||
            opId in RESERVED_NAMES ||
            opId.contains("..") ||
            !VALID_ID_REGEX.matches(opId)
        ) {
            val err = ToolError.UnsupportedLayout(listOf("Invalid op ID: $opId"))
            throw ToolErrorException(err)
        }
    }

    fun validateRelativePath(path: String) {
        if (path.isBlank() || path.startsWith("/") || path.startsWith("\\") || path.contains("..")) {
            val err = ToolError.UnsupportedLayout(listOf("Invalid or escaping relative path: $path"))
            throw ToolErrorException(err)
        }
    }

    fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    fun computeVersionId(source: ResolvedSource, @Suppress("UnusedParameter") label: String = ""): String =
        when (source) {
            is ResolvedSource.Git -> {
                when (val ref = source.ref) {
                    is ToolRef.Tag -> sanitizeId(ref.name)

                    is ToolRef.Branch -> {
                        val shortCommit = source.commit.take(7)
                        sanitizeId("${ref.name}-$shortCommit")
                    }

                    is ToolRef.Commit -> sanitizeId(source.commit.take(7))

                    is ToolRef.ReleaseVersion -> sanitizeId(ref.version)
                }
            }

            is ResolvedSource.Release -> sanitizeId(source.version)
        }

    fun ResolvedSource.toData(): SourceData = when (this) {
        is ResolvedSource.Git -> {
            val refPayload =
                when (val r = ref) {
                    is ToolRef.Tag -> RefPayload("tag", r.name)
                    is ToolRef.Branch -> RefPayload("branch", r.name)
                    is ToolRef.Commit -> RefPayload("commit", r.sha)
                    is ToolRef.ReleaseVersion -> RefPayload("release", r.version)
                }
            SourceData(
                kind = "git",
                repo = repoUrl,
                commit = commit,
                submodules = submodules,
                ref = refPayload,
            )
        }

        is ResolvedSource.Release ->
            SourceData(
                kind = "release",
                version = version,
                url = url,
                sha256 = sha256,
                member = member,
            )
    }

    /**
     * A short name part for the code a version was built from, derived from the same facts [matches] compares
     * (repository, commit, submodules - not the ref name). Two forks at one commit get different parts; the same
     * source always gets the same one.
     */
    fun disambiguator(source: ResolvedSource): String {
        val data = source.toData()
        val identity =
            listOf(
                data.kind,
                data.repo,
                data.commit,
                data.submodules.toSortedMap().entries.joinToString(","),
                data.version,
                data.url,
                data.sha256,
                data.member,
            ).joinToString("\u0000") { it.orEmpty() }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        val short = (data.commit ?: data.sha256).orEmpty().take(SHORT_ID_LENGTH)
        return short + "-" + digest.take(DIGEST_BYTES).joinToString("") { "%02x".format(it) }
    }

    private const val SHORT_ID_LENGTH = 7
    private const val DIGEST_BYTES = 4

    fun SourceData.matches(other: SourceData): Boolean {
        if (kind != other.kind) return false
        return when (kind) {
            "git" ->
                repo == other.repo && commit == other.commit && submodules == other.submodules &&
                    (ref == null || other.ref == null || ref == other.ref)

            "release" ->
                version == other.version && url == other.url && sha256 == other.sha256 &&
                    member == other.member

            else -> this == other
        }
    }

    fun VersionData.toDomain(groupId: ToolGroupId, catGroup: ToolGroup? = null): InstalledVersion {
        val src: ResolvedSource =
            if (source.kind == "release") {
                ResolvedSource.Release(
                    version = source.version.orEmpty(),
                    url = source.url.orEmpty(),
                    sha256 = source.sha256.orEmpty(),
                    member = source.member.orEmpty(),
                )
            } else {
                val catGit = catGroup?.source as? ToolSource.Git
                val ref =
                    when {
                        source.ref != null ->
                            when (source.ref.type) {
                                "tag" -> ToolRef.Tag(source.ref.name)
                                "branch" -> ToolRef.Branch(source.ref.name)
                                "commit" -> ToolRef.Commit(source.ref.name)
                                else -> ToolRef.Commit(source.commit.orEmpty())
                            }

                        catGit != null && catGit.pinnedCommit == source.commit -> catGit.pinnedRef

                        label.isNotBlank() && id == sanitizeId(label) -> ToolRef.Tag(label)

                        label.isNotBlank() && label.contains("-") -> ToolRef.Branch(label.substringBeforeLast("-"))

                        id.contains("-") -> ToolRef.Branch(id.substringBeforeLast("-"))

                        else -> ToolRef.Commit(source.commit.orEmpty())
                    }
                ResolvedSource.Git(
                    repoUrl = source.repo.orEmpty(),
                    ref = ref,
                    commit = source.commit.orEmpty(),
                    submodules = source.submodules,
                )
            }
        return InstalledVersion(
            group = groupId,
            id = id,
            label = label,
            source = src,
            recipe = RecipeSummary(recipe.type, recipe.revision),
            outputs = outputs.map { InstalledOutput(it.file, it.size, it.mode) },
            builtAt = builtAt,
            intact = intact,
        )
    }

    fun RecipeConfig.typeName(): String = when (this) {
        is RecipeConfig.AndroidTools -> "android_tools"
        is RecipeConfig.CMake -> "cmake"
        is RecipeConfig.Autotools -> "autotools"
        is RecipeConfig.GradleJar -> "gradle_jar"
        is RecipeConfig.ScriptCopy -> "script_copy"
        is RecipeConfig.Release -> "release"
        is RecipeConfig.AospCMake -> "aosp_cmake"
    }

    /**
     * Where the mirror of [repoUrl] lives. One folder per repository: a fork shares its upstream's history, and
     * in one shared mirror a tag or commit that exists only upstream would resolve in the fork too.
     */
    fun mirrorPath(base: String, group: String, repoUrl: String): String = "$base/src/$group-${repoIdentity(repoUrl)}"

    /** Submodule clones are cached per repository too: a fork may point its submodules somewhere else. */
    fun submoduleCachePath(base: String, group: String, repoUrl: String): String =
        "${mirrorPath(base, group, repoUrl)}-modules"

    private fun repoIdentity(repoUrl: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(repoUrl.trim().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(REPO_IDENTITY_CHARS)

    private const val REPO_IDENTITY_CHARS = 12

    suspend fun parseGroupInstalledVersions(
        groupDir: String,
        lines: List<String>,
        groupId: ToolGroupId,
        catalog: ToolGroupCatalog,
        json: Json,
        exec: suspend (PureToolOperation<Boolean>) -> Result<Boolean>,
        probeVersion: String? = null,
    ): List<InstalledVersion> = verifyInstalledVersions(
        groupDir = groupDir,
        blocks = extractRawVersionBlocks(lines).map { (verId, rawJson) -> ToolStoreRawVersion(verId, rawJson) },
        groupId = groupId,
        catalog = catalog,
        json = json,
        exec = exec,
        probeVersion = probeVersion,
    )

    suspend fun verifyInstalledVersions(
        groupDir: String,
        blocks: List<ToolStoreRawVersion>,
        groupId: ToolGroupId,
        catalog: ToolGroupCatalog,
        json: Json,
        exec: suspend (PureToolOperation<Boolean>) -> Result<Boolean>,
        probeVersion: String? = null,
    ): List<InstalledVersion> {
        val catGroup = catalog.group(groupId)
        val installedList = mutableListOf<InstalledVersion>()
        for ((verId, jsonStr) in blocks) {
            val vData =
                try {
                    json.decodeFromString<VersionData>(jsonStr)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
            if (vData != null) {
                val intact = verifyVersionIntact(groupDir, verId, vData, catGroup, exec, probe = verId == probeVersion)
                installedList.add(vData.toDomain(groupId, catGroup).copy(id = verId, intact = intact))
            }
        }
        return installedList
    }

    private fun extractRawVersionBlocks(lines: List<String>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx]
            if (line.startsWith("VER_START=")) {
                val verId = line.substringAfter("VER_START=").trim()
                idx++
                if (verId == "current" || verId == "previous") continue
                val jsonSb = StringBuilder()
                while (idx < lines.size && lines[idx] != "VER_END") {
                    jsonSb.appendLine(lines[idx])
                    idx++
                }
                result.add(verId to jsonSb.toString().trim())
            }
            idx++
        }
        return result
    }

    private suspend fun verifyVersionIntact(
        groupDir: String,
        verId: String,
        vData: VersionData,
        catGroup: ToolGroup?,
        exec: suspend (PureToolOperation<Boolean>) -> Result<Boolean>,
        probe: Boolean,
    ): Boolean {
        val outputs =
            catGroup?.outputs ?: vData.outputs.map {
                val kind = if (it.mode == "exec") ToolOutputKind.NATIVE else ToolOutputKind.JAR
                ToolOutput(it.file, it.file, kind, ToolProbe(emptyList()))
            }
        // Probes run only for the version in use (and, before a switch, the one about to be): every installed
        // version would multiply the cost of each status check by the number of folders kept.
        val supportFiles = catGroup?.allSupportFiles().orEmpty()
        val checkOp = ToolStore.check(
            versionDir = ToolPath("$groupDir/$verId"),
            outputs = outputs.map { it.toSpec() },
            supportFiles = supportFiles,
            probe = probe && catGroup != null,
        )
        // A version is broken only when the check fails twice: one slow probe on a busy machine, or one lost
        // connection, must not mark a working tool for repair (and block every build until the next check).
        return exec(checkOp).getOrDefault(false) || exec(checkOp).getOrDefault(false)
    }
}

/** Support files named by the group itself and by any of its outputs, each once. */
internal fun ToolGroup.allSupportFiles(): List<String> = (supportFiles + outputs.flatMap { it.supportFiles }).distinct()

internal fun ToolOutput.toSpec(): ToolStoreOutputSpec = ToolStoreOutputSpec(
    toolId = toolId,
    file = file,
    isJar = kind == ToolOutputKind.JAR,
    probeArgs = probe.args,
    acceptedExitCodes = probe.acceptedExitCodes,
    probeSignature = probe.signature,
)
