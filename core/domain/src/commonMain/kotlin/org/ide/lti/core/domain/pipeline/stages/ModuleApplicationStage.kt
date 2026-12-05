/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline.stages

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.StageDefinition
import org.ide.lti.core.domain.plugin.ApplyModules
import org.ide.lti.core.domain.plugin.ConcreteMutationPlan
import org.ide.lti.core.domain.plugin.ConcreteOperation
import org.ide.lti.core.domain.plugin.EmptyPluginCatalog
import org.ide.lti.core.domain.plugin.PluginCatalogPort
import org.ide.lti.core.domain.plugin.PluginPlanResolver
import org.ide.lti.core.domain.plugin.ResolutionInput
import org.ide.lti.core.domain.plugin.ResolutionResult
import org.ide.lti.core.domain.target.computeTargetDigest
import org.ide.lti.core.model.plugin.PluginPlanTemplate
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.ConfigurationSnapshot
import org.ide.lti.core.model.workspace.PluginLockfileEntry

/**
 * Stage 4 — Module Application.
 *
 * Resolves enabled plugin templates against customization settings, target facts, and upstream digests,
 * and emits a planned mutation manifest and verified summary.
 *
 * The stage remains pure and plans only; the actual filesystem and bytecode mutations are performed
 * by the execution adapter wired to the "modules applied" Check step by the pipeline orchestrator or host.
 */
class ModuleApplicationStage(private val catalog: PluginCatalogPort = EmptyPluginCatalog) : StageDefinition {
    override val id: StageId = StageId.MODULE_APPLICATION
    override val requiredToolIds: Set<String> = emptySet()

    override fun computeCacheKey(ctx: StageContext, previousStageCacheKey: String): String {
        val payload = ConfigurationSnapshot.canonicalJson.encodeToString(ctx.snapshot.customization)
        // Plugins are resolved against the device (codename, compatibility): another device resolves them again.
        return CacheKeys.sha256(previousStageCacheKey + payload + computeTargetDigest(ctx.target))
    }

    override fun outputs(ctx: StageContext): List<String> = listOf(APPLIED_PATH)

    override fun plan(ctx: StageContext): List<PipelineStep> {
        val enabledPackages = ctx.snapshot.customization.enabledPackages
        if (enabledPackages.isEmpty()) {
            return listOf(
                PipelineStep.WriteFile(
                    relPath = APPLIED_PATH,
                    content = EMPTY_APPLIED_JSON.encodeToByteArray(),
                ),
            ) + ProjectScripts.steps(ctx)
        }

        val outcome = resolveAllPackages(ctx, enabledPackages)
        return outcome.failureStep?.let { listOf(it) }
            ?: (
                buildPlanSteps(
                    enabledPackages = enabledPackages,
                    resolvedEntries = outcome.resolvedEntries,
                    resolvedPlans = outcome.resolvedPlans,
                    partitions = ctx.target.dynamicPartitions,
                    platformKeyRef = ctx.snapshot.build.signing.platformKeyRef,
                ) + ProjectScripts.steps(ctx)
                )
    }

    private sealed interface PackageOutcome {
        data class Success(val entry: PluginLockfileEntry, val plan: ConcreteMutationPlan) : PackageOutcome
        data class Failure(val step: PipelineStep.Check) : PackageOutcome
    }

    private data class ResolutionOutcome(
        val resolvedEntries: List<PluginLockfileEntry>,
        val resolvedPlans: List<ConcreteMutationPlan>,
        val failureStep: PipelineStep.Check?,
    )

    private fun resolveAllPackages(ctx: StageContext, enabledPackages: List<String>): ResolutionOutcome {
        val resolvedEntries = mutableListOf<PluginLockfileEntry>()
        val resolvedPlans = mutableListOf<ConcreteMutationPlan>()

        for (pkg in enabledPackages) {
            when (val outcome = resolveSinglePackage(ctx, pkg)) {
                is PackageOutcome.Failure -> return ResolutionOutcome(emptyList(), emptyList(), outcome.step)

                is PackageOutcome.Success -> {
                    resolvedEntries += outcome.entry
                    resolvedPlans += outcome.plan
                }
            }
        }

        return ResolutionOutcome(resolvedEntries, resolvedPlans, null)
    }

    private fun resolveSinglePackage(ctx: StageContext, pkg: String): PackageOutcome {
        val entry = ctx.snapshot.customization.lockfile.entries.firstOrNull { e ->
            "${e.publisher}:${e.id}" == pkg || e.id == pkg
        }
        val template = entry?.let { catalog.templateFor(it.publisher, it.id, it.version) }

        if (entry == null || template == null) {
            val failure = PipelineStep.Check(
                label = "Resolve plugin $pkg",
                verify = {
                    "UNRESOLVED_PLUGIN_CONTENT: Package '$pkg' has no resolved lockfile entry or catalog template"
                },
            )
            return PackageOutcome.Failure(failure)
        }

        return resolveTemplate(ctx, pkg, entry, template)
    }

    private fun resolveTemplate(
        ctx: StageContext,
        pkg: String,
        entry: PluginLockfileEntry,
        template: PluginPlanTemplate,
    ): PackageOutcome {
        val effectiveAndroidVersion = DefaultProfileCatalog.effectiveAndroidVersion(
            ctx.workspace,
            ctx.snapshot.acquisition.firmware.androidVersion,
        )
        val effectiveSsi = DefaultProfileCatalog.effectiveSsi(
            ctx.workspace,
            inferSsi(ctx.target.codename),
        )
        val targetFacts = mapOf(
            "device.id" to ctx.target.id,
            PluginPlanResolver.DEVICE_CODENAME to ctx.target.codename,
            "device.brand" to inferBrand(ctx.target.codename, ctx.target.id),
            "android.version" to effectiveAndroidVersion,
            "target.ssi" to effectiveSsi,
            "target.platform" to ctx.target.socPlatform,
            PluginPlanResolver.FIRMWARE_VERSION to ctx.snapshot.acquisition.firmware.version,
            "build.type" to ctx.snapshot.assembly.buildType,
        )

        // previousStageCacheKey is not passed to plan(ctx), so upstreamCheckpointDigest falls back to
        // ctx.value("debloat.result.digest").orEmpty(), or "" if absent (e.g. debloat disabled or not yet run).
        val upstreamCheckpointDigest = ctx.value("debloat.result.digest").orEmpty()

        val settingValues = ctx.snapshot.customization.settings[pkg]
            ?: ctx.snapshot.customization.settings[entry.id]
            ?: ctx.snapshot.customization.settings["${entry.publisher}:${entry.id}"]
            ?: emptyMap()

        val installed = catalog.contentDigestFor(entry.publisher, entry.id, entry.version).orEmpty()
        // The lockfile pins what was enabled: another package installed under the same version is not that one.
        if (entry.contentDigest.isNotEmpty() && installed.isNotEmpty() && installed != entry.contentDigest) {
            return PackageOutcome.Failure(
                PipelineStep.Check(label = "Pinned content $pkg") {
                    "PLUGIN_CONTENT_CHANGED: $pkg ${entry.version} installed now is not the package this workspace " +
                        "enabled (${entry.contentDigest}); enable it again in Patches/Mods to use it."
                },
            )
        }
        val contentDigest = entry.contentDigest.ifEmpty { installed }

        val input = ResolutionInput(
            template = template,
            packageContentDigest = contentDigest,
            settingValues = settingValues,
            targetFacts = targetFacts,
            toolCapabilities = emptySet(),
            requiredCapabilities = emptyList(),
            upstreamCheckpointDigest = upstreamCheckpointDigest,
        )

        return when (val resolution = PluginPlanResolver.resolve(input)) {
            is ResolutionResult.Rejected -> {
                val firstError = resolution.report.errors.firstOrNull()
                val code = firstError?.code ?: "PLUGIN_RESOLUTION_FAILED"
                val message = firstError?.message ?: "Plugin plan resolution failed"
                PackageOutcome.Failure(
                    PipelineStep.Check(
                        label = "Resolve plan $pkg",
                        verify = { "$code: $message" },
                    ),
                )
            }

            is ResolutionResult.Resolved -> PackageOutcome.Success(entry, resolution.plan)
        }
    }

    private fun buildPlanSteps(
        enabledPackages: List<String>,
        resolvedEntries: List<PluginLockfileEntry>,
        resolvedPlans: List<ConcreteMutationPlan>,
        partitions: List<String>,
        platformKeyRef: String,
    ): List<PipelineStep> {
        val allOperations = resolvedPlans.flatMap { it.operations }
        val appliedPlan = AppliedModulePlan(
            lockfileEntries = resolvedEntries,
            operationIds = allOperations.map { it.id },
            operations = resolvedPlans.flatMap { plan ->
                plan.operations.map { it.toSummary().copy(mod = "${plan.publisher}:${plan.id}") }
            },
            resolvedPlanDigests = resolvedPlans.map { it.digest },
        )

        val planJson = ConfigurationSnapshot.canonicalJson.encodeToString(appliedPlan)
        val summaryJson = ConfigurationSnapshot.canonicalJson.encodeToString(
            AppliedModuleSummary(
                enabled = enabledPackages,
                operations = allOperations.size,
            ),
        )

        return listOf(
            PipelineStep.WriteFile(
                relPath = PLAN_PATH,
                content = planJson.encodeToByteArray(),
            ),
            PipelineStep.Host(
                label = "apply modules",
                resultKey = APPLY_RESULT_KEY,
                request = ApplyModules(
                    plans = resolvedPlans,
                    assetRoots = resolvedEntries.mapNotNull { e ->
                        val root = catalog.assetRootFor(e.publisher, e.id, e.version) ?: return@mapNotNull null
                        "${e.publisher}:${e.id}:${e.version}" to root
                    }.toMap(),
                    partitions = partitions,
                    platformKeyRef = platformKeyRef,
                ),
            ),
            PipelineStep.Check(
                label = "modules applied",
                verify = { runtimeValues ->
                    val applyResult = runtimeValues[APPLY_RESULT_KEY]
                    if (applyResult?.startsWith("ok") == true) {
                        null
                    } else {
                        "Module application did not succeed: ${applyResult ?: "no result recorded"}"
                    }
                },
            ),
            PipelineStep.WriteFile(
                relPath = APPLIED_PATH,
                content = summaryJson.encodeToByteArray(),
            ),
        )
    }

    internal companion object {
        const val APPLIED_PATH = "work/modules/applied.json"
        private const val APPLY_RESULT_KEY = "modules.apply.result"
        private const val PLAN_PATH = "work/modules/plan.json"
        const val EMPTY_APPLIED_JSON = """{"enabled":[],"operations":0}"""

        private fun inferBrand(codename: String, deviceId: String): String {
            val c = codename.ifBlank { deviceId }
            return when {
                c in setOf("PQ84P01", "NX769J") -> "redmagic"
                c in setOf("p3s", "r9s", "o1s", "t2s", "r0s", "g0s", "b0s", "b0q", "pa2q", "a54x", "a56x", "a73xq") ->
                    "samsung"
                else -> ""
            }
        }

        private fun inferSsi(codename: String): String = when (codename) {
            "p3s", "r9s", "o1s", "t2s", "r0s", "g0s", "b0s" -> "essi"
            "b0q", "r9q", "pa2q", "a73xq" -> "qssi"
            else -> ""
        }

        private fun ConcreteOperation.toSummary(): AppliedOperationSummary = when (this) {
            is ConcreteOperation.Copy -> AppliedOperationSummary(
                id = id,
                kind = "Copy",
                target = "${destination.partition}/${destination.relativePath}",
            )

            is ConcreteOperation.Replace -> AppliedOperationSummary(
                id = id,
                kind = "Replace",
                target = "${destination.partition}/${destination.relativePath}",
            )

            is ConcreteOperation.Delete -> AppliedOperationSummary(
                id = id,
                kind = "Delete",
                target = "${target.partition}/${target.relativePath}",
            )

            is ConcreteOperation.PropertyPatch -> AppliedOperationSummary(
                id = id,
                kind = "PropertyPatch",
                target = "${target.partition}/${target.relativePath}",
            )

            is ConcreteOperation.TextPatch -> AppliedOperationSummary(
                id = id,
                kind = "TextPatch",
                target = "${target.partition}/${target.relativePath}",
            )

            is ConcreteOperation.BinaryPatch -> AppliedOperationSummary(
                id = id,
                kind = "BinaryPatch",
                target = "${target.partition}/${target.relativePath}",
            )

            is ConcreteOperation.ApkJarPatch -> AppliedOperationSummary(
                id = id,
                kind = "ApkJarPatch",
                target = "${target.partition}/${target.relativePath}",
            )
        }
    }
}

/**
 * Canonical record written to `work/modules/plan.json` containing the resolved operations and digests.
 */
@Serializable
data class AppliedModulePlan(
    val lockfileEntries: List<PluginLockfileEntry>,
    val operationIds: List<String>,
    val operations: List<AppliedOperationSummary>,
    val resolvedPlanDigests: List<String>,
)

/**
 * Summary descriptor of a single applied operation within [AppliedModulePlan].
 */
@Serializable
data class AppliedOperationSummary(val id: String, val kind: String, val target: String, val mod: String? = null)

@Serializable
private data class AppliedModuleSummary(val enabled: List<String>, val operations: Int)
