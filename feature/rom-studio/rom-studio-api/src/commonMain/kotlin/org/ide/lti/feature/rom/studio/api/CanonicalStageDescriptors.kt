/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.api

import org.ide.lti.core.model.run.StageId

/**
 * Canonical contract descriptors for all eight ROM Setup Studio pipeline stages.
 */
object CanonicalStageDescriptors {
    /**
     * The panes the Simple Studio view shows (each stage's first pane among them, so a stage always opens on one).
     * The others stay reachable by a link that opens them, and their settings still apply.
     */
    val SIMPLE: Set<String> = setOf(
        "source", "integrity",
        "archive-layout",
        "work-trees", "build-properties",
        "inventory", "remove-selections", "risk-review", "results",
        "module-catalog", "enabled-ordered-modules", "conflicts",
        "images", "compression", "avb-keys", "package-signing", "output-naming",
        "release-identity", "changelog", "manifest-preview",
        "provider", "release-repository-and-tag", "publish-review-and-recovery",
    )

    /** The panes of [stage] that a view shows: all, or in [simple] the main ones plus [openId] when one is open. */
    fun visible(stage: StageDescriptor, simple: Boolean, openId: String?): List<StudioSubobject> =
        stage.subobjects.filter { !simple || it.id.value in SIMPLE || it.id.value == openId }

    val ACQUIRE: StageDescriptor = StageDescriptor(
        stageId = StageId.FIRMWARE_ACQUISITION,
        title = "Acquire",
        iconKey = StudioIconKey.ACQUIRE,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("source"), "Source"),
            StudioSubobject(StudioSubobjectId("firmware-baseline"), "Firmware baseline"),
            StudioSubobject(StudioSubobjectId("existing-archives"), "Existing archives"),
            StudioSubobject(StudioSubobjectId("download-policy"), "Download policy"),
            StudioSubobject(StudioSubobjectId("integrity"), "Integrity"),
        ),
    )

    val EXTRACT: StageDescriptor = StageDescriptor(
        stageId = StageId.FIRMWARE_EXTRACTION,
        title = "Extract",
        iconKey = StudioIconKey.EXTRACT,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("archive-layout"), "Archive layout"),
            StudioSubobject(StudioSubobjectId("dynamic-partitions"), "Dynamic partitions"),
            StudioSubobject(StudioSubobjectId("boot-partitions"), "Boot partitions"),
            StudioSubobject(StudioSubobjectId("slot"), "Slot"),
            StudioSubobject(StudioSubobjectId("filesystem-handling"), "Filesystem handling"),
        ),
    )

    val ASSEMBLE: StageDescriptor = StageDescriptor(
        stageId = StageId.WORK_TREE_ASSEMBLY,
        title = "Assemble",
        iconKey = StudioIconKey.ASSEMBLE,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("work-trees"), "Work trees"),
            StudioSubobject(StudioSubobjectId("image-browser"), "Image browser"),
            StudioSubobject(StudioSubobjectId("image-conversion"), "Image conversion"),
            StudioSubobject(StudioSubobjectId("system-ext-handling"), "system_ext handling"),
            StudioSubobject(StudioSubobjectId("boot-preparation"), "Boot preparation"),
            StudioSubobject(StudioSubobjectId("aot-cleanup"), "AOT cleanup"),
            StudioSubobject(StudioSubobjectId("build-properties"), "Build properties"),
            StudioSubobject(StudioSubobjectId("mount-table"), "Mount table"),
        ),
    )

    val DEBLOAT: StageDescriptor = StageDescriptor(
        stageId = StageId.DEBLOAT,
        title = "Debloat",
        iconKey = StudioIconKey.DEBLOAT,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("inventory"), "Inventory"),
            StudioSubobject(StudioSubobjectId("app-map"), "App map"),
            StudioSubobject(StudioSubobjectId("remove-selections"), "Remove selections"),
            StudioSubobject(StudioSubobjectId("keep-rules"), "Keep rules"),
            StudioSubobject(StudioSubobjectId("risk-review"), "Risk review"),
            StudioSubobject(StudioSubobjectId("results"), "Results"),
        ),
    )

    val PATCH: StageDescriptor = StageDescriptor(
        stageId = StageId.MODULE_APPLICATION,
        title = "Patches and Mods",
        iconKey = StudioIconKey.PATCH,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("module-catalog"), "Module catalog"),
            StudioSubobject(StudioSubobjectId("enabled-ordered-modules"), "Enabled ordered modules"),
            StudioSubobject(StudioSubobjectId("file-changes"), "File changes"),
            StudioSubobject(StudioSubobjectId("text-patches"), "Text patches"),
            StudioSubobject(StudioSubobjectId("property-patches"), "Property patches"),
            StudioSubobject(StudioSubobjectId("conflicts"), "Conflicts"),
            StudioSubobject(StudioSubobjectId("scripts"), "Scripts"),
            StudioSubobject(StudioSubobjectId("deodex"), "Deodex"),
            StudioSubobject(StudioSubobjectId("package-editor"), "APK and JAR"),
            StudioSubobject(StudioSubobjectId("library-patch"), "Library patch"),
            StudioSubobject(StudioSubobjectId("config-files"), "Configuration files"),
            StudioSubobject(StudioSubobjectId("compare"), "Compare"),
            StudioSubobject(StudioSubobjectId("samsung-csc"), "Samsung CSC"),
        ),
    )

    val BUILD: StageDescriptor = StageDescriptor(
        stageId = StageId.BUILD_FLASHABLE_ZIP,
        title = "Build and Sign",
        iconKey = StudioIconKey.BUILD,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("images"), "Images"),
            StudioSubobject(StudioSubobjectId("compression"), "Compression"),
            StudioSubobject(StudioSubobjectId("partition-layout"), "Partition layout"),
            StudioSubobject(StudioSubobjectId("flashable-members"), "Flashable members"),
            StudioSubobject(StudioSubobjectId("avb-keys"), "AVB keys"),
            StudioSubobject(StudioSubobjectId("package-signing"), "Package signing"),
            StudioSubobject(StudioSubobjectId("output-naming"), "Output naming"),
            StudioSubobject(StudioSubobjectId("extra-packages"), "Extra packages"),
            StudioSubobject(StudioSubobjectId("coverage"), "Coverage"),
        ),
    )

    val METADATA: StageDescriptor = StageDescriptor(
        stageId = StageId.GENERATE_OTA_MANIFEST,
        title = "Release Metadata",
        iconKey = StudioIconKey.METADATA,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("release-identity"), "Release identity"),
            StudioSubobject(StudioSubobjectId("ota-url"), "OTA URL"),
            StudioSubobject(StudioSubobjectId("changelog"), "Changelog"),
            StudioSubobject(StudioSubobjectId("compatibility"), "Compatibility"),
            StudioSubobject(StudioSubobjectId("manifest-preview"), "Manifest preview"),
        ),
    )

    val PUBLISH: StageDescriptor = StageDescriptor(
        stageId = StageId.PUBLISH_RELEASE,
        title = "Publish ROM",
        iconKey = StudioIconKey.PUBLISH,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("provider"), "Provider"),
            StudioSubobject(StudioSubobjectId("release-repository-and-tag"), "Release repository and tag"),
            StudioSubobject(StudioSubobjectId("split-assets"), "Split assets"),
            StudioSubobject(StudioSubobjectId("credentials"), "Credentials"),
            StudioSubobject(StudioSubobjectId("ota-manifest"), "OTA manifest"),
            StudioSubobject(StudioSubobjectId("retention"), "Retention"),
            StudioSubobject(StudioSubobjectId("verification"), "Verification"),
            StudioSubobject(StudioSubobjectId("publish-review-and-recovery"), "Review and publish"),
        ),
    )

    val PORT_COMPARE: StageDescriptor = StageDescriptor(
        stageId = StageId.PORT_COMPARE_COMPATIBILITY,
        title = "Compare Compatibility",
        iconKey = StudioIconKey.EXTRACT,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("port-compatibility"), "ABI, layout & VINTF"),
            StudioSubobject(StudioSubobjectId("port-sku-selection"), "Vendor & ODM SKUs"),
            StudioSubobject(StudioSubobjectId("port-findings"), "Findings & fixes"),
        ),
    )

    val PORT_PARTITION_PLAN: StageDescriptor = StageDescriptor(
        stageId = StageId.PORT_REVIEW_PARTITION_PLAN,
        title = "Review Partition Plan",
        iconKey = StudioIconKey.ASSEMBLE,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("port-partitions"), "Output partition rules"),
            StudioSubobject(StudioSubobjectId("port-system-ext"), "system_ext layout rule"),
        ),
    )

    val PORT_ADAPT: StageDescriptor = StageDescriptor(
        stageId = StageId.PORT_ADAPT,
        title = "Adaptations",
        iconKey = StudioIconKey.PATCH,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("port-adapt-order"), "Adaptation sequence"),
            StudioSubobject(StudioSubobjectId("port-custom-overrides"), "Optional customizations"),
        ),
    )

    val PORT_VALIDATE: StageDescriptor = StageDescriptor(
        stageId = StageId.PORT_VALIDATE,
        title = "Validate Port",
        iconKey = StudioIconKey.BUILD,
        subobjects = listOf(
            StudioSubobject(StudioSubobjectId("port-vintf-sku"), "SKU & VINTF gate"),
            StudioSubobject(StudioSubobjectId("port-device-evidence"), "Package & device evidence"),
        ),
    )

    val ALL: List<StageDescriptor> = listOf(
        ACQUIRE,
        EXTRACT,
        ASSEMBLE,
        DEBLOAT,
        PATCH,
        BUILD,
        METADATA,
        PUBLISH,
    )

    val PORTING_ALL: List<StageDescriptor> = listOf(
        ACQUIRE,
        EXTRACT,
        PORT_COMPARE,
        PORT_PARTITION_PLAN,
        ASSEMBLE,
        PORT_ADAPT,
        PORT_VALIDATE,
        BUILD,
        PUBLISH,
    )

    private val byStageId: Map<StageId, StageDescriptor> = (ALL + PORTING_ALL).associateBy { it.stageId }

    fun descriptorsFor(workflowKind: org.ide.lti.core.model.profile.WorkspaceWorkflowKind): List<StageDescriptor> =
        when (workflowKind) {
            org.ide.lti.core.model.profile.WorkspaceWorkflowKind.ROM_MODDING -> ALL
            org.ide.lti.core.model.profile.WorkspaceWorkflowKind.ROM_PORTING -> PORTING_ALL
        }

    fun descriptorFor(stageId: StageId): StageDescriptor? = byStageId[stageId]

    fun owningStage(subobjectId: StudioSubobjectId): StageDescriptor? =
        ALL.firstOrNull { it.subobject(subobjectId) != null }

    fun subobject(subobjectId: StudioSubobjectId): StudioSubobject? =
        ALL.firstNotNullOfOrNull { it.subobject(subobjectId) }
}
