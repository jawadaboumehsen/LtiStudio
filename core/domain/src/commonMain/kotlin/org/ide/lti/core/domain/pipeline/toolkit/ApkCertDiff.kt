/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.pipeline.toolkit

import kotlinx.serialization.Serializable

/** One X.509 signing certificate discovered inside an APK's v1 JAR block or v2/v3 APK Signing Block. */
@Serializable
data class ApkCertificateInfo(val scheme: String, val sha256: String, val subject: String, val issuer: String)

/** Parsed signing posture of a single APK file. */
@Serializable
data class ApkSignatureReport(
    val schemes: List<String> = emptyList(),
    val certificates: List<ApkCertificateInfo> = emptyList(),
) {
    val isSigned: Boolean get() = schemes.isNotEmpty() || certificates.isNotEmpty()
    val fingerprints: Set<String> get() = certificates.map { it.sha256.lowercase() }.toSet()
}

/** Side-by-side comparison of APK signing schemes and X.509 certificates between stock and build. */
@Serializable
data class ApkSignatureDiff(
    val left: ApkSignatureReport,
    val right: ApkSignatureReport,
    val schemesChanged: Boolean,
    val certificatesChanged: Boolean,
    val summary: String,
) {
    val hasSecurityChange: Boolean get() = certificatesChanged || !right.isSigned
}

/**
 * Extracts v1 (JAR PKCS#7) and v2/v3 (APK Signature Scheme Block) certificates using only
 * Python 3 standard library and `openssl`, and compares signing identity across two APK revisions.
 */
object ApkCertInspector {
    fun parseReport(output: String): ApkSignatureReport {
        val schemes = linkedSetOf<String>()
        val certs = mutableListOf<ApkCertificateInfo>()
        output.lineSequence().forEach { line ->
            val parts = line.split('\t')
            when (parts.firstOrNull()) {
                "scheme" -> parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let(schemes::add)
                "cert" -> if (parts.size >= 5) {
                    certs += ApkCertificateInfo(
                        scheme = parts[1].trim(),
                        sha256 = parts[2].trim().lowercase(),
                        subject = parts[3].trim(),
                        issuer = parts[4].trim(),
                    )
                }
            }
        }
        return ApkSignatureReport(
            schemes = schemes.sorted(),
            certificates = certs.sortedWith(compareBy({ it.scheme }, { it.sha256 })),
        )
    }

    fun diff(left: ApkSignatureReport, right: ApkSignatureReport): ApkSignatureDiff {
        val schemesChanged = left.schemes.toSet() != right.schemes.toSet()
        val certsChanged = left.fingerprints != right.fingerprints
        val summary = when {
            !left.isSigned && !right.isSigned -> "Both APKs are unsigned."
            !right.isSigned -> "Removed signature on B (unsigned APK)."
            !left.isSigned -> "Added signature on B (${right.schemes.joinToString()})."
            certsChanged -> {
                val aShort = left.fingerprints.joinToString { it.take(12) }
                val bShort = right.fingerprints.joinToString { it.take(12) }
                "Signing certificate changed ($aShort -> $bShort)."
            }
            schemesChanged -> {
                val aSchemes = left.schemes.joinToString()
                val bSchemes = right.schemes.joinToString()
                "Same signing key; scheme changed ($aSchemes -> $bSchemes)."
            }
            else -> "Identical signing certificate (${right.schemes.joinToString()})."
        }
        return ApkSignatureDiff(
            left = left,
            right = right,
            schemesChanged = schemesChanged,
            certificatesChanged = certsChanged,
            summary = summary,
        )
    }
}
