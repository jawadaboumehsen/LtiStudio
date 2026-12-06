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

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.ide.lti.core.common.utils.atomicWrite
import org.ide.lti.core.common.utils.sha256
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.MarketplaceIndexDocument
import java.nio.file.Files
import java.nio.file.Path

internal class PluginIndexStore(
    private val cacheDir: Path,
    private val json: Json,
    private val defaultSources: List<IndexSource>,
) {
    @Serializable
    data class CachedIndexRecord(val observedAtEpochMs: Long, val document: MarketplaceIndexDocument)

    @Serializable
    private data class SavedSource(val label: String, val url: String)

    fun lastSource(): IndexSource? = try {
        json.decodeFromString(SavedSource.serializer(), Files.readString(cacheDir.resolve(SOURCE_FILE)))
            .let { IndexSource(it.label, it.url) }
    } catch (_: Exception) {
        null
    }

    fun savedSources(): List<IndexSource> {
        val listFile = cacheDir.resolve(SOURCES_FILE)
        val loaded = if (Files.isRegularFile(listFile)) {
            runCatching {
                json.decodeFromString(ListSerializer(SavedSource.serializer()), Files.readString(listFile))
                    .map { IndexSource(it.label, it.url) }
            }.getOrNull()
        } else {
            null
        }
        val legacy = lastSource()?.let { listOf(it) }.orEmpty()
        return loaded ?: (defaultSources + legacy).distinctBy { GithubSourceResolver.normalizeSourceUrl(it.url) }
    }

    fun saveSourceToList(source: IndexSource) {
        val canonical = GithubSourceResolver.normalizeSourceUrl(source.url)
        val normalized = IndexSource(source.label, canonical)
        val current = savedSources().filterNot { GithubSourceResolver.normalizeSourceUrl(it.url) == canonical }
        writeSourcesList(current + normalized)
    }

    fun removeSource(url: String) {
        val canonical = GithubSourceResolver.normalizeSourceUrl(url)
        val remaining = savedSources().filterNot { GithubSourceResolver.normalizeSourceUrl(it.url) == canonical }
        writeSourcesList(remaining)
        val last = lastSource()
        if (last != null && GithubSourceResolver.normalizeSourceUrl(last.url) == canonical) {
            runCatching { Files.deleteIfExists(cacheDir.resolve(SOURCE_FILE)) }
        }
    }

    fun saveLastSource(source: IndexSource) {
        try {
            Files.createDirectories(cacheDir)
            atomicWrite(
                cacheDir.resolve(SOURCE_FILE),
                json.encodeToString(SavedSource.serializer(), SavedSource(source.label, source.url)),
            )
        } catch (_: Exception) {
            // Remembering the source is a convenience; the fetch itself succeeded.
        }
    }

    fun cacheSuccess(sourceUrl: String, doc: MarketplaceIndexDocument, observedAt: Long) {
        try {
            Files.createDirectories(cacheDir)
            val record = CachedIndexRecord(observedAtEpochMs = observedAt, document = doc)
            atomicWrite(cacheFileFor(sourceUrl), json.encodeToString(CachedIndexRecord.serializer(), record))
        } catch (_: Exception) {
            // Caching failure must not fail the fetch result.
        }
    }

    fun readCached(sourceUrl: String): CachedIndexRecord? {
        val cacheFile = cacheFileFor(sourceUrl)
        if (!Files.exists(cacheFile) || !Files.isRegularFile(cacheFile)) return null
        return try {
            json.decodeFromString(CachedIndexRecord.serializer(), Files.readString(cacheFile))
        } catch (_: Exception) {
            null
        }
    }

    private fun writeSourcesList(sources: List<IndexSource>) {
        try {
            Files.createDirectories(cacheDir)
            val saved = sources.map { SavedSource(it.label, it.url) }
            val encoded = json.encodeToString(ListSerializer(SavedSource.serializer()), saved)
            atomicWrite(cacheDir.resolve(SOURCES_FILE), encoded)
        } catch (_: Exception) {
            // Source list persistence is best-effort.
        }
    }

    private fun cacheFileFor(sourceUrl: String): Path = cacheDir.resolve("${sha256(sourceUrl)}.json")

    private companion object {
        const val SOURCE_FILE = "source.json"
        const val SOURCES_FILE = "sources.json"
    }
}
