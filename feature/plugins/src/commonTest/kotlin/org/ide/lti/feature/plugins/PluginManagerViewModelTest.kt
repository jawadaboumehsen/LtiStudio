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

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.domain.plugin.AuthorProject
import org.ide.lti.core.domain.plugin.AuthorProjectTrustPort
import org.ide.lti.core.domain.plugin.AuthorProjectTrustUseCase
import org.ide.lti.core.domain.plugin.AuthorTaskResult
import org.ide.lti.core.domain.plugin.IndexEntry
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.IndexFetchResult
import org.ide.lti.core.domain.plugin.IndexSource
import org.ide.lti.core.domain.plugin.InstallPluginUseCase
import org.ide.lti.core.domain.plugin.InstalledRecord
import org.ide.lti.core.domain.plugin.MarketplaceIndexDocument
import org.ide.lti.core.domain.plugin.MarketplaceIndexPort
import org.ide.lti.core.domain.plugin.PackageIdentity
import org.ide.lti.core.domain.plugin.PackageInspection
import org.ide.lti.core.domain.plugin.PluginInstallPort
import org.ide.lti.core.domain.plugin.PluginLifecycleUseCase
import org.ide.lti.core.domain.plugin.TrustApproval
import org.ide.lti.core.domain.plugin.TrustCheck
import org.ide.lti.core.domain.plugin.TrustDecision
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PluginManagerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeInstallPort: FakePluginInstallPort
    private lateinit var fakeMarketplacePort: FakeMarketplaceIndexPort
    private lateinit var fakeAuthorPort: FakeAuthorProjectTrustPort
    private lateinit var viewModel: PluginManagerViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeInstallPort = FakePluginInstallPort()
        fakeMarketplacePort = FakeMarketplaceIndexPort()
        fakeAuthorPort = FakeAuthorProjectTrustPort()

        val installUseCase = InstallPluginUseCase(fakeInstallPort)
        val lifecycleUseCase = PluginLifecycleUseCase(fakeInstallPort)
        val authorUseCase = AuthorProjectTrustUseCase(fakeAuthorPort)

        viewModel = PluginManagerViewModel(
            installPluginUseCase = installUseCase,
            pluginLifecycleUseCase = lifecycleUseCase,
            authorProjectTrustUseCase = authorUseCase,
            marketplaceIndexPort = fakeMarketplacePort,
            pluginInstallPort = fakeInstallPort,
            initialDestination = "installed",
            initialWorkspaceId = "ws-test",
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialDestinationAndWorkspaceArePreserved() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(PluginDestination.INSTALLED, state.destination)
        assertEquals("ws-test", state.activeWorkspaceId)
    }

    @Test
    fun selectDestinationUpdatesState() = runTest(testDispatcher) {
        viewModel.selectDestination(PluginDestination.MARKETPLACE)
        assertEquals(PluginDestination.MARKETPLACE, viewModel.uiState.value.destination)

        viewModel.selectDestination(PluginDestination.IMPORT)
        assertEquals(PluginDestination.IMPORT, viewModel.uiState.value.destination)

        viewModel.selectDestination(PluginDestination.AUTHOR_TOOLS)
        assertEquals(PluginDestination.AUTHOR_TOOLS, viewModel.uiState.value.destination)
    }

    @Test
    fun legacyShellScriptImportRoutesToUnsupportedFormatPanel() = runTest(testDispatcher) {
        viewModel.inspectImportPath("C:/legacy/customize.sh")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isLegacyUnsupportedFormat)
        assertEquals("customize.sh", state.legacyFormatName)
        assertEquals(0, fakeInstallPort.quarantinedCalls.size)
    }

    @Test
    fun marketplaceConfigRejectsInsecureHttpUrl() = runTest(testDispatcher) {
        viewModel.configureMarketplaceSource("Insecure", "http://insecure.example.com/index.json")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        val failed = assertIs<IndexFetchResult.Failed>(state.marketplaceFetchResult)
        assertEquals(IndexFailure.InsecureSource, failed.reason)
    }

    @Test
    fun marketplaceOfflineModePreservesObservedAtAge() = runTest(testDispatcher) {
        val observedAt = 1700000000000L
        fakeMarketplacePort.stubbedResult = IndexFetchResult.Cached(
            doc = MarketplaceIndexDocument(
                entries = listOf(
                    IndexEntry(
                        publisher = "org.ide.lti",
                        id = "offline-mod",
                        version = "2.0.0",
                        sdkApiRange = "1.0..2.0",
                        targetSummary = "Summary",
                        packageUrl = "https://example.com/pkg.lti-mod.zip",
                        contentDigest = "digest-offline",
                        signatureIdentity = "LtiDev",
                    ),
                ),
            ),
            observedAtEpochMs = observedAt,
        )

        viewModel.configureMarketplaceSource("Repo", "https://example.com/index.json")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        val cached = assertIs<IndexFetchResult.Cached>(state.marketplaceFetchResult)
        assertEquals(observedAt, cached.observedAtEpochMs)
        assertEquals(1, state.marketplaceEntries.size)
    }

    @Test
    fun authorProjectTrustCheckAndTaskExecution() = runTest(testDispatcher) {
        val path = "C:/projects/test-mod"
        viewModel.checkAuthorProject(path)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(TrustCheck.NotApproved, viewModel.uiState.value.authorTrustCheck)

        viewModel.approveAuthorProject()
        testDispatcher.scheduler.advanceUntilIdle()
        assertIs<TrustCheck.Approved>(viewModel.uiState.value.authorTrustCheck)

        val selected = viewModel.uiState.value.authorSelectedTask
        viewModel.runAuthorTask("testMod")
        // Another task cannot be picked while this one runs: its result would show under the wrong task.
        viewModel.selectAuthorTask("packageMod")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(selected, viewModel.uiState.value.authorSelectedTask)
        assertIs<AuthorTaskResult.Success>(viewModel.uiState.value.authorTaskResult)
    }

    @Test
    fun anOlderInventoryCannotReplaceANewerRefresh() = runTest(testDispatcher) {
        val previousRead = CompletableDeferred<Unit>()
        val old = InstalledRecord(
            PackageIdentity("test.pub", "test-pkg", "1.0.0", "digest-test"),
            org.ide.lti.core.domain.plugin.TrustDecision.TRUSTED_SIGNATURE,
            emptyList(),
            revoked = false,
            archived = false,
            dependencies = emptyList(),
            conflicts = emptyList(),
        )
        fakeInstallPort.records += old
        fakeInstallPort.pauseInstalled = previousRead
        testDispatcher.scheduler.runCurrent()

        fakeInstallPort.records.clear()
        viewModel.refreshInstalled()
        testDispatcher.scheduler.runCurrent()
        assertEquals(emptyList(), viewModel.uiState.value.installedPackages)

        previousRead.complete(Unit)
        testDispatcher.scheduler.runCurrent()
        assertEquals(emptyList(), viewModel.uiState.value.installedPackages)
    }

    @Test
    fun multipleRepositoriesMergeAndSwitchCleanly() = runTest(testDispatcher) {
        val modA = IndexEntry(
            publisher = "io.ltirom",
            id = "mod-a",
            version = "1.0.0",
            sdkApiRange = "1..1",
            targetSummary = "Samsung Android 16",
            packageUrl = "https://github.com/a/r/releases/download/v1/io.ltirom-mod-a-1.0.0.lti-mod.zip",
            contentDigest = "",
            signatureIdentity = null,
            sourceUrl = "https://github.com/a/r",
        )
        val modB = IndexEntry(
            publisher = "com.custom",
            id = "mod-b",
            version = "2.0.0",
            sdkApiRange = "1..1",
            targetSummary = "Device p3s",
            packageUrl = "https://github.com/b/r/releases/download/v2/com.custom-mod-b-2.0.0.lti-mod.zip",
            contentDigest = "",
            signatureIdentity = null,
            sourceUrl = "https://github.com/b/r",
        )
        fakeMarketplacePort.perSourceResults["https://github.com/a/r"] = IndexFetchResult.Fetched(
            MarketplaceIndexDocument(entries = listOf(modA)),
            10L,
        )
        fakeMarketplacePort.perSourceResults["https://github.com/b/r"] = IndexFetchResult.Fetched(
            MarketplaceIndexDocument(entries = listOf(modB)),
            20L,
        )

        viewModel.configureMarketplaceSource("", "https://github.com/a/r")
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.configureMarketplaceSource("", "https://github.com/b/r")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.savedMarketplaceSources.size)
        assertEquals(listOf("mod-b"), viewModel.uiState.value.marketplaceEntries.map { it.id })

        viewModel.selectMarketplaceSource(null)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showAllMarketplaceSources)
        assertEquals(listOf("mod-a", "mod-b"), viewModel.uiState.value.marketplaceEntries.map { it.id })

        viewModel.removeMarketplaceSource("https://github.com/b/r")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("https://github.com/a/r"), viewModel.uiState.value.savedMarketplaceSources.map { it.url })
    }

    @Test
    fun marketplaceInstallInstallsMissingDependenciesFirst() = runTest(testDispatcher) {
        val hookEntry = IndexEntry(
            publisher = "io.ltirom",
            id = "samsung-a16-samsung-hooks",
            version = "1.0.0",
            sdkApiRange = "1..1",
            targetSummary = "Samsung · General · Android 16",
            packageUrl = "https://example.com/hooks.lti-mod.zip",
            contentDigest = "",
            signatureIdentity = null,
        )
        val cscEntry = IndexEntry(
            publisher = "io.ltirom",
            id = "samsung-a16-csc-hooks",
            version = "1.0.0",
            sdkApiRange = "1..1",
            targetSummary = "Samsung · General · Android 16",
            packageUrl = "https://example.com/csc.lti-mod.zip",
            contentDigest = "",
            signatureIdentity = null,
            dependencies = listOf("io.ltirom:samsung-a16-samsung-hooks"),
        )
        fakeMarketplacePort.stubbedResult = IndexFetchResult.Fetched(
            MarketplaceIndexDocument(entries = listOf(hookEntry, cscEntry)),
            100L,
        )
        fakeInstallPort.identityBySource["https://example.com/hooks.lti-mod.zip"] =
            PackageIdentity("io.ltirom", "samsung-a16-samsung-hooks", "1.0.0", "d1")
        fakeInstallPort.identityBySource["https://example.com/csc.lti-mod.zip"] =
            PackageIdentity("io.ltirom", "samsung-a16-csc-hooks", "1.0.0", "d2")

        viewModel.configureMarketplaceSource("mods", "https://example.com/index.json")
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.startInstallFromMarketplace(cscEntry, TrustDecision.TRUSTED_UNVERIFIED)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(
            listOf("https://example.com/hooks.lti-mod.zip", "https://example.com/csc.lti-mod.zip"),
            fakeInstallPort.downloadedUrls,
        )
    }

    private class FakePluginInstallPort : PluginInstallPort {
        val records = mutableListOf<InstalledRecord>()
        val quarantinedCalls = mutableListOf<String>()
        val downloadedUrls = mutableListOf<String>()
        val identityBySource = mutableMapOf<String, PackageIdentity>()
        private val inspectedPathIdentity = mutableMapOf<Path, PackageIdentity>()

        override suspend fun quarantine(sourceLabel: String): Path? {
            quarantinedCalls.add(sourceLabel)
            return Path.of(sourceLabel)
        }

        override suspend fun download(url: String, fileSha256: String?): Path? {
            downloadedUrls.add(url)
            val path = Path.of("download-${downloadedUrls.size}.lti-mod.zip")
            identityBySource[url]?.let { inspectedPathIdentity[path] = it }
            return path
        }

        override suspend fun inspect(quarantined: Path): PackageInspection = PackageInspection(
            identity = inspectedPathIdentity[quarantined]
                ?: PackageIdentity("test.pub", "test-pkg", "1.0.0", "digest-test"),
            hasSignature = true,
            report = ValidationReport(),
        )

        override suspend fun promote(quarantined: Path, identity: PackageIdentity): Boolean = true

        var pauseInstalled: CompletableDeferred<Unit>? = null

        override suspend fun installed(): List<InstalledRecord> {
            val snapshot = records.toList()
            val pause = pauseInstalled
            pauseInstalled = null
            if (pause != null) withContext(NonCancellable) { pause.await() }
            return snapshot
        }

        override suspend fun remove(identity: PackageIdentity): Boolean = records.removeAll { it.identity == identity }

        override suspend fun updateRecord(record: InstalledRecord): Boolean {
            val idx = records.indexOfFirst { it.identity == record.identity }
            if (idx >= 0) {
                records[idx] = record
            } else {
                records.add(record)
            }
            return true
        }
    }

    private class FakeMarketplaceIndexPort : MarketplaceIndexPort {
        val perSourceResults = mutableMapOf<String, IndexFetchResult>()
        val sources = mutableListOf<IndexSource>()
        var stubbedResult: IndexFetchResult = IndexFetchResult.Fetched(
            doc = MarketplaceIndexDocument(entries = emptyList()),
            observedAtEpochMs = System.currentTimeMillis(),
        )

        override suspend fun savedSources(): List<IndexSource> = sources.toList()

        override suspend fun saveSource(source: IndexSource) {
            sources.removeAll { it.url == source.url }
            sources += source
        }

        override suspend fun removeSource(url: String) {
            sources.removeAll { it.url == url }
        }

        override suspend fun fetch(source: IndexSource, allowCache: Boolean): IndexFetchResult =
            perSourceResults[source.url] ?: stubbedResult
    }

    private class FakeAuthorProjectTrustPort : AuthorProjectTrustPort {
        private var storedApproval: TrustApproval? = null

        override suspend fun fingerprint(projectPath: String): String = "fingerprint-123"

        override suspend fun approval(projectPath: String): TrustApproval? = storedApproval

        override suspend fun approve(project: AuthorProject): TrustApproval {
            val approval = TrustApproval(project.path, "fingerprint-123", System.currentTimeMillis())
            storedApproval = approval
            return approval
        }

        override suspend fun revoke(projectPath: String) {
            storedApproval = null
        }

        override suspend fun runTask(project: AuthorProject, task: String, timeoutMs: Long): AuthorTaskResult =
            AuthorTaskResult.Success(stdout = "Task $task succeeded", stderr = "")
    }
}
