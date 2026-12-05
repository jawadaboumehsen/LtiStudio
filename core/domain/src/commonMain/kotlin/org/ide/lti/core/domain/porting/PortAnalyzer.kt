/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.porting

import org.ide.lti.core.common.utils.sha256
import org.ide.lti.core.model.profile.FirmwarePartitionInventory
import org.ide.lti.core.model.profile.FirmwareTreeMetadata
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PartitionPlanRow
import org.ide.lti.core.model.profile.PartitionRule
import org.ide.lti.core.model.profile.PortAnalysisReport
import org.ide.lti.core.model.profile.PortFinding
import org.ide.lti.core.model.profile.PortFindingCategory
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.RomPortingProfile
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import org.ide.lti.core.model.profile.VintfVerdict

/**
 * Pure read-only port exposing host/WSL extracted firmware tree & Odin archive inspection.
 * Never mutates either input directory.
 */
interface FirmwareTreeInspectorPort {
    suspend fun inspect(
        role: PortInputRole,
        archivePath: String?,
        extractedPath: String?,
        wslDistro: String? = null,
    ): FirmwareTreeMetadata
}

data class PortAnalyzeRequest(
    val profile: RomPortingProfile,
    val target: FirmwareTreeMetadata,
    val donor: FirmwareTreeMetadata,
    val selectedVendorSku: String = "",
    val selectedOdmSku: String = "",
    /** Hal/matrix mismatches discovered from vendor + framework VINTF manifests, if already parsed. */
    val incompatibleVintfHals: List<String> = emptyList(),
)

/**
 * Pure, deterministic compatibility and partition-plan analyzer (T3).
 *
 * Reads only metadata snapshots and produces a [PortAnalysisReport] containing:
 * - Actionable findings (`What we inspected` / `What we found` / `What you can fix`)
 * - VINTF readiness (`Compatible`, `Incompatible`, `Incomplete`, `Not run`) scoped by Vendor & ODM SKUs
 * - Per-output-partition [PartitionPlanRow] table
 * - Packaging gate (`packagingAllowed`)
 */
class PortAnalyzer {

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun analyze(request: PortAnalyzeRequest): PortAnalysisReport {
        val profile = request.profile
        val target = request.target
        val donor = request.donor
        val findings = mutableListOf<PortFinding>()

        checkArchiveAndTreePresence(profile, target, donor, findings)
        checkIdentityAndAbi(profile, target, donor, findings)
        checkSystemExtLayout(profile, donor, findings)
        val vintfVerdict = checkVintfAndSkus(
            profile = profile,
            target = target,
            vendorSku = request.selectedVendorSku,
            odmSku = request.selectedOdmSku,
            incompatibleHals = request.incompatibleVintfHals,
            findings = findings,
        )
        checkApexAndSidecarMetadata(profile, target, donor, findings)
        checkKernelAndDlkmConsistency(profile, target, donor, findings)

        val partitionPlan = buildPartitionPlan(profile, target, donor)
        checkPartitionBudgetsAndResolution(profile, partitionPlan, findings)

        val blockingCount = findings.count { it.severity == PortFindingSeverity.BLOCKING }
        val warningCount = findings.count { it.severity == PortFindingSeverity.WARNING }
        val vintfClear = !profile.validation.requireSkuVintfMatch || vintfVerdict == VintfVerdict.COMPATIBLE
        val packagingAllowed = blockingCount == 0 &&
            partitionPlan.isNotEmpty() &&
            partitionPlan.all { it.resolved } &&
            vintfClear

        val inputFingerprint = sha256(
            listOf(
                profile.id,
                profile.revision.toString(),
                target.buildDisplay,
                target.buildId,
                target.archiveHashesSha256.entries.sortedBy { it.key }.joinToString { "${it.key}=${it.value}" },
                donor.buildDisplay,
                donor.buildId,
                donor.archiveHashesSha256.entries.sortedBy { it.key }.joinToString { "${it.key}=${it.value}" },
                request.selectedVendorSku,
                request.selectedOdmSku,
                profile.systemExtLayout.name,
            ).joinToString("|"),
        )

        return PortAnalysisReport(
            profileId = profile.id,
            profileRevision = profile.revision,
            target = target,
            donor = donor,
            selectedVendorSku = request.selectedVendorSku,
            selectedOdmSku = request.selectedOdmSku,
            vintfVerdict = vintfVerdict,
            partitionPlan = partitionPlan,
            findings = findings,
            blockingCount = blockingCount,
            warningCount = warningCount,
            packagingAllowed = packagingAllowed,
            inputFingerprint = inputFingerprint,
        )
    }

    private fun checkArchiveAndTreePresence(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        donor: FirmwareTreeMetadata,
        findings: MutableList<PortFinding>,
    ) {
        for (input in listOf(target, donor)) {
            if (input.archivePresent && !input.extractedPresent) {
                val role = if (input.role == PortInputRole.TARGET) "Target" else "Donor"
                findings += PortFinding(
                    id = "unextracted-${role.lowercase()}-input",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.ARCHIVE_PRESENCE,
                    title = "$role firmware needs extraction",
                    whatWeInspected = input.archivePath,
                    whatWeFound = "Local firmware was found, but the extracted tree is unavailable at " +
                        "${input.extractedPath}.",
                    whatYouCanFix = "Provide the extracted $role firmware tree and run the analysis again.",
                    evidenceTargetPath = input.extractedPath.ifBlank { null },
                )
            }
        }
        if (!target.archivePresent && !target.extractedPresent) {
            findings += PortFinding(
                id = "missing-target-input",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.ARCHIVE_PRESENCE,
                title = "Target firmware missing",
                whatWeInspected = "Target firmware path (${target.archivePath.ifBlank { profile.targetModel }})",
                whatWeFound = "Neither stock archive nor extracted tree was found locally for ${profile.targetModel}.",
                whatYouCanFix = "Select or import the local target stock archive " +
                    "(${profile.supportedTargetBuilds.firstOrNull()?.buildDisplay ?: profile.targetModel}) " +
                    "without downloading automatically.",
                evidenceTargetPath = target.archivePath.ifBlank { null },
            )
        }
        if (!donor.archivePresent && !donor.extractedPresent) {
            val donorExpected = profile.supportedDonorBuilds.firstOrNull()?.let {
                "${it.model} (${it.regionOrCsc}, API ${it.apiLevel})"
            } ?: profile.donorModel
            findings += PortFinding(
                id = "missing-donor-input",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.ARCHIVE_PRESENCE,
                title = "Donor firmware missing locally",
                whatWeInspected = "Donor firmware path (${donor.archivePath.ifBlank { profile.donorModel }})",
                whatWeFound = "Donor stock archive for $donorExpected is missing locally.",
                whatYouCanFix = "Provide a local donor firmware archive matching $donorExpected and re-run analysis.",
                evidenceTargetPath = donor.archivePath.ifBlank { null },
            )
        }
    }

    private fun checkIdentityAndAbi(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        donor: FirmwareTreeMetadata,
        findings: MutableList<PortFinding>,
    ) {
        if (target.extractedPresent && target.model.isNotBlank() &&
            !target.model.equals(profile.targetModel, ignoreCase = true) && !profile.isDraft
        ) {
            findings += PortFinding(
                id = "target-model-mismatch",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.IDENTITY_MISMATCH,
                title = "Target firmware does not match profile",
                whatWeInspected = "Target build.prop model='${target.model}' against profile '${profile.targetModel}'",
                whatWeFound = "Detected '${target.model}' (${target.buildDisplay}), " +
                    "expected '${profile.targetModel}'.",
                whatYouCanFix = "Switch to the matching Modding/Porting profile or select the " +
                    "${profile.targetModel} stock archive.",
                evidenceTargetPath = target.extractedPath.ifBlank { null },
            )
        }

        if (donor.extractedPresent && donor.model.isNotBlank() &&
            !donor.model.equals(profile.donorModel, ignoreCase = true) && !profile.isDraft
        ) {
            findings += PortFinding(
                id = "wrong-donor-model",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.IDENTITY_MISMATCH,
                title = "Wrong donor firmware selected",
                whatWeInspected = "Donor model='${donor.model}', codename='${donor.codename}' vs " +
                    "expected '${profile.donorModel}' (${profile.donorFirmwareFamily})",
                whatWeFound = "Donor firmware '${donor.model}' (${donor.buildDisplay}) " +
                    "is incompatible with '${profile.name}'.",
                whatYouCanFix = "Select a ${profile.donorModel} (${profile.donorFirmwareFamily}) donor archive " +
                    "or duplicate this profile as a Draft for '${donor.model}'.",
                evidenceTargetPath = donor.extractedPath.ifBlank { null },
            )
        }

        if (target.supportedAbis.isNotEmpty() && donor.supportedAbis.isNotEmpty()) {
            val shared = target.supportedAbis.intersect(donor.supportedAbis.toSet())
            if (shared.isEmpty() ||
                (
                    target.primaryAbi.isNotBlank() && donor.primaryAbi.isNotBlank() &&
                        target.primaryAbi != donor.primaryAbi
                    )
            ) {
                findings += PortFinding(
                    id = "abi-mismatch",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.ABI_COMPATIBILITY,
                    title = "Primary ABI mismatch",
                    whatWeInspected = "Target ABIs=${target.supportedAbis} vs Donor ABIs=${donor.supportedAbis}",
                    whatWeFound = "Primary ABIs differ (target='${target.primaryAbi}', donor='${donor.primaryAbi}').",
                    whatYouCanFix = "Use a donor build matching target architecture '${target.primaryAbi}'.",
                )
            }
        }
    }

    private fun checkSystemExtLayout(
        profile: RomPortingProfile,
        donor: FirmwareTreeMetadata,
        findings: MutableList<PortFinding>,
    ) {
        if (!donor.extractedPresent) return
        val hasSeparate = donor.hasSeparateSystemExt ||
            donor.partitions.any { it.partition == "system_ext" && it.present }
        when {
            profile.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM && hasSeparate -> {
                findings += PortFinding(
                    id = "system-ext-fold-plan",
                    severity = PortFindingSeverity.INFO,
                    category = PortFindingCategory.SYSTEM_EXT_LAYOUT,
                    title = "system_ext will fold into system",
                    whatWeInspected = "Donor standalone system_ext tree vs target layout rule " +
                        "(${profile.systemExtLayout})",
                    whatWeFound = "Donor has standalone /system_ext while target '${profile.targetCodename}' " +
                        "omits standalone system_ext.",
                    whatYouCanFix = "Assembly folds donor system_ext into system/system/system_ext, " +
                        "links /system/system_ext, and merges sidecars automatically.",
                    affectedPartition = "system",
                )
            }

            profile.systemExtLayout == SystemExtLayoutRule.KEEP_SEPARATE &&
                !hasSeparate && !donor.hasFoldedSystemExt -> {
                findings += PortFinding(
                    id = "system-ext-missing",
                    severity = PortFindingSeverity.WARNING,
                    category = PortFindingCategory.SYSTEM_EXT_LAYOUT,
                    title = "Standalone system_ext missing in donor",
                    whatWeInspected = "Donor partition inventory for system_ext",
                    whatWeFound = "Profile requests KEEP_SEPARATE but donor carries neither standalone " +
                        "nor folded system_ext.",
                    whatYouCanFix = "Switch layout rule to FOLD_INTO_SYSTEM / AUTO or verify donor " +
                        "extraction included system_ext.",
                    affectedPartition = "system_ext",
                )
            }
        }
    }

    private fun checkVintfAndSkus(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        vendorSku: String,
        odmSku: String,
        incompatibleHals: List<String>,
        findings: MutableList<PortFinding>,
    ): VintfVerdict {
        val detectedVendors = target.detectedVendorSkus.ifEmpty { profile.expectedVendorSkus }
        val suggestedVendor = detectedVendors.firstOrNull() ?: profile.targetCodename
        val suggestedOdm = profile.expectedOdmSkus.firstOrNull() ?: target.regionOrCsc
        return when {
            !target.extractedPresent -> VintfVerdict.NOT_RUN

            vendorSku.isBlank() && detectedVendors.size > 1 -> {
                findings += PortFinding(
                    id = "ambiguous-vendor-sku",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.VINTF_SKU,
                    title = "Vendor SKU is ambiguous",
                    whatWeInspected = "Target vendor VINTF SKU manifests: $detectedVendors",
                    whatWeFound = "Multiple vendor SKUs detected ($detectedVendors) with none selected.",
                    whatYouCanFix = "Choose one explicit vendor SKU (${detectedVendors.joinToString(" / ")}) " +
                        "in Compare Compatibility.",
                )
                VintfVerdict.INCOMPLETE
            }

            vendorSku.isBlank() || (odmSku.isBlank() && profile.validation.requireSkuVintfMatch) -> {
                findings += PortFinding(
                    id = "missing-sku-selection",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.VINTF_SKU,
                    title = "Vendor or ODM SKU missing",
                    whatWeInspected = "Selected vendorSku='$vendorSku', odmSku='$odmSku'",
                    whatWeFound = "VINTF verification cannot complete without both vendor SKU and ODM SKU.",
                    whatYouCanFix = "Set Vendor SKU ('$suggestedVendor') and ODM SKU ('$suggestedOdm') " +
                        "in Compare Compatibility.",
                )
                VintfVerdict.INCOMPLETE
            }

            target.vendorVintfManifestFiles.isEmpty() -> {
                findings += PortFinding(
                    id = "missing-vendor-vintf",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.VINTF_SKU,
                    title = "Vendor VINTF manifest unreadable or missing",
                    whatWeInspected = "vendor/etc/vintf under ${target.extractedPath}",
                    whatWeFound = "No vendor VINTF XML manifests found for SKU '$vendorSku'.",
                    whatYouCanFix = "Re-extract target vendor partition preserving vendor/etc/vintf/.",
                    affectedPartition = "vendor",
                )
                VintfVerdict.INCOMPLETE
            }

            incompatibleHals.isNotEmpty() -> {
                findings += PortFinding(
                    id = "vintf-hal-incompatible",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.VINTF_SKU,
                    title = "VINTF HAL compatibility mismatch",
                    whatWeInspected = "Vendor VINTF manifests (${target.vendorVintfManifestFiles.size}) " +
                        "for SKU '$vendorSku' / ODM '$odmSku'",
                    whatWeFound = "Incompatible HALs: ${incompatibleHals.joinToString()}",
                    whatYouCanFix = "Add device compatibility_matrix entries or FCM overrides " +
                        "before packaging.",
                    affectedPartition = "vendor",
                )
                VintfVerdict.INCOMPATIBLE
            }

            else -> VintfVerdict.COMPATIBLE
        }
    }

    private fun checkApexAndSidecarMetadata(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        donor: FirmwareTreeMetadata,
        findings: MutableList<PortFinding>,
    ) {
        val targetParts = profile.partitionRules
            .filter { it.origin == PartitionOrigin.TARGET }
            .map { it.partition }
            .toSet()
        val donorParts = buildSet {
            profile.partitionRules
                .filter { it.origin == PartitionOrigin.DONOR || it.origin == PartitionOrigin.MERGED }
                .forEach { add(it.partition) }
            val foldRulePresent = profile.partitionRules.any {
                it.partition == "system_ext" && it.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM
            }
            if (profile.systemExtLayout != SystemExtLayoutRule.AUTO || foldRulePresent) {
                add("system_ext")
            }
        }
        val activeTarget = target.partitions.filter {
            it.present && (targetParts.isEmpty() || it.partition in targetParts)
        }
        val activeDonor = donor.partitions.filter {
            it.present && (donorParts.isEmpty() || it.partition in donorParts)
        }

        val badApex = (target.partitions + donor.partitions).flatMap { p ->
            p.unreadableApexFiles.map { apex -> p.partition to apex }
        }
        if (badApex.isNotEmpty()) {
            val sample = badApex.take(3).joinToString { "${it.first}:${it.second}" }
            findings += PortFinding(
                id = "unreadable-apex",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.APEX_METADATA,
                title = "Unreadable or corrupt APEX payload",
                whatWeInspected = "APEX containers across extracted partitions",
                whatWeFound = "${badApex.size} unreadable APEX file(s): $sample",
                whatYouCanFix = "Re-extract the affected partition using EROFS/FUSE tools or replace the " +
                    "corrupt APEX package.",
                evidenceTargetPath = badApex.first().second,
                affectedPartition = badApex.first().first,
            )
        }

        val missingSidecars = listOfNotNull(
            activeTarget.firstOrNull { !it.hasFileContexts || !it.hasFsConfig },
            activeDonor.firstOrNull { !it.hasFileContexts || !it.hasFsConfig },
        )
        missingSidecars.forEach { part ->
            findings += PortFinding(
                id = "missing-sidecar-${part.partition}",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.APEX_METADATA,
                title = "Missing SELinux/fs_config sidecars for ${part.partition}",
                whatWeInspected = "Sidecars for '${part.partition}' (${part.directoryPath})",
                whatWeFound = "hasFileContexts=${part.hasFileContexts}, hasFsConfig=${part.hasFsConfig}",
                whatYouCanFix = "Extract '${part.partition}' with sidecar capture enabled so uid/gid/mode and " +
                    "SELinux contexts are preserved.",
                affectedPartition = part.partition,
            )
        }
    }

    private fun checkKernelAndDlkmConsistency(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        donor: FirmwareTreeMetadata,
        findings: MutableList<PortFinding>,
    ) {
        if (!target.extractedPresent) return
        val bootSize = target.kernelImages["boot"] ?: 0L
        if (bootSize <= 0L) {
            findings += PortFinding(
                id = "missing-boot-image",
                severity = PortFindingSeverity.WARNING,
                category = PortFindingCategory.KERNEL_AND_DLKM,
                title = "Target boot image not detected",
                whatWeInspected = "Target kernel images ${profile.kernelPartitions}",
                whatWeFound = "No boot.img found in target extracted inventory.",
                whatYouCanFix = "Ensure AP tar/archive includes boot.img / vendor_boot.img / dtbo.img.",
            )
        }
        val vendorDlkm = target.partitions.firstOrNull { it.partition == "vendor_dlkm" }
        if (vendorDlkm?.present == true && target.bootKernelRelease.isNotBlank() &&
            !vendorDlkm.kernelRelease.isNullOrBlank() &&
            vendorDlkm.kernelRelease != target.bootKernelRelease
        ) {
            findings += PortFinding(
                id = "dlkm-kernel-release-mismatch",
                severity = PortFindingSeverity.BLOCKING,
                category = PortFindingCategory.KERNEL_AND_DLKM,
                title = "Kernel & vendor_dlkm version mismatch",
                whatWeInspected = "boot.img release='${target.bootKernelRelease}' vs " +
                    "vendor_dlkm release='${vendorDlkm.kernelRelease}'",
                whatWeFound = "Out-of-sync kernel modules would fail insmod during first-stage init.",
                whatYouCanFix = "Pair matching target boot.img and vendor_dlkm from the same stock build.",
                affectedPartition = "vendor_dlkm",
            )
        }
        if (donor.partitions.any { it.partition == "vendor_dlkm" && it.present }) {
            findings += PortFinding(
                id = "donor-dlkm-ignored",
                severity = PortFindingSeverity.INFO,
                category = PortFindingCategory.KERNEL_AND_DLKM,
                title = "Donor DLKM excluded in favor of target kernel modules",
                whatWeInspected = "Donor vendor_dlkm vs target hardware rules",
                whatWeFound = "Donor kernel modules will not be copied; target hardware modules are retained.",
                whatYouCanFix = "No action needed — target hardware policy already excludes donor vendor_dlkm.",
            )
        }
    }

    private fun buildPartitionPlan(
        profile: RomPortingProfile,
        target: FirmwareTreeMetadata,
        donor: FirmwareTreeMetadata,
    ): List<PartitionPlanRow> {
        val targetMap = target.partitions.associateBy { it.partition }
        val donorMap = donor.partitions.associateBy { it.partition }
        return profile.partitionRules.map { rule ->
            buildPartitionPlanRow(rule, targetMap, donorMap, donor.extractedPresent)
        }
    }

    private fun buildPartitionPlanRow(
        rule: PartitionRule,
        targetMap: Map<String, FirmwarePartitionInventory>,
        donorMap: Map<String, FirmwarePartitionInventory>,
        donorExtracted: Boolean,
    ): PartitionPlanRow {
        val srcInventory = sourceInventoryFor(rule, targetMap, donorMap)
        val estimatedBytes = estimateRowBytes(rule, srcInventory, donorMap)
        val maxBytes = rule.maxSizeBytes
        val overBudget = maxBytes != null && estimatedBytes > maxBytes
        val missingRequired = rule.origin in DONOR_ORIGINS &&
            donorExtracted &&
            srcInventory?.present != true &&
            rule.partition in REQUIRED_DONOR_PARTITIONS

        return PartitionPlanRow(
            partition = rule.partition,
            origin = rule.origin,
            mountPath = rule.mountPath,
            filesystem = rule.filesystem,
            transformation = transformationDescription(rule),
            metadataSource = rule.metadataSource,
            estimatedBytes = estimatedBytes,
            budgetBytes = maxBytes,
            resolved = rule.resolved && !overBudget && !missingRequired,
            issueSummary = when {
                overBudget -> "Estimated $estimatedBytes B exceeds partition limit $maxBytes B"
                missingRequired -> "Required source partition '${rule.partition}' not present in donor tree"
                else -> rule.notes.takeIf { it.isNotBlank() }
            },
        )
    }

    private fun sourceInventoryFor(
        rule: PartitionRule,
        targetMap: Map<String, FirmwarePartitionInventory>,
        donorMap: Map<String, FirmwarePartitionInventory>,
    ): FirmwarePartitionInventory? = when (rule.origin) {
        PartitionOrigin.TARGET -> targetMap[rule.partition]
        PartitionOrigin.DONOR -> donorMap[rule.partition]
        PartitionOrigin.MERGED -> donorMap[rule.partition] ?: targetMap[rule.partition]
        PartitionOrigin.EXCLUDED, PartitionOrigin.GENERATED -> null
    }

    private fun estimateRowBytes(
        rule: PartitionRule,
        srcInventory: FirmwarePartitionInventory?,
        donorMap: Map<String, FirmwarePartitionInventory>,
    ): Long {
        val base = srcInventory?.sizeBytes ?: 0L
        val foldedExtra = if (rule.partition == "system" &&
            rule.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM
        ) {
            donorMap["system_ext"]?.sizeBytes ?: 0L
        } else {
            0L
        }
        return base + foldedExtra
    }

    private fun transformationDescription(rule: PartitionRule): String {
        val foldRule = rule.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM
        return when {
            rule.origin == PartitionOrigin.EXCLUDED && foldRule ->
                "Folded into /system/system/system_ext"
            rule.partition == "system" && foldRule ->
                "Merge donor system + folded system_ext + symlink"
            rule.origin == PartitionOrigin.TARGET && rule.partition == "vendor" ->
                "Copy target vendor + merge donor sound props"
            else -> "Direct copy (${rule.origin.name})"
        }
    }

    private companion object {
        val DONOR_ORIGINS = setOf(PartitionOrigin.DONOR, PartitionOrigin.MERGED)
        val REQUIRED_DONOR_PARTITIONS = setOf("system", "product")
    }

    private fun checkPartitionBudgetsAndResolution(
        profile: RomPortingProfile,
        plan: List<PartitionPlanRow>,
        findings: MutableList<PortFinding>,
    ) {
        val activeRows = plan.filter { it.origin != PartitionOrigin.EXCLUDED }
        activeRows.filter { !it.resolved }.forEach { row ->
            val budget = row.budgetBytes
            findings += PortFinding(
                id = "unresolved-partition-${row.partition}",
                severity = PortFindingSeverity.BLOCKING,
                category = if (budget != null && row.estimatedBytes > budget) {
                    PortFindingCategory.PARTITION_BUDGET
                } else {
                    PortFindingCategory.PARTITION_PLAN
                },
                title = "Partition '${row.partition}' exceeds budget or is unresolved",
                whatWeInspected = "Partition plan rule for '${row.partition}' (${row.estimatedBytes} B)",
                whatWeFound = row.issueSummary ?: "Unresolved rule for output partition '${row.partition}'.",
                whatYouCanFix = "Resolve origin/budget for '${row.partition}' in Review Partition Plan " +
                    "or debloat oversized apps.",
                affectedPartition = row.partition,
            )
        }

        val superLimit = profile.superGroupSizeBytes ?: profile.superPartitionBytes
        if (superLimit > 0L) {
            val totalBytes = activeRows.sumOf { it.estimatedBytes }
            if (totalBytes > superLimit) {
                val excessMiB = (totalBytes - superLimit) / (1024L * 1024L)
                findings += PortFinding(
                    id = "super-budget-exceeded",
                    severity = PortFindingSeverity.BLOCKING,
                    category = PortFindingCategory.PARTITION_BUDGET,
                    title = "Assembled partitions exceed super group budget",
                    whatWeInspected = "Total active output size ($totalBytes B) vs " +
                        "${profile.superGroupName} limit ($superLimit B)",
                    whatWeFound = "Estimated dynamic sum exceeds ${profile.superGroupName} by $excessMiB MiB.",
                    whatYouCanFix = "Enable debloat/compression optimizations or remove unused APKs " +
                        "to stay within $superLimit B.",
                )
            }
        }
    }
}
