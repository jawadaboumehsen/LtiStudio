/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.plugins

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.ide.lti.core.domain.plugin.IndexEntry
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.InstallPluginUseCase
import org.ide.lti.core.domain.plugin.InstallRequest
import org.ide.lti.core.domain.plugin.InstallState
import org.ide.lti.core.domain.plugin.InstalledPackage
import org.ide.lti.core.domain.plugin.MarketplaceIndexDocument
import org.ide.lti.core.domain.plugin.MarketplaceIndexPort
import org.ide.lti.core.domain.plugin.TrustDecision

internal suspend fun fetchAllSourcesAggregated(
    port: MarketplaceIndexPort,
    sources: List<IndexSource>,
    allowCache: Boolean,
): IndexFetchResult {
    val results = coroutineScope {
        sources.map { src -> async { port.fetch(src, allowCache) } }.awaitAll()
    }
    return aggregateFetchResults(results)
}

internal fun entriesFromFetchResult(result: IndexFetchResult): List<IndexEntry> = when (result) {
    is IndexFetchResult.Fetched -> result.doc.entries
    is IndexFetchResult.Cached -> result.doc.entries
    is IndexFetchResult.Failed -> emptyList()
}

internal fun aggregateFetchResults(results: List<IndexFetchResult>): IndexFetchResult {
    val entries = results.flatMap(::entriesFromFetchResult).distinctBy(::entrySelectionKey)
    val doc = MarketplaceIndexDocument(entries = entries)
    val cachedTimes = results.filterIsInstance<IndexFetchResult.Cached>().map { it.observedAtEpochMs }
    val fetchedTimes = results.filterIsInstance<IndexFetchResult.Fetched>().map { it.observedAtEpochMs }
    return when {
        fetchedTimes.isNotEmpty() && cachedTimes.isEmpty() -> IndexFetchResult.Fetched(doc, fetchedTimes.max())
        fetchedTimes.isNotEmpty() || cachedTimes.isNotEmpty() ->
            IndexFetchResult.Cached(doc, (fetchedTimes + cachedTimes).min())

        else -> results.filterIsInstance<IndexFetchResult.Failed>().firstOrNull()
            ?: IndexFetchResult.Failed(IndexFailure.Offline)
    }
}

internal suspend fun installMarketplaceEntry(
    useCase: InstallPluginUseCase,
    entry: IndexEntry,
    trust: TrustDecision,
    onState: (InstallState) -> Unit,
    onError: (String) -> Unit,
): InstalledPackage? {
    val request = InstallRequest(
        sourceLabel = entry.packageUrl,
        expectedDigest = entry.contentDigest.ifBlank { null },
        trust = trust,
        fileSha256 = entry.fileSha256,
        expectedKey = "${entry.publisher}:${entry.id}",
        expectedVersion = entry.version,
    )
    var installed: InstalledPackage? = null
    useCase(request).collect { state ->
        onState(state)
        when (state) {
            is InstallState.Installed -> installed = state.record
            is InstallState.Failed ->
                onError(state.report.errors.firstOrNull()?.message ?: "Installation failed")

            is InstallState.Cancelled ->
                onError("Could not download ${entry.id} ${entry.version}, or it is not the file the source lists")

            else -> Unit
        }
    }
    return installed
}

/** A source's name: the one given, else `owner/repo` for a GitHub repository, else the host. */
internal fun sourceLabel(given: String, url: String): String {
    if (given.isNotBlank() && given != "Custom") return given
    val path = url.substringAfter("://").split('/')
    val host = path.first().lowercase().removePrefix("www.")
    return if (host == "github.com" && path.size >= 3) "${path[1]}/${path[2].removeSuffix(".git")}" else host
}

internal fun normalizeSourceInputUrl(raw: String): String {
    val trimmed = raw.trim()
    val withScheme = if ("://" !in trimmed && !trimmed.contains(' ') && '.' in trimmed.substringBefore('/')) {
        "https://$trimmed"
    } else {
        trimmed
    }
    return canonicalRepoUrl(withScheme)
}

internal fun canonicalRepoUrl(raw: String): String {
    val trimmed = raw.trim()
    val parts = trimmed.substringAfter("://").trim('/').split('/').filter { it.isNotEmpty() }
    val scheme = trimmed.substringBefore("://", "")
    val host = parts.firstOrNull()?.lowercase()?.removePrefix("www.")
    return if (scheme.equals("https", ignoreCase = true) && host == "github.com" && parts.size == 3) {
        "https://github.com/${parts[1]}/${parts[2].removeSuffix(".git")}"
    } else {
        trimmed
    }
}
