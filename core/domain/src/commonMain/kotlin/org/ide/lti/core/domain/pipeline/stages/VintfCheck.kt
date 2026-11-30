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

import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.model.workspace.ConfigurationSnapshot

enum class VintfStatus(val label: String) {
    COMPATIBLE("Compatible"),
    INCOMPATIBLE("Incompatible"),
    INCOMPLETE("Incomplete"),
    NOT_RUN("Not run"),
}

/** The input to inspect or restore to complete a compatibility check. */
enum class VintfEvidenceKind { ASSEMBLY, PARTITION, FIRMWARE_METADATA, APEX, KERNEL, TOOL, SCAN }

data class VintfEvidence(val message: String, val kind: VintfEvidenceKind)

data class VintfSkuResult(
    val vendorSku: String?,
    val odmSku: String?,
    val status: VintfStatus,
    val provisional: Boolean = false,
)

data class VintfAssessment(
    val status: VintfStatus,
    val evidence: List<VintfEvidence> = emptyList(),
    val androidRelease: String? = null,
    val firstApiLevel: Int? = null,
    val skuResults: List<VintfSkuResult> = emptyList(),
) {
    val missingEvidence: List<String> get() = evidence.map { it.message }
}

/**
 * Whether the system side of work/ meets what the vendor side requires (Android's VINTF), judged by AOSP's own
 * `checkvintf --check-compat` (the vintf-tools group), as AOSP's release tools do before an OTA: HAL formats,
 * versions, interfaces and instances both ways, the framework matrix for the vendor's target FCM level, sepolicy,
 * VNDK, system SDK and kernel requirements. SKU declarations from target-files metadata determine the supported
 * combinations. Named variants inferred from manifests provide provisional results. The scan also checks the
 * SELinux mapping file for the vendor's sepolicy
 * version, without which init cannot build the policy and the phone does not boot.
 */
object VintfCheck {
    /** Not a refusal: what could not be judged. */
    const val NOT_CHECKED: String = "VINTF_NOT_CHECKED"

    /** Build refusals. Missing selected partitions and SELinux mappings cannot be acknowledged. */
    fun refusals(text: String, acknowledgements: Set<String> = emptySet(), scope: String = ""): List<String> {
        val s = sections(text)
        val sepolicyEvidence = listOfNotNull(sepolicy(s))
        val missingPartitions = s.missing
            .filter { it.kind == VintfEvidenceKind.PARTITION }
            .map { "VINTF_PARTITION_MISSING: ${it.message}" }
        val incompatible = mismatches(s, scope)
            .filterNot { it.id in acknowledgements }
            .map { "VINTF_INCOMPATIBLE: [${it.id}] ${it.message}" }
        return sepolicyEvidence + missingPartitions + incompatible
    }

    internal fun acknowledgedMismatches(text: String, acknowledgements: Set<String>, scope: String): List<String> =
        mismatches(sections(text), scope).filter { it.id in acknowledgements }.map { it.message }

    internal fun splitMismatchMessage(text: String): Pair<String?, String> {
        val match = MISMATCH_ID.find(text) ?: return null to text
        return match.groupValues[1] to text.substring(match.range.last + 1)
    }

    internal fun acknowledgementScope(snapshot: ConfigurationSnapshot): String = digestFields(
        snapshot.workspaceId,
        snapshot.profileRevision.toString(),
        snapshot.acquisition.toString(),
        snapshot.extraction.toString(),
        snapshot.assembly.toString(),
        snapshot.customization.toString(),
    )

    private fun digestFields(vararg fields: String): String = CacheKeys.sha256(
        fields.joinToString("") { "${it.length}:$it" },
    )

    private data class Mismatch(val id: String, val message: String)

    private fun mismatches(s: Sections, scope: String): List<Mismatch> =
        s.results.filter { s.confirmsMismatch(it) }.map { result ->
            val reason = result.reason()
            Mismatch(
                digestFields(scope, result.vendorSku.orEmpty(), result.odmSku.orEmpty(), reason),
                "the system does not meet the vendor's VINTF requirements${result.skuLabel()}: $reason. " +
                    "Review the compatibility evidence before building.",
            )
        }

    fun assess(text: String?, exitCode: Int = 0): VintfAssessment {
        if (text == null) {
            return VintfAssessment(
                VintfStatus.NOT_RUN,
                listOf(VintfEvidence("No VINTF checker output was recorded.", VintfEvidenceKind.SCAN)),
            )
        }
        val s = sections(text)
        val missing = missingEvidence(s) + listOfNotNull(
            VintfEvidence("The VINTF input scan stopped (exit $exitCode).", VintfEvidenceKind.SCAN)
                .takeIf { exitCode != 0 },
        )
        val status = when {
            sepolicy(s) != null || s.results.any(s::confirmsMismatch) -> VintfStatus.INCOMPATIBLE
            s.toolMissing || s.notRun != null -> VintfStatus.NOT_RUN
            missing.isNotEmpty() -> VintfStatus.INCOMPLETE
            else -> VintfStatus.COMPATIBLE
        }
        val skuResults = s.results.map { it.assessment(provisional = it.provisional || s.hasMissingPartition) }
        return VintfAssessment(status, missing, s.androidRelease, s.firstApiLevel, skuResults)
    }

    /** What could not be judged, for the Preflight (never a refusal). */
    fun notes(text: String): List<String> = assess(text).missingEvidence.map { "$NOT_CHECKED: $it" }

    private fun missingEvidence(s: Sections): List<VintfEvidence> = buildList {
        addAll(s.missing)
        addAll(skuEvidence(s))
        if (s.notRun == null && s.vendorSepolicy == null) {
            add(
                VintfEvidence(
                    "vendor/etc/selinux/plat_sepolicy_vers.txt is missing or unreadable",
                    VintfEvidenceKind.FIRMWARE_METADATA,
                ),
            )
        }
        if (s.toolMissing) {
            add(VintfEvidence("checkvintf is not installed (Setup > Tools > vintf-tools)", VintfEvidenceKind.TOOL))
        }
        s.notRun?.let { add(VintfEvidence(it, VintfEvidenceKind.ASSEMBLY)) }
        if (!s.toolMissing && s.notRun == null) {
            addAll(kernelAndScanEvidence(s))
        }
    }

    private fun skuEvidence(s: Sections): List<VintfEvidence> = buildList {
        if (s.skuInferred || (!s.hasMissingPartition && s.results.any { it.provisional })) {
            add(
                VintfEvidence(
                    "Some SKU combinations could not be verified from the firmware's META/misc_info.txt. " +
                        "Results for those combinations are provisional.",
                    VintfEvidenceKind.FIRMWARE_METADATA,
                ),
            )
        }
        s.results.filter { it.exit == INCOMPATIBLE_EXIT && !s.confirmsMismatch(it) }.forEach {
            add(
                VintfEvidence(
                    "Provisional SKU mismatch${it.skuLabel()}: ${it.reason()}",
                    if (s.hasMissingPartition) VintfEvidenceKind.PARTITION else VintfEvidenceKind.FIRMWARE_METADATA,
                ),
            )
        }
    }

    private fun kernelAndScanEvidence(s: Sections): List<VintfEvidence> = buildList {
        val kernel = s.kernel
        if (kernel == null) {
            add(VintfEvidence("No kernel check evidence was recorded.", VintfEvidenceKind.KERNEL))
        } else if (!kernel.startsWith("ok ")) {
            add(VintfEvidence("the kernel requirements were not checked: $kernel", VintfEvidenceKind.KERNEL))
        }
        if (s.results.isEmpty()) {
            add(VintfEvidence("checkvintf returned no SKU results.", VintfEvidenceKind.SCAN))
        }
        if (s.completed != s.results.size) {
            add(VintfEvidence("The VINTF check did not record a complete set of results.", VintfEvidenceKind.SCAN))
        }
        s.results.filter { it.exit != 0 && it.exit != INCOMPATIBLE_EXIT }.forEach {
            val reason = it.reason()
            val isMeta = reason.contains("manifest", ignoreCase = true) || reason.contains("matrix", ignoreCase = true)
            val kind = if (isMeta) VintfEvidenceKind.FIRMWARE_METADATA else VintfEvidenceKind.SCAN
            add(VintfEvidence("checkvintf could not finish${it.skuLabel()} (exit ${it.exit}): $reason", kind))
        }
    }

    private fun sepolicy(s: Sections): String? {
        val version = s.vendorSepolicy
        if (s.notRun != null || version == null || version in s.mappings) return null
        return "VINTF_SEPOLICY: vendor's sepolicy is $version but system/etc/selinux/mapping has no $version.cil " +
            "(it has ${s.mappings.sorted().joinToString().ifEmpty { "none" }}): init cannot build the SELinux " +
            "policy and the phone does not boot. The system and vendor images must be of one release"
    }

    private data class Result(
        val vendorSku: String?,
        val odmSku: String?,
        val exit: Int,
        val lines: List<String>,
        val provisional: Boolean,
    ) {
        fun assessment(provisional: Boolean) = VintfSkuResult(
            vendorSku = vendorSku,
            odmSku = odmSku,
            status = when (exit) {
                0 -> VintfStatus.COMPATIBLE
                INCOMPATIBLE_EXIT -> VintfStatus.INCOMPATIBLE
                else -> VintfStatus.INCOMPLETE
            },
            provisional = provisional,
        )

        fun skuLabel(): String {
            val skus = listOfNotNull(
                vendorSku?.let { "vendor SKU $it" },
                odmSku?.let { "ODM SKU $it" },
            )
            return if (skus.isEmpty()) "" else skus.joinToString(prefix = " (", postfix = ")")
        }

        /** checkvintf's error, without its framing ("ERROR: files are incompatible:", a trailing ": Success"). */
        fun reason(): String {
            // On a failed scan the checker often puts the filename in a separate parse diagnostic and ends
            // with a generic "No device manifest" error. Keep that filename so the evidence can be repaired.
            if (exit != INCOMPATIBLE_EXIT) {
                val causes = lines.filter { "VINTF parse error:" in it }
                    .map { it.substringAfter("VINTF parse error:").trim() }
                    .distinct()
                if (causes.isNotEmpty()) return causes.joinToString(" ")
            }
            val error = lines.dropWhile { !it.startsWith("ERROR:") }.ifEmpty { lines }
            return error.joinToString(" ").removePrefix("ERROR:").trim()
                .removePrefix("files are incompatible:").trim().removeSuffix(": Success").trim()
                .ifEmpty { "no reason given" }
        }
    }

    private data class Sections(
        val mappings: Set<String>,
        val vendorSepolicy: String?,
        val toolMissing: Boolean,
        val kernel: String?,
        val results: List<Result>,
        val missing: List<VintfEvidence>,
        val androidRelease: String?,
        val firstApiLevel: Int?,
        val notRun: String?,
        val completed: Int?,
        val skuInferred: Boolean,
    ) {
        val hasMissingPartition: Boolean = missing.any { it.kind == VintfEvidenceKind.PARTITION }

        fun confirmsMismatch(result: Result): Boolean =
            result.exit == INCOMPATIBLE_EXIT && !result.provisional && !hasMissingPartition
    }

    private fun sections(text: String): Sections {
        val blocks = text.split(Regex("(?m)^@@@ ")).filter { it.isNotBlank() }.map { block ->
            block.substringBefore('\n').trim() to block.substringAfter('\n', "").lines()
                .map { it.trim() }.filter { it.isNotEmpty() }
        }
        val map = blocks.toMap()
        val skuInferred = "sku-inferred" in map
        val results = blocks.filter { it.first.startsWith("result ") }.mapNotNull { (head, lines) ->
            val parts = head.removePrefix("result ").split(' ')
            val skus = parts.getOrNull(0)?.split('|')
            val exit = parts.getOrNull(1)?.toIntOrNull()
            if (skus?.size != 2 || exit == null) return@mapNotNull null
            val vendor = decodeSku(skus[0])
            val odm = decodeSku(skus[1])
            val provisional = when (parts.getOrNull(2)) {
                "provisional" -> true
                "confirmed" -> false
                else -> skuInferred && (vendor != null || odm != null)
            }
            Result(vendor, odm, exit, lines, provisional)
        }
        return Sections(
            mappings = map["mapping"].orEmpty().map { it.removeSuffix(".cil") }.toSet(),
            vendorSepolicy = map["vendor-sepolicy"]?.firstOrNull(),
            toolMissing = "tool-missing" in map,
            kernel = blocks.firstOrNull { it.first.startsWith("kernel ") }?.first?.removePrefix("kernel "),
            results = results,
            missing = blocks.mapNotNull { (head, _) ->
                head.takeIf { it.startsWith("missing ") }?.removePrefix("missing ")?.let(::evidence)
            },
            androidRelease = blocks.firstOrNull { it.first.startsWith("android ") }?.first?.removePrefix("android "),
            firstApiLevel = blocks.firstOrNull { it.first.startsWith("first-api ") }
                ?.first?.removePrefix("first-api ")?.toIntOrNull()?.takeIf { it > 0 },
            notRun = blocks.firstOrNull { it.first.startsWith("not-run ") }?.first?.removePrefix("not-run "),
            completed = blocks.lastOrNull { it.first.startsWith("done ") }?.first?.removePrefix("done ")?.toIntOrNull(),
            skuInferred = skuInferred,
        )
    }

    private fun decodeSku(value: String): String? = when (value) {
        "-" -> null
        "%2D" -> "-"
        else -> value
    }

    private fun evidence(line: String): VintfEvidence {
        val kind = when (line.substringBefore('|')) {
            "assembly" -> VintfEvidenceKind.ASSEMBLY
            "partition" -> VintfEvidenceKind.PARTITION
            "firmware" -> VintfEvidenceKind.FIRMWARE_METADATA
            "apex" -> VintfEvidenceKind.APEX
            else -> return VintfEvidence(line, VintfEvidenceKind.SCAN)
        }
        return VintfEvidence(line.substringAfter('|'), kind)
    }

    /** checkvintf's exit when the files are incompatible (EX_DATAERR); 0 is compatible, anything else an error. */
    private const val INCOMPATIBLE_EXIT = 65
    private val MISMATCH_ID = Regex("""^\[([0-9a-f]{64})\] """)
}
