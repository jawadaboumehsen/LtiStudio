/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.plugin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.ide.lti.core.domain.plugin.IndexEntry
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.MarketplaceIndexDocument
import java.net.URI

internal sealed interface GithubTarget {
    val owner: String
    val repo: String

    data class LatestOrIndex(override val owner: String, override val repo: String) : GithubTarget
    data class ReleaseTag(override val owner: String, override val repo: String, val tag: String) : GithubTarget
    data class BranchIndex(override val owner: String, override val repo: String, val branch: String) : GithubTarget
}

@Serializable
internal data class GithubRelease(
    @SerialName("tag_name") val tag: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList(),
)

@Serializable
internal data class GithubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
)

internal object GithubSourceResolver {
    private const val PACKAGE_SUFFIX = ".lti-mod.zip"
    private val ASSET_NAME = Regex("""^([^-]+)-(.+?)-(\d+\.\d+(?:\.\d+)*(?:-[0-9A-Za-z.]+)?(?:\+[0-9A-Za-z.]+)?)$""")
    private val INDEX_ASSET_NAMES = setOf("marketplace-index.json", "index.json")

    fun normalizeSourceUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull()
        val isGithub = uri?.host?.lowercase()?.removePrefix("www.") == "github.com"
        val parts = uri?.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
        return if (isGithub && parts.size == 2) {
            "https://github.com/${parts[0]}/${parts[1].removeSuffix(".git")}"
        } else if (isGithub) {
            trimmed.trimEnd('/')
        } else {
            trimmed
        }
    }

    fun classify(uri: URI): GithubTarget? {
        if (uri.host?.lowercase()?.removePrefix("www.") != "github.com") return null
        val parts = uri.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
        val target = when {
            parts.size == 2 -> GithubTarget.LatestOrIndex(parts[0], parts[1].removeSuffix(".git"))
            parts.size == 3 && parts[2] == "releases" ->
                GithubTarget.LatestOrIndex(parts[0], parts[1].removeSuffix(".git"))

            parts.size == 4 && parts[2] == "releases" && parts[3] == "latest" ->
                GithubTarget.LatestOrIndex(parts[0], parts[1].removeSuffix(".git"))

            parts.size >= 5 && parts[2] == "releases" && parts[3] == "tag" ->
                GithubTarget.ReleaseTag(parts[0], parts[1].removeSuffix(".git"), parts.drop(4).joinToString("/"))

            parts.size == 4 && parts[2] == "tree" ->
                GithubTarget.BranchIndex(parts[0], parts[1].removeSuffix(".git"), parts[3])

            else -> null
        }
        return target
    }

    fun releaseApiUri(owner: String, repo: String): URI =
        URI("https://api.github.com/repos/$owner/$repo/releases/latest")

    fun releasesListApiUri(owner: String, repo: String): URI =
        URI("https://api.github.com/repos/$owner/$repo/releases?per_page=10")

    fun releaseTagApiUri(owner: String, repo: String, tag: String): URI =
        URI("https://api.github.com/repos/$owner/$repo/releases/tags/$tag")

    fun branchIndexUris(owner: String, repo: String, branch: String): List<URI> = listOf(
        URI("https://raw.githubusercontent.com/$owner/$repo/$branch/marketplace-index.json"),
        URI("https://raw.githubusercontent.com/$owner/$repo/$branch/index.json"),
    )

    fun parseSingleRelease(text: String, json: Json): Result<GithubRelease> =
        runCatching { json.decodeFromString(GithubRelease.serializer(), text) }

    fun parseReleaseList(text: String, json: Json): GithubRelease? = runCatching {
        json.decodeFromString(ListSerializer(GithubRelease.serializer()), text)
            .firstOrNull { !it.draft }
    }.getOrNull()

    fun findIndexAsset(release: GithubRelease): GithubAsset? =
        release.assets.firstOrNull { it.name.lowercase() in INDEX_ASSET_NAMES && it.url.startsWith("https://") }

    fun releaseZipEntries(release: GithubRelease): List<IndexEntry> =
        release.assets.mapNotNull { asset -> assetEntry(asset, release.tag) }

    fun hydrateWithReleaseAssets(doc: MarketplaceIndexDocument, release: GithubRelease): MarketplaceIndexDocument {
        val byName = release.assets.associateBy { it.name }
        val updated = doc.entries.map { entry ->
            val assetName = entry.packageUrl.substringAfterLast('/')
            val matched = byName[assetName]
            if (matched == null) {
                entry
            } else {
                entry.copy(
                    packageUrl = matched.url.ifBlank { entry.packageUrl },
                    fileSha256 = entry.fileSha256 ?: matched.digest?.removePrefix("sha256:"),
                )
            }
        }
        return doc.copy(entries = updated)
    }

    fun resolvePackageUrls(doc: MarketplaceIndexDocument, baseUri: URI): Result<MarketplaceIndexDocument> {
        var failure: IndexFailure? = null
        val resolved = doc.entries.map { entry ->
            val url = entry.packageUrl.trim()
            if ("://" !in url && url.isNotEmpty()) {
                val target = runCatching { baseUri.resolve(url) }.getOrNull()
                when {
                    target == null -> failure = IndexFailure.Malformed("Invalid packageUrl: $url")
                    target.scheme?.lowercase() != "https" || !target.userInfo.isNullOrBlank() ->
                        failure = IndexFailure.InsecureSource
                }
                entry.copy(packageUrl = target?.toString().orEmpty())
            } else {
                entry
            }
        }
        return if (failure != null) {
            Result.failure(IllegalArgumentException(failure.toString()))
        } else {
            Result.success(doc.copy(entries = resolved))
        }
    }

    private fun assetEntry(asset: GithubAsset, tag: String): IndexEntry? {
        val base = asset.name.takeIf { it.endsWith(PACKAGE_SUFFIX) }?.removeSuffix(PACKAGE_SUFFIX)
        val match = base?.let { ASSET_NAME.matchEntire(it) }
        return match?.let {
            val (publisher, id, version) = it.destructured
            IndexEntry(
                publisher = publisher,
                id = id,
                version = version,
                sdkApiRange = "",
                targetSummary = "Release $tag",
                packageUrl = asset.url,
                contentDigest = "",
                signatureIdentity = null,
                fileSha256 = asset.digest?.removePrefix("sha256:"),
            )
        }
    }
}
