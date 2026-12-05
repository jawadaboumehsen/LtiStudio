/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.studio

import org.ide.lti.core.domain.pipeline.configuration.Severity
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.model.profile.BootQualificationStatus
import org.ide.lti.core.model.profile.PortFindingSeverity
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.Workspace

/**
 * Porting-specific readiness card and next-action mapping delegated from [WorkspaceOverviewMapper].
 */
internal object PortingOverviewMapper {

    fun readinessItems(
        workspace: Workspace,
        validationReport: ValidationReport,
        signingItem: ReadinessItemUi,
    ): List<ReadinessItemUi> = listOf(
        resolveCompareItem(workspace),
        resolvePartitionItem(workspace),
        resolveAdaptValidateItem(workspace),
        signingItem,
        resolvePublicationItem(validationReport),
    )

    fun resolveNextAction(
        workspace: Workspace,
        readinessItems: List<ReadinessItemUi>,
        hasTargetBinding: Boolean,
        built: Boolean,
    ): WorkspaceActionUi? {
        val port = workspace.portingState
        val report = port?.latestReport
        val unresolvedItem = readinessItems
            .filter { it.reviewRequired && it.action != null }
            .minByOrNull { it.priority }
        return when {
            report == null || !report.packagingAllowed ->
                WorkspaceActionUi.OpenStage(StageId.PORT_COMPARE_COMPATIBILITY)
            port.approvedPartitionPlan.isEmpty() ->
                WorkspaceActionUi.OpenStage(StageId.PORT_REVIEW_PARTITION_PLAN)
            port.assembledTreeDigest.isNullOrBlank() ->
                WorkspaceActionUi.OpenStage(StageId.PORT_ADAPT)
            !hasTargetBinding ->
                WorkspaceActionUi.OpenWorkspaceSection(WorkspaceSection.TargetProfile)
            unresolvedItem != null -> unresolvedItem.action
            built -> WorkspaceActionUi.OpenStage(StageId.PUBLISH_RELEASE, "publish-review-and-recovery")
            else -> WorkspaceActionUi.OpenStage(StageId.PORT_VALIDATE)
        }
    }

    private fun resolveCompareItem(workspace: Workspace): ReadinessItemUi {
        val port = workspace.portingState
        val report = port?.latestReport
        val firstBlocking = report?.findings?.firstOrNull { it.severity == PortFindingSeverity.BLOCKING }
        val firstWarning = report?.findings?.firstOrNull { it.severity == PortFindingSeverity.WARNING }
        return when {
            report == null -> ReadinessItemUi(
                id = ReadinessId.SOURCE,
                title = "Compare & SKUs",
                contextLabel = "Port step 01",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Needs analysis",
                description = "Select target & donor trees and run compatibility check.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_COMPARE_COMPATIBILITY),
                reviewRequired = true,
                priority = PRIORITY_SOURCE_BLOCKING,
            )
            !report.packagingAllowed || report.blockingCount > 0 -> ReadinessItemUi(
                id = ReadinessId.SOURCE,
                title = "Compare & SKUs",
                contextLabel = "Port step 01",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Blocked",
                description = firstBlocking?.title ?: "Compatibility check blocked.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_COMPARE_COMPATIBILITY),
                reviewRequired = true,
                priority = PRIORITY_SOURCE_ERROR,
            )
            report.warningCount > 0 -> ReadinessItemUi(
                id = ReadinessId.SOURCE,
                title = "Compare & SKUs",
                contextLabel = "Port step 01",
                severity = ReadinessSeverity.Warning,
                statusLabel = "Checked (${report.warningCount} warning)",
                description = firstWarning?.title ?: "Warnings recorded.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_COMPARE_COMPATIBILITY),
                reviewRequired = false,
                priority = PRIORITY_SOURCE_WARNING,
            )
            else -> ReadinessItemUi(
                id = ReadinessId.SOURCE,
                title = "Compare & SKUs",
                contextLabel = "Port step 01",
                severity = ReadinessSeverity.Ready,
                statusLabel = "Compatible",
                description = "SKU ${port.selectedVendorSku.orEmpty()}/${port.selectedOdmSku.orEmpty()} verified.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_COMPARE_COMPATIBILITY),
                reviewRequired = false,
                priority = PRIORITY_DEFAULT_READY,
            )
        }
    }

    private fun resolvePartitionItem(workspace: Workspace): ReadinessItemUi {
        val port = workspace.portingState
        val plan = port?.approvedPartitionPlan.orEmpty()
        val overflow = port?.latestReport?.findings?.any {
            it.severity == PortFindingSeverity.BLOCKING && it.id.contains("budget", ignoreCase = true)
        } == true
        return when {
            plan.isEmpty() -> ReadinessItemUi(
                id = ReadinessId.DEBLOAT,
                title = "Partition plan",
                contextLabel = "Port step 02",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Needs approval",
                description = "Review and approve partition mapping and layout rules.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_REVIEW_PARTITION_PLAN),
                reviewRequired = true,
                priority = PRIORITY_DEBLOAT_ERROR,
            )
            overflow -> ReadinessItemUi(
                id = ReadinessId.DEBLOAT,
                title = "Partition plan",
                contextLabel = "Port step 02",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Over budget",
                description = "Assembled partitions exceed the super budget.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_REVIEW_PARTITION_PLAN),
                reviewRequired = true,
                priority = PRIORITY_DEBLOAT_ERROR,
            )
            else -> ReadinessItemUi(
                id = ReadinessId.DEBLOAT,
                title = "Partition plan",
                contextLabel = "Port step 02",
                severity = ReadinessSeverity.Ready,
                statusLabel = "Approved (${plan.size} rules)",
                description = "Partition origins and size budgets approved.",
                action = WorkspaceActionUi.OpenStage(StageId.PORT_REVIEW_PARTITION_PLAN),
                reviewRequired = false,
                priority = PRIORITY_DEFAULT_READY,
            )
        }
    }

    private fun resolveAdaptValidateItem(workspace: Workspace): ReadinessItemUi {
        val port = workspace.portingState
        val assembled = !port?.assembledTreeDigest.isNullOrBlank()
        val bootQualified = port?.bootQualification == BootQualificationStatus.DEVICE_QUALIFIED ||
            port?.recordedEvidence?.any { it.bootQualification == BootQualificationStatus.DEVICE_QUALIFIED } == true
        val stage = if (assembled) StageId.PORT_VALIDATE else StageId.PORT_ADAPT
        return when {
            !assembled -> ReadinessItemUi(
                id = ReadinessId.PATCHES,
                title = "Adapt & validate",
                contextLabel = "Port step 03–04",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Not assembled",
                description = "Run ordered adaptations to assemble the port work tree.",
                action = WorkspaceActionUi.OpenStage(stage),
                reviewRequired = true,
                priority = PRIORITY_PATCHES_ERROR,
            )
            bootQualified -> ReadinessItemUi(
                id = ReadinessId.PATCHES,
                title = "Adapt & validate",
                contextLabel = "Port step 03–04",
                severity = ReadinessSeverity.Ready,
                statusLabel = "Boot verified",
                description = "Package verified and device boot qualification recorded.",
                action = WorkspaceActionUi.OpenStage(stage),
                reviewRequired = false,
                priority = PRIORITY_DEFAULT_READY,
            )
            else -> ReadinessItemUi(
                id = ReadinessId.PATCHES,
                title = "Adapt & validate",
                contextLabel = "Port step 03–04",
                severity = ReadinessSeverity.Ready,
                statusLabel = if (port.packageVerified) {
                    "Package verified · Boot unverified"
                } else {
                    "Assembled · Boot unverified"
                },
                description = workspace.readinessSummary ?: "Tree assembled; run validation or record device checks.",
                action = WorkspaceActionUi.OpenStage(stage),
                reviewRequired = false,
                priority = PRIORITY_DEFAULT_READY,
            )
        }
    }

    private fun resolvePublicationItem(validationReport: ValidationReport): ReadinessItemUi {
        val errors = validationReport.errors.filter {
            it.stageId == StageId.PUBLISH_RELEASE || it.fieldPath.startsWith("publish")
        }
        val firstError = errors.firstOrNull { it.severity == Severity.ERROR }
        return if (firstError != null) {
            ReadinessItemUi(
                id = ReadinessId.PUBLICATION,
                title = "Publication",
                contextLabel = "Port step 07",
                severity = ReadinessSeverity.Blocking,
                statusLabel = "Publish error",
                description = firstError.message,
                action = WorkspaceActionUi.OpenStage(StageId.PUBLISH_RELEASE),
                reviewRequired = true,
                priority = PRIORITY_PUBLICATION_ERROR,
            )
        } else {
            ReadinessItemUi(
                id = ReadinessId.PUBLICATION,
                title = "Publication",
                contextLabel = "Port step 07",
                severity = ReadinessSeverity.Neutral,
                statusLabel = "Optional until validated",
                description = "Validate port and package before publishing.",
                action = WorkspaceActionUi.OpenStage(StageId.PUBLISH_RELEASE),
                reviewRequired = false,
                priority = PRIORITY_DEFAULT_READY,
            )
        }
    }
}
