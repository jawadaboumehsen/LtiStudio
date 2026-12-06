/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.plugin

import kotlinx.serialization.Serializable

@Serializable
data class IndexEntry(
    val publisher: String,
    val id: String,
    val version: String,
    val sdkApiRange: String,
    val targetSummary: String,
    val packageUrl: String,
    val contentDigest: String,
    val signatureIdentity: String?,
    val revoked: Boolean = false,
    /** The sha256 of the file at [packageUrl], when the source lists it (a GitHub release asset's digest). */
    val fileSha256: String? = null,
    /** Human-readable package title from `manifest.json`, when published in an index document. */
    val displayName: String = "",
    /** Normalized target tags (`brand/android-ver/scope`) from the repository index. */
    val targets: List<String> = emptyList(),
    /** Declared `publisher:id` dependencies from `manifest.json`. */
    val dependencies: List<String> = emptyList(),
    /** Repository source URL this entry came from (populated client-side). */
    val sourceUrl: String = "",
)

@Serializable
data class MarketplaceIndexDocument(val schemaVersion: Int = 1, val entries: List<IndexEntry> = emptyList())

data class IndexSource(val label: String, val url: String)

object DefaultMarketplaceSources {
    const val LTI_ROM_MODS_URL: String = "https://github.com/jawadaboumehsen/LtiRomMods"
    val LTI_ROM_MODS: IndexSource = IndexSource(
        label = "LtiRomMods (Official)",
        url = LTI_ROM_MODS_URL,
    )
    val DEFAULTS: List<IndexSource> = listOf(LTI_ROM_MODS)
}

sealed interface IndexFetchResult {
    data class Fetched(val doc: MarketplaceIndexDocument, val observedAtEpochMs: Long) : IndexFetchResult
    data class Cached(val doc: MarketplaceIndexDocument, val observedAtEpochMs: Long) : IndexFetchResult
    data class Failed(val reason: IndexFailure) : IndexFetchResult
}

sealed interface IndexFailure {
    data object Unauthenticated : IndexFailure
    data object Offline : IndexFailure
    data class Malformed(val detail: String) : IndexFailure
    data class RateLimited(val retryAfterSeconds: Long?) : IndexFailure
    data object InsecureSource : IndexFailure
    data class ServerError(val code: Int) : IndexFailure
}

/**
 * A marketplace source: an index document over HTTPS, or a GitHub repository (`https://github.com/owner/repo`) whose
 * latest release (`marketplace-index.json` or `.lti-mod.zip` assets) or branch index provides its entries.
 */
interface MarketplaceIndexPort {
    suspend fun fetch(source: IndexSource, allowCache: Boolean): IndexFetchResult

    /** The source fetched last, so the marketplace opens on it again. */
    suspend fun lastSource(): IndexSource? = null

    /** Saved marketplace repositories (including built-in defaults when none were explicitly saved yet). */
    suspend fun savedSources(): List<IndexSource> = emptyList()

    /** Saves or updates a repository in the persistent source list. */
    suspend fun saveSource(source: IndexSource) {}

    /** Removes a repository from the persistent source list by its [url]. */
    suspend fun removeSource(url: String) {}
}
