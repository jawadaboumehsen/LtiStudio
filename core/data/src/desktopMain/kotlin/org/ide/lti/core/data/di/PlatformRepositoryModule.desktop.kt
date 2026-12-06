/*
 * Copyright 2025 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.di

import kotlinx.coroutines.CoroutineScope
import org.ide.lti.core.data.admission.WorkspaceAdmissionRepository
import org.ide.lti.core.data.common.DesktopAppEnvironment
import org.ide.lti.core.data.common.resolveAppDataDir
import org.ide.lti.core.data.configuration.SnapshotMaterializer
import org.ide.lti.core.data.debloat.FileDebloatPresetStore
import org.ide.lti.core.data.patch.ModuleHostSteps
import org.ide.lti.core.data.plugin.InstalledPluginCatalog
import org.ide.lti.core.data.plugin.InstalledPluginRepository
import org.ide.lti.core.data.plugin.PluginIndexAdapter
import org.ide.lti.core.data.plugin.author.AuthorTaskProcessAdapter
import org.ide.lti.core.data.porting.LocalFirmwareTreeInspector
import org.ide.lti.core.data.porting.LocalPortAssemblyExecutor
import org.ide.lti.core.data.remote.EnvironmentReadinessAdapter
import org.ide.lti.core.data.remote.RemoteWorkspaceProvisioner
import org.ide.lti.core.data.remote.ResourceVendoredFileAdapter
import org.ide.lti.core.data.remote.StepExecutionAdapter
import org.ide.lti.core.data.remote.WorkspaceKeyProvisioner
import org.ide.lti.core.data.repository.device.ConnectedDeviceRepositoryImpl
import org.ide.lti.core.data.repository.filesystem.DesktopFileSystemRepository
import org.ide.lti.core.data.repository.run.RunRepositoryImpl
import org.ide.lti.core.data.toolkit.WorkspaceToolkitStores
import org.ide.lti.core.data.workspace.FileBuildProfileStore
import org.ide.lti.core.domain.debloat.DebloatPresetStore
import org.ide.lti.core.domain.pipeline.HostStepPort
import org.ide.lti.core.domain.pipeline.PipelineStageSequence
import org.ide.lti.core.domain.pipeline.stages.Preflight
import org.ide.lti.core.domain.pipeline.toolkit.AckStore
import org.ide.lti.core.domain.pipeline.toolkit.JobLock
import org.ide.lti.core.domain.pipeline.toolkit.RestorePointStore
import org.ide.lti.core.domain.plugin.AuthorProjectTrustPort
import org.ide.lti.core.domain.plugin.DefaultMarketplaceSources
import org.ide.lti.core.domain.plugin.MarketplaceIndexPort
import org.ide.lti.core.domain.plugin.PluginCatalogPort
import org.ide.lti.core.domain.plugin.PluginInstallPort
import org.ide.lti.core.domain.porting.FirmwareTreeInspectorPort
import org.ide.lti.core.domain.porting.PortAssemblyExecutorPort
import org.ide.lti.core.domain.ports.AppEnvironmentPort
import org.ide.lti.core.domain.ports.EnvironmentReadinessPort
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.ports.SnapshotMaterializerPort
import org.ide.lti.core.domain.ports.VendoredFilePort
import org.ide.lti.core.domain.ports.WorkspaceAdmissionPort
import org.ide.lti.core.domain.ports.WorkspaceProvisioningPort
import org.ide.lti.core.domain.repository.device.ConnectedDeviceRepository
import org.ide.lti.core.domain.repository.filesystem.FileSystemRepository
import org.ide.lti.core.domain.repository.run.RunRepository
import org.ide.lti.core.domain.setup.ToolchainProvisioningService
import org.ide.lti.core.domain.usecase.build.StartPipelineRunUseCase
import org.ide.lti.core.domain.usecase.publish.PublishReleaseUseCase
import org.ide.lti.core.domain.workbench.ArchiveWorkbench
import org.ide.lti.core.domain.workbench.BootWorkbench
import org.ide.lti.core.domain.workbench.CompareWorkbench
import org.ide.lti.core.domain.workbench.CompressionGoal
import org.ide.lti.core.domain.workbench.ContentWorkbench
import org.ide.lti.core.domain.workbench.DeviceFirmwareCheck
import org.ide.lti.core.domain.workbench.DeviceTest
import org.ide.lti.core.domain.workbench.ImageWorkbench
import org.ide.lti.core.domain.workbench.PhoneProbe
import org.ide.lti.core.domain.workbench.RestoreWorkbench
import org.ide.lti.core.domain.workbench.SizeAdvisor
import org.ide.lti.core.domain.workbench.WorkbenchLog
import org.ide.lti.core.domain.workbench.WorkbenchRunner
import org.ide.lti.core.domain.workbench.WorkspaceStorage
import org.ide.lti.core.domain.workspace.BuildProfileStore
import org.ide.lti.core.domain.workspace.BuildProfiles
import org.ide.lti.core.domain.workspace.BuildQueue
import org.ide.lti.core.domain.workspace.BuildReport
import org.ide.lti.core.domain.workspace.FirmwareArchives
import org.ide.lti.core.domain.workspace.FirmwareUpgrade
import org.ide.lti.core.domain.workspace.ModUpdates
import org.ide.lti.core.domain.workspace.NextBuild
import org.ide.lti.core.domain.workspace.RunComparison
import org.ide.lti.core.domain.workspace.WorkspaceFacts
import org.ide.lti.core.model.run.StageId
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

internal actual val platformRepositoryModule =
    module {
        single<FileSystemRepository> { DesktopFileSystemRepository() }
        single<FirmwareTreeInspectorPort> {
            val setup = getOrNull<ToolchainProvisioningService>()
            LocalFirmwareTreeInspector { setup?.state?.value?.activeDistro }
        }
        single<PortAssemblyExecutorPort> {
            val setup = getOrNull<ToolchainProvisioningService>()
            LocalPortAssemblyExecutor { setup?.state?.value?.activeDistro }
        }
        singleOf(::ConnectedDeviceRepositoryImpl) { bind<ConnectedDeviceRepository>() }
        // Explicit lambdas: `singleOf` resolves every constructor parameter through Koin, including
        single<EnvironmentReadinessPort> {
            EnvironmentReadinessAdapter(
                toolchainService = get(),
                transport = get(),
                toolRun = get(),
            )
        }
        single { WorkspaceKeyProvisioner(transport = get(), toolRun = get()) }
        single<WorkspaceProvisioningPort> {
            RemoteWorkspaceProvisioner(
                transport = get(),
                readinessPort = get(),
                keyProvisioner = get(),
                toolRun = get(),
            )
        }
        single<PipelineExecutionPort> {
            StepExecutionAdapter(transport = get(), toolRun = get())
        }
        single<VendoredFilePort> { ResourceVendoredFileAdapter() }
        single {
            val paths = io.ltirom.tooling.client.WslPathTranslator()
            FirmwareArchives(
                workspaces = get(),
                execution = get(),
                toLinuxPath = paths::toWslPath,
                runs = getOrNull(),
                jobLock = getOrNull(),
            )
        }
        single { WorkspaceFacts(workspaces = get(), files = get(), runs = get()) }
        single {
            val paths = io.ltirom.tooling.client.WslPathTranslator()
            PublishReleaseUseCase(
                workspaces = get(),
                store = get(),
                port = get(),
                toLinuxPath = paths::toWslPath,
                runs = getOrNull(),
                jobLock = getOrNull(),
            )
        }
        single<RunRepository> {
            RunRepositoryImpl(
                runRecordDataSource = get(),
                workspaceRepository = getOrNull(),
                executionPort = getOrNull(),
            )
        }
        single<PluginInstallPort> {
            InstalledPluginRepository(storeDir = resolveAppDataDir("plugins/installed"))
        }
        single<MarketplaceIndexPort> {
            PluginIndexAdapter(
                cacheDir = resolveAppDataDir("plugins/index-cache"),
                defaultSources = DefaultMarketplaceSources.DEFAULTS,
            )
        }
        single<AuthorProjectTrustPort> {
            AuthorTaskProcessAdapter(trustStoreDir = resolveAppDataDir("plugins/author-trust"))
        }
        single<PluginCatalogPort> { InstalledPluginCatalog(storeDir = resolveAppDataDir("plugins/installed")) }
        single<AppEnvironmentPort> { DesktopAppEnvironment() }
        single<HostStepPort> {
            val setup = getOrNull<ToolchainProvisioningService>()
            ModuleHostSteps(execution = getOrNull(), distro = { setup?.state?.value?.activeDistro })
        }

        single<WorkspaceAdmissionPort> {
            WorkspaceAdmissionRepository(storageDir = resolveAppDataDir("workspace-admission"))
        }
        single<SnapshotMaterializerPort> {
            SnapshotMaterializer(storageDir = resolveAppDataDir("snapshot-intents"))
        }

        single { WorkspaceToolkitStores(execution = get()) }
        single<RestorePointStore> { get<WorkspaceToolkitStores>() }
        single<AckStore> { get<WorkspaceToolkitStores>() }
        single<JobLock> { get<WorkspaceToolkitStores>() }
        single {
            WorkbenchRunner(
                workspaces = get(),
                port = get(),
                lock = get(),
                restorePoints = get(),
                acknowledgements = get(),
                runs = getOrNull(),
                distro = { getOrNull<ToolchainProvisioningService>()?.state?.value?.activeDistro },
                log = get(),
            )
        }
        single { WorkbenchLog() }
        single { RestoreWorkbench(runner = get(), store = get()) }
        single<DebloatPresetStore> { FileDebloatPresetStore() }
        single {
            val paths = io.ltirom.tooling.client.WslPathTranslator()
            BootWorkbench(runner = get(), toLinuxPath = paths::toWslPath)
        }
        single { ImageWorkbench(runner = get(), toLinuxPath = io.ltirom.tooling.client.WslPathTranslator()::toWslPath) }
        single {
            ArchiveWorkbench(
                runner = get(),
                toLinuxPath = io.ltirom.tooling.client.WslPathTranslator()::toWslPath,
            )
        }
        single { ContentWorkbench(runner = get()) }
        single { CompareWorkbench(runner = get()) }
        single { WorkspaceStorage(runner = get(), runs = get()) }
        single { DeviceFirmwareCheck(runner = get()) }
        single { PhoneProbe(runner = get()) }
        single { SizeAdvisor(runner = get()) }
        single { CompressionGoal(advisor = get(), boot = get(), settings = get(), runner = get()) }
        single {
            Preflight(
                runner = get(),
                settings = get(),
                host = getOrNull(),
                catalog = getOrNull(),
                workspaces = getOrNull(),
            )
        }
        single { ModUpdates(catalog = get(), usage = get(), preflight = getOrNull()) }
        single<BuildProfileStore> { FileBuildProfileStore() }
        single { BuildProfiles(store = get(), settings = get()) }
        single {
            val start = get<StartPipelineRunUseCase>()
            BuildQueue(
                profiles = get(),
                start = { start(it) },
                runs = get(),
                scope = get<CoroutineScope>(),
                preflight = getOrNull(),
            )
        }
        single {
            val start = get<StartPipelineRunUseCase>()
            FirmwareUpgrade(
                runner = get(),
                settings = get(),
                preflight = get(),
                archives = getOrNull(),
                preparationEvidence = { id ->
                    start.preview(id, StageId.WORK_TREE_ASSEMBLY).getOrThrow()
                        .filter { it.runsBecause != null }
                        .map { "Refresh ${PipelineStageSequence.label(it.stageId)} · ${it.runsBecause}" }
                },
            )
        }
        single { BuildReport(runner = get(), settings = get(), snapshots = get()) }
        single { RunComparison(runner = get(), snapshots = get()) }
        single {
            val start = get<StartPipelineRunUseCase>()
            NextBuild(workspaces = get(), snapshots = get(), runs = get(), preview = { start.preview(it) })
        }
        single { DeviceTest(runner = get(), probe = get()) }
    }
