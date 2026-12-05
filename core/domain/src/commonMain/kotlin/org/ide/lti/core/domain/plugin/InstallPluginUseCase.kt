/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.plugin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import org.ide.lti.core.domain.pipeline.configuration.Severity
import org.ide.lti.core.domain.pipeline.configuration.ValidationError
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.model.plugin.Compatibility
import org.ide.lti.core.model.plugin.DependencyRef
import org.ide.lti.core.model.plugin.PayloadEntry
import org.ide.lti.core.model.plugin.TargetSpec
import org.ide.lti.core.model.run.StageId
import java.nio.file.Path

@Serializable
enum class TrustDecision {
    TRUSTED_SIGNATURE,
    TRUSTED_UNVERIFIED,
    UNTRUSTED,
}

/**
 * A package to install: a local path, or an `https://` URL that is downloaded first. [fileSha256] is the sha256 of the
 * downloaded file (as a release lists it), checked before the package is read; [expectedDigest] is the package's own
 * content digest.
 */
data class InstallRequest(
    val sourceLabel: String,
    val expectedDigest: String?,
    val trust: TrustDecision,
    val fileSha256: String? = null,
    /** The `publisher:id` and version the source listed: a package of another identity is refused. */
    val expectedKey: String? = null,
    val expectedVersion: String? = null,
)

sealed interface InstallState {
    data object SourceSelected : InstallState
    data object Downloading : InstallState
    data object Quarantined : InstallState
    data object Verified : InstallState
    data class Installed(val record: InstalledPackage) : InstallState
    data class Failed(val report: ValidationReport) : InstallState
    data object Cancelled : InstallState
}

@Serializable
data class PackageIdentity(val publisher: String, val id: String, val version: String, val contentDigest: String)

val PackageIdentity.key: String
    get() = "$publisher:$id"

data class PackageInspection(
    val identity: PackageIdentity?,
    val hasSignature: Boolean,
    val report: ValidationReport,
    val dependencies: List<DependencyRef> = emptyList(),
    val conflicts: List<DependencyRef> = emptyList(),
    /** The manifest's name and the README's first paragraph, as people see the plugin. */
    val displayName: String = "",
    val summary: String = "",
    /** The devices (and firmwares) the plan is made for; empty means any. */
    val compatibility: List<Compatibility> = emptyList(),
    val targetSpecs: List<TargetSpec> = emptyList(),
    val payloads: List<PayloadEntry> = emptyList(),
)

@Serializable
data class InstalledRecord(
    val identity: PackageIdentity,
    val trust: TrustDecision,
    val enabledInWorkspaces: List<String>,
    val revoked: Boolean,
    val archived: Boolean,
    val dependencies: List<DependencyRef>,
    val conflicts: List<DependencyRef>,
    val displayName: String = "",
    val summary: String = "",
    val payloads: List<PayloadEntry> = emptyList(),
    /** Null when compatibility could not be read; an empty list declares no device restriction. */
    val compatibility: List<Compatibility>? = null,
    val targetSpecs: List<TargetSpec> = emptyList(),
)

val InstalledRecord.key: String
    get() = "${identity.publisher}:${identity.id}"

fun InstalledRecord.toInstalledPackage(): InstalledPackage = InstalledPackage(
    publisher = identity.publisher,
    id = identity.id,
    version = identity.version,
    contentDigest = identity.contentDigest,
    dependencies = dependencies,
    conflicts = conflicts,
    payloads = payloads,
)

interface PluginInstallPort {
    suspend fun quarantine(sourceLabel: String): Path?

    /** Downloads an `https://` package into quarantine; null when that fails or its sha256 is not [fileSha256]. */
    suspend fun download(url: String, fileSha256: String?): Path? = null
    suspend fun inspect(quarantined: Path): PackageInspection
    suspend fun promote(quarantined: Path, identity: PackageIdentity): Boolean
    suspend fun installed(): List<InstalledRecord>
    suspend fun remove(identity: PackageIdentity): Boolean
    suspend fun updateRecord(record: InstalledRecord): Boolean = true

    /** Deletes a quarantined file that will not be installed. */
    suspend fun discard(quarantined: Path) {}
}

class InstallPluginUseCase(private val port: PluginInstallPort) {
    companion object {
        const val INSTALL_NOT_TRUSTED: String = "INSTALL_NOT_TRUSTED"
        const val DIGEST_MISMATCH: String = "DIGEST_MISMATCH"
        const val IDENTITY_MISMATCH: String = "IDENTITY_MISMATCH"
        const val SAME_VERSION_DIFFERENT_CONTENT: String = "SAME_VERSION_DIFFERENT_CONTENT"
        const val INSTALL_REFUSED: String = "INSTALL_REFUSED"
    }

    suspend operator fun invoke(request: InstallRequest): Flow<InstallState> = flow {
        emit(InstallState.SourceSelected)

        if (request.trust == TrustDecision.UNTRUSTED) {
            emit(InstallState.Failed(singleError(request.sourceLabel, "trust", INSTALL_NOT_TRUSTED, "Untrusted")))
            return@flow
        }

        emit(InstallState.Downloading)
        val quarantined = if (request.sourceLabel.startsWith("https://", ignoreCase = true)) {
            port.download(request.sourceLabel, request.fileSha256)
        } else {
            port.quarantine(request.sourceLabel)
        }
        if (quarantined == null) {
            emit(InstallState.Cancelled)
            return@flow
        }

        // A rejected or cancelled package is deleted; a promoted one was moved into the store already.
        try {
            emit(InstallState.Quarantined)
            val inspection = port.inspect(quarantined)
            if (inspection.report.hasBlockingErrors()) {
                emit(InstallState.Failed(inspection.report))
                return@flow
            }

            val identity = inspection.identity ?: run {
                emit(InstallState.Failed(inspection.report))
                return@flow
            }

            identityMismatch(request, identity)?.let {
                emit(InstallState.Failed(singleError(identity.key, "identity", IDENTITY_MISMATCH, it)))
                return@flow
            }

            if (request.expectedDigest != null && request.expectedDigest != identity.contentDigest) {
                val msg = "Package digest mismatch: expected '${request.expectedDigest}', " +
                    "got '${identity.contentDigest}'"
                emit(InstallState.Failed(singleError(identity.key, "expectedDigest", DIGEST_MISMATCH, msg)))
                return@flow
            }

            val existing = port.installed()
            val sameVersionDiffDigest = existing.firstOrNull {
                it.identity.publisher == identity.publisher &&
                    it.identity.id == identity.id &&
                    it.identity.version == identity.version &&
                    it.identity.contentDigest != identity.contentDigest
            }
            if (sameVersionDiffDigest != null) {
                val msg = "Package '${identity.key}' version '${identity.version}' already installed " +
                    "with different digest"
                val report = singleError(identity.key, "contentDigest", SAME_VERSION_DIFFERENT_CONTENT, msg)
                emit(InstallState.Failed(report))
                return@flow
            }

            emit(InstallState.Verified)
            val promoted = port.promote(quarantined, identity)
            if (!promoted) {
                val msg = "Store refused package promotion for '${identity.key}'"
                emit(InstallState.Failed(singleError(identity.key, "promote", INSTALL_REFUSED, msg)))
                return@flow
            }

            val record = InstalledPackage(
                publisher = identity.publisher,
                id = identity.id,
                version = identity.version,
                contentDigest = identity.contentDigest,
                dependencies = inspection.dependencies,
                conflicts = inspection.conflicts,
                payloads = inspection.payloads,
            )
            emit(InstallState.Installed(record))
        } finally {
            port.discard(quarantined)
        }
    }

    /** Why the package is not the one the source listed, or null when it is (or nothing was listed). */
    private fun identityMismatch(request: InstallRequest, identity: PackageIdentity): String? {
        val wrongKey = request.expectedKey != null && request.expectedKey != identity.key
        val wrongVersion = request.expectedVersion != null && request.expectedVersion != identity.version
        return if (wrongKey || wrongVersion) {
            "The source lists ${request.expectedKey} ${request.expectedVersion}, but the package is " +
                "${identity.key} ${identity.version}"
        } else {
            null
        }
    }

    private fun singleError(objectId: String, fieldPath: String, code: String, message: String): ValidationReport =
        ValidationReport(
            errors = listOf(
                ValidationError(
                    stageId = StageId.MODULE_APPLICATION,
                    objectId = objectId,
                    fieldPath = fieldPath,
                    code = code,
                    severity = Severity.ERROR,
                    message = message,
                ),
            ),
        )
}
