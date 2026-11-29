/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline

import io.ltirom.tooling.core.PipelineCheckStep

/**
 * One unit of work in a stage plan. Plans are pure functions of [StageContext]; every value that
 * is only known at run time (a checksum, an image size, a probe result) enters the context through
 * a step's `resultKey`, after which the orchestrator re-plans the stage and continues.
 */
sealed interface PipelineStep {
    /** Stable, human-readable identity used in run events and for prefix stability checks. */
    val label: String

    /**
     * A single tool invocation executed as a durable run on the execution service.
     *
     * @property resultKey when set, the step's trimmed stdout is stored under this key in
     *   `runtimeValues` (and `"$resultKey.exit"` receives the exit code).
     * @property allowFailure when true a non-zero (or unaccepted) exit does not fail the stage; the
     *   caller reads `"$resultKey.exit"` on re-plan to branch.
     * @property expectStdoutContains every entry must appear in stdout, otherwise the stage fails.
     * @property acceptedExitCodes exit statuses counted as normal step completion (`StepState.COMPLETED`).
     */
    data class Tool(
        val command: StepCommand,
        override val label: String,
        val resultKey: String? = null,
        val allowFailure: Boolean = false,
        val expectStdoutContains: List<String> = emptyList(),
        val acceptedExitCodes: Set<Int> = setOf(0),
    ) : PipelineStep {
        /** A checking tool's step (`test`, `cmp`, `grep`, `pgrep`): its own accepted exit codes come with it. */
        constructor(
            check: PipelineCheckStep,
            label: String,
            resultKey: String? = null,
            allowFailure: Boolean = false,
            expectStdoutContains: List<String> = emptyList(),
        ) : this(check.command, label, resultKey, allowFailure, expectStdoutContains, check.acceptedExitCodes)
    }

    /** Writes Kotlin-generated content to `<workspace>/<relPath>` through the binary upload API. */
    class WriteFile(val relPath: String, val content: ByteArray, override val label: String = "write $relPath") :
        PipelineStep

    /**
     * Writes a product-vendored binary (e.g. the recovery `update-binary`) resolved through
     * [org.ide.lti.core.domain.ports.VendoredFilePort]; the stage fails when it is absent or its
     * pinned digest does not match — nothing is ever substituted.
     */
    data class WriteVendoredFile(
        val relPath: String,
        val resourceId: String,
        override val label: String = "write vendored $resourceId",
    ) : PipelineStep

    /** Reads `<workspace>/<relPath>`, applies [transform], and writes it back. */
    class EditFile(
        val relPath: String,
        val transform: (String) -> String,
        override val label: String = "edit $relPath",
    ) : PipelineStep

    /**
     * Binary search for the smallest AVB partition size whose `--calc_max_image_size` fits the
     * image (contract Stage 5 step 3). Each probe is one `avbtool` call; the result is stored
     * under [resultKey].
     */
    data class AvbSizeSearch(val imageSizeBytes: Long, val resultKey: String, override val label: String) :
        PipelineStep

    /**
     * Work the app itself does, through [HostStepPort] (applying plugin mutation plans to the work tree). Its
     * result is stored under [resultKey]; a result already recorded there (a resumed run) is not redone.
     */
    data class Host(override val label: String, val resultKey: String, val request: HostRequest) : PipelineStep

    /** Pure assertion over the current runtime values; returns a failure message or null. */
    class Check(override val label: String, val verify: (Map<String, String>) -> String?) : PipelineStep
}

/** Result of a synchronous (non-durable) tool call used for quick queries such as `stat`. */
data class ToolResult(val exitCode: Int, val stdout: String, val stderr: String = "")

/** Naming helpers for the runtime-value keys shared between stages and the orchestrator. */
object RuntimeKeys {
    const val RUN_DATE: String = "run.date"
    const val RUN_TIMESTAMP: String = "run.timestamp"

    /** Free bytes on the workspace's disk when the run started and when it succeeded (`RunEstimate`'s disk use). */
    const val DISK_FREE_BEFORE: String = "run.disk.freeBefore"
    const val DISK_FREE_AFTER: String = "run.disk.freeAfter"

    /** The device revision a run was admitted with; a resume refuses a device changed since. */
    const val DEVICE_REVISION: String = "run.device.revision"
    const val ARCHIVE_MIME: String = "firmware.archive.mime"
    const val ARCHIVE_SHA256: String = "firmware.archive.sha256"
    const val ARCHIVE_MD5: String = "firmware.archive.md5"
    const val ARCHIVE_CHECKSUM_STATE: String = "firmware.archive.checksum"
    const val PACKAGE_MANIFEST: String = "package.manifest"
    const val PACKAGE_CHECKSUM_RESULT: String = "package.checksum.result"
    const val PACKAGE_HEADER_HEX: String = "package.header.hex"
    const val EXTRACT_IMAGES: String = "extract.images"
    const val DOWNLOAD_RESUME: String = "firmware.download.resume"
    const val SUPER_MAGIC: String = "firmware.super.magic"
    const val BUILD_PROP: String = "firmware.build.prop"
    const val AVB_PUBKEY_SHA1: String = "keys.avb.pubkey.sha1"
    const val ZIP_SHA256: String = "package.zip.sha256"
    const val ZIP_SIZE: String = "package.zip.size"
    const val ZIP_LISTING: String = "package.zip.listing"
    const val BUILD_COVERAGE: String = "build.coverage"

    fun statLines(partition: String): String = "sidecar.$partition.stat"
    fun selinuxDump(partition: String): String = "sidecar.$partition.selinux"
    fun bootInfo(image: String): String = "boot.$image.info"
    fun bootSize(image: String): String = "boot.$image.size"
    fun kernelInfo(image: String): String = "kernel.$image.info"
    fun imageSize(partition: String): String = "image.$partition.size"
    fun imageSha256(partition: String): String = "image.$partition.sha256"
    fun partitionSize(partition: String): String = "image.$partition.partitionSize"
    fun footerInfo(partition: String): String = "image.$partition.info"

    /** Exit code companion of a [PipelineStep.Tool] result key. */
    fun exitOf(resultKey: String): String = "$resultKey.exit"
}

/** First whitespace-separated token of a `sha256sum`/`sha1sum` line. */
fun String.digestToken(): String = trim().split(Regex("\\s+")).firstOrNull().orEmpty()

/** What a [PipelineStep.Host] asks the app to do; each kind has one executor behind [HostStepPort]. */
interface HostRequest

/** Runs [PipelineStep.Host] requests against a workspace. */
fun interface HostStepPort {
    /** Returns the text stored under the step's result key; throws when the work could not be done. */
    suspend fun run(workspace: org.ide.lti.core.model.workspace.Workspace, request: HostRequest): String
}
