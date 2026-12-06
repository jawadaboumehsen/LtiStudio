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

import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.PluginPackagePolicy
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class PluginIndexAdapterTest {

    private lateinit var tempDir: Path

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("plugin-index-test-")
    }

    @AfterTest
    fun tearDown() {
        tempDir.toFile().deleteRecursively()
    }

    private class FakeHttpURLConnection(
        url: URL,
        private val responseCodeToReturn: Int = 200,
        private val responseBodyToReturn: String = "",
        private val responseBytesToReturn: ByteArray? = null,
        private val responseHeaders: Map<String, String> = emptyMap(),
        private val onConnect: (() -> Unit)? = null,
    ) : HttpURLConnection(url) {
        var disconnected: Boolean = false
        val capturedRequestHeaders: MutableMap<String, String> = mutableMapOf()

        override fun setRequestProperty(key: String, value: String) {
            capturedRequestHeaders[key] = value
        }

        override fun connect() {
            connected = true
            onConnect?.invoke()
        }

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int {
            onConnect?.invoke()
            return responseCodeToReturn
        }

        override fun getInputStream(): InputStream {
            if (responseBytesToReturn != null) {
                return ByteArrayInputStream(responseBytesToReturn)
            }
            return ByteArrayInputStream(responseBodyToReturn.toByteArray(Charsets.UTF_8))
        }

        override fun getHeaderField(name: String): String? = responseHeaders[name]

        override fun getContentLengthLong(): Long {
            if (responseBytesToReturn != null) return responseBytesToReturn.size.toLong()
            return responseBodyToReturn.toByteArray(Charsets.UTF_8).size.toLong()
        }
    }

    @Test
    fun testHttpAndUserInfoUrlsAreInsecureSourceWithoutConnecting() = runTest {
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                fail("Connection opener should not be called for insecure URL: $uri")
            },
        )

        // Plain HTTP
        val httpResult = adapter.fetch(IndexSource("repo", "http://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(httpResult)
        assertIs<IndexFailure.InsecureSource>(httpResult.reason)

        // HTTPS with userinfo credentials
        val userInfoResult = adapter.fetch(
            IndexSource("repo", "https://user:password@example.com/index.json"),
            allowCache = false,
        )
        assertIs<IndexFetchResult.Failed>(userInfoResult)
        assertIs<IndexFailure.InsecureSource>(userInfoResult.reason)
    }

    @Test
    fun testMalformedBadJson() = runTest {
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                FakeHttpURLConnection(
                    url = uri.toURL(),
                    responseCodeToReturn = 200,
                    responseBodyToReturn = "{ malformed json",
                )
            },
        )

        val result = adapter.fetch(IndexSource("repo", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(result)
        val reason = result.reason
        assertIs<IndexFailure.Malformed>(reason)
        assertTrue(reason.detail.contains("JSON", ignoreCase = true))
    }

    @Test
    fun testMalformedWrongSchemaVersion() = runTest {
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                FakeHttpURLConnection(
                    url = uri.toURL(),
                    responseCodeToReturn = 200,
                    responseBodyToReturn = """{"schemaVersion": 2, "entries": []}""",
                )
            },
        )

        val result = adapter.fetch(IndexSource("repo", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(result)
        val reason = result.reason
        assertIs<IndexFailure.Malformed>(reason)
        assertTrue(reason.detail.contains("schemaVersion", ignoreCase = true))
    }

    @Test
    fun testOversizeDocumentExceedsManifestMaxBytes() = runTest {
        val oversizeBytes = ByteArray(PluginPackagePolicy.MANIFEST_MAX_BYTES.toInt() + 10) { 0x20 }
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                FakeHttpURLConnection(
                    url = uri.toURL(),
                    responseCodeToReturn = 200,
                    responseBytesToReturn = oversizeBytes,
                )
            },
        )

        val result = adapter.fetch(IndexSource("repo", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(result)
        val reason = result.reason
        assertIs<IndexFailure.Malformed>(reason)
        assertTrue(reason.detail.contains("index exceeds", ignoreCase = true))
    }

    @Test
    fun testHttpStatusMappings() = runTest {
        fun adapterWithStatus(
            code: Int,
            headers: Map<String, String> = emptyMap(),
            body: String = "",
        ): PluginIndexAdapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                FakeHttpURLConnection(
                    url = uri.toURL(),
                    responseCodeToReturn = code,
                    responseHeaders = headers,
                    responseBodyToReturn = body,
                )
            },
        )

        // 401 & 403 -> Unauthenticated
        val r401 = adapterWithStatus(401).fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r401)
        assertIs<IndexFailure.Unauthenticated>(r401.reason)

        val r403 = adapterWithStatus(403).fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r403)
        assertIs<IndexFailure.Unauthenticated>(r403.reason)

        // 429 -> RateLimited with parsed Retry-After
        val r429WithHeader = adapterWithStatus(429, mapOf("Retry-After" to "120"))
            .fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r429WithHeader)
        val r429Reason = r429WithHeader.reason
        assertIs<IndexFailure.RateLimited>(r429Reason)
        assertEquals(120L, r429Reason.retryAfterSeconds)

        val r429WithoutHeader = adapterWithStatus(429)
            .fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r429WithoutHeader)
        val r429NoHeaderReason = r429WithoutHeader.reason
        assertIs<IndexFailure.RateLimited>(r429NoHeaderReason)
        assertNull(r429NoHeaderReason.retryAfterSeconds)

        // 5xx -> ServerError(code)
        val r500 = adapterWithStatus(500).fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r500)
        val r500Reason = r500.reason
        assertIs<IndexFailure.ServerError>(r500Reason)
        assertEquals(500, r500Reason.code)

        val r503 = adapterWithStatus(503).fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r503)
        val r503Reason = r503.reason
        assertIs<IndexFailure.ServerError>(r503Reason)
        assertEquals(503, r503Reason.code)

        // 404 -> Malformed
        val r404 = adapterWithStatus(404).fetch(IndexSource("r", "https://example.com/index.json"), allowCache = false)
        assertIs<IndexFetchResult.Failed>(r404)
        assertIs<IndexFailure.Malformed>(r404.reason)
    }

    @Test
    fun testConnectAndUnknownHostFailuresMapToOffline() = runTest {
        val unknownHostAdapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { throw UnknownHostException("No such host") },
        )
        val unknownHostResult = unknownHostAdapter.fetch(
            IndexSource("r", "https://unknown.host/index.json"),
            allowCache = false,
        )
        assertIs<IndexFetchResult.Failed>(unknownHostResult)
        assertIs<IndexFailure.Offline>(unknownHostResult.reason)

        val connectFailAdapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { throw ConnectException("Connection refused") },
        )
        val connectFailResult = connectFailAdapter.fetch(
            IndexSource("r", "https://refused.host/index.json"),
            allowCache = false,
        )
        assertIs<IndexFetchResult.Failed>(connectFailResult)
        assertIs<IndexFailure.Offline>(connectFailResult.reason)
    }

    private val releaseJson = """
        {"tag_name":"v1.3.0","assets":[
          {"name":"io.ltirom-adb-1.3.0.lti-mod.zip","browser_download_url":"https://github.com/o/r/releases/download/v1.3.0/io.ltirom-adb-1.3.0.lti-mod.zip","digest":"sha256:abc123"},
          {"name":"io.ltirom-nubia-gameassist-1.3.0.lti-mod.zip","browser_download_url":"https://github.com/o/r/releases/download/v1.3.0/n.zip"},
          {"name":"org.example-basic-mod-1.2.3-beta.1.lti-mod.zip","browser_download_url":"https://github.com/o/r/releases/download/v1.3.0/b.zip"},
          {"name":"notes.txt","browser_download_url":"https://github.com/o/r/releases/download/v1.3.0/notes.txt"}
        ]}
    """.trimIndent()

    @Test
    fun testAGithubRepositoryIsReadAsItsLatestReleasesPackages() = runTest {
        val opened = mutableListOf<String>()
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                opened += uri.toString()
                FakeHttpURLConnection(url = uri.toURL(), responseBodyToReturn = releaseJson)
            },
        )

        val result = adapter.fetch(IndexSource("o/r", "https://github.com/o/r"), allowCache = false)

        assertIs<IndexFetchResult.Fetched>(result)
        assertEquals(listOf("https://api.github.com/repos/o/r/releases/latest"), opened)
        val entries = result.doc.entries
        assertEquals(listOf("adb", "nubia-gameassist", "basic-mod"), entries.map { it.id })
        assertEquals(listOf("io.ltirom", "io.ltirom", "org.example"), entries.map { it.publisher })
        assertEquals(listOf("1.3.0", "1.3.0", "1.2.3-beta.1"), entries.map { it.version })
        // The asset's digest is the file's sha256; a release that lists none leaves it unchecked.
        assertEquals("abc123", entries[0].fileSha256)
        assertNull(entries[1].fileSha256)
    }

    @Test
    fun testANumericPreReleaseStaysInTheVersionAndADeeperGithubUrlIsFetchedAsGiven() = runTest {
        val json = """
            {"tag_name":"v1","assets":[
              {"name":"lti-demo-1.2.3-1.lti-mod.zip","browser_download_url":"https://github.com/o/r/releases/download/v1/d.zip"},
              {"name":"lti-mod-2-1.0.0.lti-mod.zip","browser_download_url":"https://github.com/o/r/releases/download/v1/m.zip"}
            ]}
        """.trimIndent()
        val opened = mutableListOf<String>()
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                opened += uri.toString()
                FakeHttpURLConnection(url = uri.toURL(), responseBodyToReturn = json)
            },
        )
        val result = adapter.fetch(IndexSource("o/r", "https://github.com/o/r"), allowCache = false)
        assertIs<IndexFetchResult.Fetched>(result)
        assertEquals(listOf("demo" to "1.2.3-1", "mod-2" to "1.0.0"), result.doc.entries.map { it.id to it.version })

        val pinned = "https://github.com/o/r/releases/download/v1/index.json"
        adapter.fetch(IndexSource("pinned", pinned), allowCache = false)
        assertEquals(pinned, opened.last())
    }

    @Test
    fun testTheLastGoodSourceIsRememberedAndAFailedOneIsNot() = runTest {
        var body = releaseJson
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri -> FakeHttpURLConnection(url = uri.toURL(), responseBodyToReturn = body) },
        )
        assertNull(adapter.lastSource())

        adapter.fetch(IndexSource("o/r", "https://github.com/o/r"), allowCache = false)
        assertEquals(IndexSource("o/r", "https://github.com/o/r"), PluginIndexAdapter(tempDir).lastSource())

        body = "not json"
        adapter.fetch(IndexSource("x/y", "https://github.com/x/y"), allowCache = false)
        assertEquals("o/r", adapter.lastSource()?.label)
    }

    @Test
    fun testCacheRoundTripReturnsCachedWithOriginalObservedAt() = runTest {
        var currentTime = 1000L
        var shouldFailNetwork = false
        var serverErrorCode: Int? = null

        val sampleJson = """
            {
                "schemaVersion": 1,
                "entries": [
                    {
                        "publisher": "org.example",
                        "id": "mod-a",
                        "version": "1.0.0",
                        "sdkApiRange": "1.0..2.0",
                        "targetSummary": "Test mod",
                        "packageUrl": "https://example.com/mod-a.zip",
                        "contentDigest": "abc123digest",
                        "signatureIdentity": null,
                        "revoked": false
                    }
                ]
            }
        """.trimIndent()

        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            timeProvider = { currentTime },
            connectionOpener = { uri ->
                if (shouldFailNetwork) {
                    throw UnknownHostException("Network offline")
                }
                val code = serverErrorCode
                if (code != null) {
                    FakeHttpURLConnection(url = uri.toURL(), responseCodeToReturn = code)
                } else {
                    FakeHttpURLConnection(
                        url = uri.toURL(),
                        responseCodeToReturn = 200,
                        responseBodyToReturn = sampleJson,
                    )
                }
            },
        )

        val source = IndexSource("primary", "https://example.com/repo/index.json")

        // 1. Initial successful fetch at epoch 1000
        val fetchResult = adapter.fetch(source, allowCache = false)
        assertIs<IndexFetchResult.Fetched>(fetchResult)
        assertEquals(1000L, fetchResult.observedAtEpochMs)
        assertEquals(1, fetchResult.doc.entries.size)
        assertEquals("mod-a", fetchResult.doc.entries[0].id)

        // 2. Advance clock to epoch 5000, simulate network going offline
        currentTime = 5000L
        shouldFailNetwork = true

        // 2a. Fetch with allowCache = true -> Cached with original observedAt (1000L, NOT 5000L)
        val cachedResult = adapter.fetch(source, allowCache = true)
        assertIs<IndexFetchResult.Cached>(cachedResult)
        assertEquals(1000L, cachedResult.observedAtEpochMs)
        assertEquals(1, cachedResult.doc.entries.size)
        assertEquals("mod-a", cachedResult.doc.entries[0].id)

        // 2b. Fetch with allowCache = false -> Failed(Offline)
        val noCacheResult = adapter.fetch(source, allowCache = false)
        assertIs<IndexFetchResult.Failed>(noCacheResult)
        assertIs<IndexFailure.Offline>(noCacheResult.reason)

        // 3. When server returns 500 error, even with allowCache = true, never return cached!
        shouldFailNetwork = false
        serverErrorCode = 500
        val serverErrorResult = adapter.fetch(source, allowCache = true)
        assertIs<IndexFetchResult.Failed>(serverErrorResult)
        val serverReason = serverErrorResult.reason
        assertIs<IndexFailure.ServerError>(serverReason)
        assertEquals(500, serverReason.code)
    }

    @Test
    fun testGithubReleaseWithMarketplaceIndexHydratesMetadataAndRelativeUrls() = runTest {
        val baseDownload = "https://github.com/o/mods/releases/download/mods-latest"
        val releaseWithIndex = """
            {
              "tag_name": "mods-latest",
              "assets": [
                {"name": "marketplace-index.json", "browser_download_url": "$baseDownload/marketplace-index.json"},
                {
                  "name": "io.ltirom-csc-hooks-1.0.0.lti-mod.zip",
                  "browser_download_url": "$baseDownload/io.ltirom-csc-hooks-1.0.0.lti-mod.zip",
                  "digest": "sha256:deadbeef"
                }
              ]
            }
        """.trimIndent()
        val indexDoc = """
            {
              "schemaVersion": 1,
              "entries": [
                {
                  "publisher": "io.ltirom",
                  "id": "csc-hooks",
                  "version": "1.0.0",
                  "displayName": "Samsung CSC Hooks",
                  "sdkApiRange": "1..1",
                  "targetSummary": "Samsung · General (essi) · Android 16",
                  "targets": ["samsung/android-16/essi"],
                  "dependencies": ["io.ltirom:samsung-hooks"],
                  "packageUrl": "io.ltirom-csc-hooks-1.0.0.lti-mod.zip",
                  "contentDigest": "",
                  "signatureIdentity": null,
                  "revoked": false
                }
              ]
            }
        """.trimIndent()
        val headersSeen = mutableListOf<Map<String, String>>()
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            connectionOpener = { uri ->
                val body = when (uri.toString()) {
                    "https://api.github.com/repos/o/mods/releases/latest" -> releaseWithIndex
                    "$baseDownload/marketplace-index.json" -> indexDoc
                    else -> ""
                }
                val code = if (body.isEmpty()) 404 else 200
                FakeHttpURLConnection(url = uri.toURL(), responseCodeToReturn = code, responseBodyToReturn = body)
                    .also { headersSeen += it.capturedRequestHeaders }
            },
        )

        val result = adapter.fetch(IndexSource("o/mods", "https://github.com/o/mods.git/"), allowCache = false)
        assertIs<IndexFetchResult.Fetched>(result)
        val entry = result.doc.entries.single()
        assertEquals("Samsung CSC Hooks", entry.displayName)
        assertEquals("Samsung · General (essi) · Android 16", entry.targetSummary)
        assertEquals(listOf("io.ltirom:samsung-hooks"), entry.dependencies)
        assertEquals("deadbeef", entry.fileSha256)
        assertEquals("$baseDownload/io.ltirom-csc-hooks-1.0.0.lti-mod.zip", entry.packageUrl)
        assertEquals("https://github.com/o/mods", entry.sourceUrl)
        assertEquals("LtiStudio", headersSeen.first()["User-Agent"])
        assertEquals("application/vnd.github+json", headersSeen.first()["Accept"])
    }

    @Test
    fun testGithubFallbackSupportsPrereleasesBranchIndexTagAndSavedSourceList() = runTest {
        val branchIndex = """
            {
              "schemaVersion": 1,
              "entries": [
                {
                  "publisher": "io.community",
                  "id": "tweak-a",
                  "version": "0.1.0",
                  "sdkApiRange": "1..1",
                  "targetSummary": "Generic",
                  "packageUrl": "zips/io.community-tweak-a-0.1.0.lti-mod.zip",
                  "contentDigest": "",
                  "signatureIdentity": null
                }
              ]
            }
        """.trimIndent()
        val defaultSrc = listOf(IndexSource("Off", "https://github.com/jawadaboumehsen/LtiRomMods"))
        val opened = mutableListOf<String>()
        val adapter = PluginIndexAdapter(
            cacheDir = tempDir,
            defaultSources = defaultSrc,
            connectionOpener = { uri ->
                opened += uri.toString()
                when (uri.toString()) {
                    "https://raw.githubusercontent.com/alice/repo/HEAD/marketplace-index.json",
                    "https://raw.githubusercontent.com/alice/repo/main/marketplace-index.json",
                    -> FakeHttpURLConnection(
                        url = uri.toURL(),
                        responseCodeToReturn = 200,
                        responseBodyToReturn = branchIndex,
                    )

                    "https://api.github.com/repos/alice/repo/releases?per_page=10" -> FakeHttpURLConnection(
                        url = uri.toURL(),
                        responseCodeToReturn = 200,
                        responseBodyToReturn = "[]",
                    )

                    else -> FakeHttpURLConnection(url = uri.toURL(), responseCodeToReturn = 404)
                }
            },
        )

        // Seeds default when empty
        assertEquals(1, adapter.savedSources().size)

        val fetched = adapter.fetch(IndexSource("alice/repo", "https://github.com/alice/repo"), allowCache = false)
        assertIs<IndexFetchResult.Fetched>(fetched)
        assertEquals(
            "https://raw.githubusercontent.com/alice/repo/HEAD/zips/io.community-tweak-a-0.1.0.lti-mod.zip",
            fetched.doc.entries.single().packageUrl,
        )
        assertEquals(2, adapter.savedSources().size)

        adapter.removeSource("https://github.com/jawadaboumehsen/LtiRomMods")
        assertEquals(listOf("https://github.com/alice/repo"), adapter.savedSources().map { it.url })
        assertEquals(
            listOf("https://github.com/alice/repo"),
            PluginIndexAdapter(tempDir, defaultSources = defaultSrc).savedSources().map { it.url },
        )

        val treeUrl = "https://github.com/alice/repo/tree/main"
        val treeFetch = adapter.fetch(IndexSource("branch", treeUrl), allowCache = false)
        assertIs<IndexFetchResult.Fetched>(treeFetch)
        assertTrue("https://raw.githubusercontent.com/alice/repo/main/marketplace-index.json" in opened)
    }
}
