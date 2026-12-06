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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.MarketplaceIndexDocument
import org.ide.lti.core.domain.plugin.MarketplaceIndexPort
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Path

/**
 * Adapter that fetches and caches marketplace index documents over HTTPS. Supports:
 * - Direct HTTPS JSON index URLs (`marketplace-index.json`, `index.json`);
 * - GitHub repository URLs (`https://github.com/owner/repo`, `/releases`, `/releases/tag/<tag>`, `/tree/<branch>`),
 *   hydrating from a release's `marketplace-index.json` asset when present, falling back to `.lti-mod.zip` release
 *   assets (including prereleases) or a repository branch `marketplace-index.json` / `index.json`.
 */
@Suppress("ReturnCount")
class PluginIndexAdapter(
    cacheDir: Path,
    private val timeProvider: () -> Long = { System.currentTimeMillis() },
    connectionOpener: (URI) -> HttpURLConnection = { uri ->
        uri.toURL().openConnection() as HttpURLConnection
    },
    defaultSources: List<IndexSource> = emptyList(),
) : MarketplaceIndexPort {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        prettyPrint = false
    }

    private val store = PluginIndexStore(cacheDir = cacheDir, json = json, defaultSources = defaultSources)
    private val http = BoundedHttpsClient(connectionOpener)

    override suspend fun lastSource(): IndexSource? = withContext(Dispatchers.IO) { store.lastSource() }

    override suspend fun savedSources(): List<IndexSource> = withContext(Dispatchers.IO) { store.savedSources() }

    override suspend fun saveSource(source: IndexSource) {
        withContext(Dispatchers.IO) { store.saveSourceToList(source) }
    }

    override suspend fun removeSource(url: String) {
        withContext(Dispatchers.IO) { store.removeSource(url) }
    }

    override suspend fun fetch(source: IndexSource, allowCache: Boolean): IndexFetchResult =
        withContext(Dispatchers.IO) { fetchBlocking(source, allowCache) }

    private fun fetchBlocking(source: IndexSource, allowCache: Boolean): IndexFetchResult {
        val normalizedUrl = GithubSourceResolver.normalizeSourceUrl(source.url)
        val normalizedSource = source.copy(url = normalizedUrl)
        val uri = try {
            URI(normalizedUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return IndexFetchResult.Failed(IndexFailure.InsecureSource)
        }

        if (uri.scheme?.lowercase() != "https" || !uri.userInfo.isNullOrBlank()) {
            return IndexFetchResult.Failed(IndexFailure.InsecureSource)
        }

        val githubTarget = GithubSourceResolver.classify(uri)
        val stepResult = when (githubTarget) {
            null -> fetchIndexDocument(uri)
            else -> fetchGithubSource(githubTarget)
        }

        val result = when (stepResult) {
            is RemoteFetchResult.Success -> {
                val now = timeProvider()
                val annotated = stepResult.doc.copy(
                    entries = stepResult.doc.entries.map { entry ->
                        if (entry.sourceUrl.isBlank()) entry.copy(sourceUrl = normalizedUrl) else entry
                    },
                )
                store.cacheSuccess(normalizedUrl, annotated, now)
                IndexFetchResult.Fetched(annotated, now)
            }

            is RemoteFetchResult.Failure -> {
                val cached = if (stepResult.reason is IndexFailure.Offline && allowCache) {
                    store.readCached(normalizedUrl)
                } else {
                    null
                }
                if (cached != null) {
                    IndexFetchResult.Cached(cached.document, cached.observedAtEpochMs)
                } else {
                    IndexFetchResult.Failed(stepResult.reason)
                }
            }
        }
        if (result !is IndexFetchResult.Failed) {
            store.saveSourceToList(normalizedSource)
            store.saveLastSource(normalizedSource)
        }
        return result
    }

    private fun fetchGithubSource(target: GithubTarget): RemoteFetchResult = when (target) {
        is GithubTarget.BranchIndex -> fetchFirstIndex(
            GithubSourceResolver.branchIndexUris(target.owner, target.repo, target.branch),
        )

        is GithubTarget.ReleaseTag -> fetchRelease(
            GithubSourceResolver.releaseTagApiUri(target.owner, target.repo, target.tag),
        )

        is GithubTarget.LatestOrIndex -> fetchLatestOrFallback(target.owner, target.repo)
    }

    private fun fetchLatestOrFallback(owner: String, repo: String): RemoteFetchResult {
        val latestUri = GithubSourceResolver.releaseApiUri(owner, repo)
        return when (val latest = http.fetchText(latestUri)) {
            is HttpsTextResult.Ok -> resolveGithubRelease(latest.text)
            is HttpsTextResult.NotFound -> fetchFallbackReleaseOrBranchIndex(owner, repo, latest.failure)
            is HttpsTextResult.Failure -> RemoteFetchResult.Failure(latest.reason)
        }
    }

    private fun fetchFallbackReleaseOrBranchIndex(
        owner: String,
        repo: String,
        latestFailure: IndexFailure,
    ): RemoteFetchResult {
        val listRes = http.fetchText(GithubSourceResolver.releasesListApiUri(owner, repo))
        if (listRes is HttpsTextResult.Ok) {
            val firstRelease = GithubSourceResolver.parseReleaseList(listRes.text, json)
            if (firstRelease != null) return resolveReleaseObject(firstRelease)
        } else if (listRes is HttpsTextResult.Failure) {
            return RemoteFetchResult.Failure(listRes.reason)
        }
        val branchResult = fetchFirstIndex(GithubSourceResolver.branchIndexUris(owner, repo, "HEAD"))
        return if (branchResult is RemoteFetchResult.Success) branchResult else RemoteFetchResult.Failure(latestFailure)
    }

    private fun fetchRelease(apiUri: URI): RemoteFetchResult = when (val res = http.fetchText(apiUri)) {
        is HttpsTextResult.Ok -> resolveGithubRelease(res.text)
        is HttpsTextResult.NotFound -> RemoteFetchResult.Failure(res.failure)
        is HttpsTextResult.Failure -> RemoteFetchResult.Failure(res.reason)
    }

    private fun resolveGithubRelease(text: String): RemoteFetchResult {
        val release = GithubSourceResolver.parseSingleRelease(text, json).getOrElse { error ->
            return RemoteFetchResult.Failure(IndexFailure.Malformed("Not a GitHub release: ${error.message}"))
        }
        return resolveReleaseObject(release)
    }

    private fun resolveReleaseObject(release: GithubRelease): RemoteFetchResult {
        val indexAsset = GithubSourceResolver.findIndexAsset(release)
        if (indexAsset != null) {
            val assetUri = runCatching { URI(indexAsset.url) }.getOrNull()
            if (assetUri != null) {
                val fetched = fetchIndexDocument(assetUri)
                if (fetched is RemoteFetchResult.Success) {
                    val hydrated = GithubSourceResolver.hydrateWithReleaseAssets(fetched.doc, release)
                    return RemoteFetchResult.Success(hydrated)
                }
            }
        }
        val zipEntries = GithubSourceResolver.releaseZipEntries(release)
        return RemoteFetchResult.Success(MarketplaceIndexDocument(entries = zipEntries))
    }

    private fun fetchFirstIndex(uris: List<URI>): RemoteFetchResult {
        var lastFailure: IndexFailure = IndexFailure.Malformed("HTTP 404")
        for (uri in uris) {
            when (val res = http.fetchText(uri)) {
                is HttpsTextResult.Ok -> return parseIndex(res.text, uri)
                is HttpsTextResult.NotFound -> lastFailure = res.failure
                is HttpsTextResult.Failure -> return RemoteFetchResult.Failure(res.reason)
            }
        }
        return RemoteFetchResult.Failure(lastFailure)
    }

    private fun fetchIndexDocument(uri: URI): RemoteFetchResult = when (val res = http.fetchText(uri)) {
        is HttpsTextResult.Ok -> parseIndex(res.text, uri)
        is HttpsTextResult.NotFound -> RemoteFetchResult.Failure(res.failure)
        is HttpsTextResult.Failure -> RemoteFetchResult.Failure(res.reason)
    }

    private fun parseIndex(text: String, baseUri: URI): RemoteFetchResult {
        val doc = try {
            json.decodeFromString(MarketplaceIndexDocument.serializer(), text)
        } catch (e: Exception) {
            return RemoteFetchResult.Failure(IndexFailure.Malformed("Invalid JSON: ${e.message}"))
        }
        if (doc.schemaVersion != 1) {
            return RemoteFetchResult.Failure(IndexFailure.Malformed("Unsupported schemaVersion: ${doc.schemaVersion}"))
        }
        val resolved = GithubSourceResolver.resolvePackageUrls(doc, baseUri).getOrElse { error ->
            val msg = error.message.orEmpty()
            val failure = if ("InsecureSource" in msg) IndexFailure.InsecureSource else IndexFailure.Malformed(msg)
            return RemoteFetchResult.Failure(failure)
        }
        return RemoteFetchResult.Success(resolved)
    }

    private sealed interface RemoteFetchResult {
        data class Success(val doc: MarketplaceIndexDocument) : RemoteFetchResult
        data class Failure(val reason: IndexFailure) : RemoteFetchResult
    }
}
