/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.patch

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.ide.lti.core.common.utils.atomicMove
import org.ide.lti.core.domain.pipeline.CacheKeys
import org.ide.lti.core.domain.pipeline.configuration.Severity
import org.ide.lti.core.domain.pipeline.configuration.ValidationError
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.domain.plugin.ConcreteMutationPlan
import org.ide.lti.core.domain.plugin.ConcreteOperation
import org.ide.lti.core.domain.plugin.EffectKind
import org.ide.lti.core.domain.plugin.FileMutationCodes
import org.ide.lti.core.domain.plugin.FileMutationPort
import org.ide.lti.core.domain.plugin.MutationContext
import org.ide.lti.core.domain.plugin.MutationEffect
import org.ide.lti.core.domain.plugin.MutationOutcome
import org.ide.lti.core.domain.plugin.PluginPackagePolicy
import org.ide.lti.core.domain.plugin.edit.EditResult
import org.ide.lti.core.domain.plugin.edit.FileEdits
import org.ide.lti.core.model.run.StageId
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Filesystem mutation adapter executing concrete mutation operations on a staged ROM work tree.
 *
 * Pure file I/O operations are performed using [java.nio.file]. All file streaming and hashing operations
 * operate in 8 MiB chunks ([PluginPackagePolicy.TRANSFER_CHUNK_BYTES]), avoiding whole-file allocations in memory.
 * Property and text patches are rewritten atomically using temporary files and atomic moves.
 *
 * Sidecar files (fs_config and file_context) are not edited directly by this adapter; downstream debloat
 * and work tree assembly stages own sidecar synchronization. This adapter only reports their paths in
 * [MutationEffect.sidecarUpdates] so callers can act.
 */
@Suppress("LargeClass", "TooManyFunctions")
class FileMutationAdapter(private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : FileMutationPort {

    override suspend fun preview(plan: ConcreteMutationPlan, ctx: MutationContext, assetRoot: String): MutationOutcome =
        withContext(ioDispatcher) {
            previewWith(plan, ctx, assetRoot, mutableMapOf())
        }

    override suspend fun previewAfter(
        plan: ConcreteMutationPlan,
        ctx: MutationContext,
        assetRoot: String,
        staged: MutableMap<String, String>,
    ): MutationOutcome = withContext(ioDispatcher) {
        val paths = staged.mapKeys { Path.of(it.key) }.toMutableMap()
        val outcome = previewWith(plan, ctx, assetRoot, paths)
        staged.putAll(paths.mapKeys { it.key.toString() })
        outcome
    }

    private fun previewWith(
        plan: ConcreteMutationPlan,
        ctx: MutationContext,
        assetRoot: String,
        staged: MutableMap<Path, String>,
    ): MutationOutcome = when (val checked = check(plan, ctx, assetRoot, staged)) {
        is CheckedPlan.Refused -> MutationOutcome.Refused(checked.report)

        is CheckedPlan.Ready -> MutationOutcome.Applied(
            checked.operations.map { computeEffect(it.operation, it.path, it.partitionRoot) },
        )
    }

    /**
     * Applies in plan order, re-checking each operation immediately before its write. A failure part way
     * through leaves the earlier writes in place: callers run this against a private staging copy of a
     * checkpoint and discard that copy on refusal - nothing mutates an upstream tree.
     */
    override suspend fun apply(plan: ConcreteMutationPlan, ctx: MutationContext, assetRoot: String): MutationOutcome =
        withContext(ioDispatcher) {
            yield()
            val ready = when (val checked = check(plan, ctx, assetRoot)) {
                is CheckedPlan.Refused -> return@withContext MutationOutcome.Refused(checked.report)
                is CheckedPlan.Ready -> checked.operations
            }
            val effects = mutableListOf<MutationEffect>()
            val recheckFailure = ready.firstNotNullOfOrNull { op ->
                yield()
                // Right before it writes, the edit meets the file as the earlier writes left it on disk.
                val recheck = validateOperation(op.operation, ctx, assetRoot, mutableMapOf())
                if (recheck.isNotEmpty()) {
                    recheck
                } else {
                    effects += computeEffect(op.operation, op.path, op.partitionRoot)
                    executeOperation(op.operation, op.path, assetRoot)
                    null
                }
            }
            recheckFailure
                ?.let { MutationOutcome.Refused(ValidationReport(errors = it)) }
                ?: MutationOutcome.Applied(effects)
        }

    private fun ConcreteOperation.isInPlaceEdit(): Boolean = this is ConcreteOperation.PropertyPatch ||
        this is ConcreteOperation.TextPatch ||
        this is ConcreteOperation.BinaryPatch

    private data class PlannedOperation(val operation: ConcreteOperation, val path: Path, val partitionRoot: Path)

    private sealed interface CheckedPlan {
        data class Ready(val operations: List<PlannedOperation>) : CheckedPlan
        data class Refused(val report: ValidationReport) : CheckedPlan
    }

    /** Resolves and validates every operation once; two operations writing one path is a plan-level refusal. */
    private fun check(
        plan: ConcreteMutationPlan,
        ctx: MutationContext,
        assetRoot: String,
        // A file's text after the earlier edits: an edit is checked against what it will really meet.
        staged: MutableMap<Path, String> = mutableMapOf(),
    ): CheckedPlan {
        val errors = mutableListOf<ValidationError>()
        val planned = mutableListOf<PlannedOperation>()
        val seenPaths = mutableMapOf<Path, ConcreteOperation>()

        for (op in plan.operations) {
            val opErrors = validateOperation(op, ctx, assetRoot, staged)
            errors += opErrors
            val resolvedPath = resolveOperationPath(op, ctx)
            if (opErrors.isEmpty() && resolvedPath is ResolvedTarget.Valid) {
                stageWrite(op, resolvedPath.path, assetRoot, staged)
            }
            when (val resolved = resolvedPath) {
                is ResolvedTarget.Invalid -> Unit

                // already reported by validateOperation
                is ResolvedTarget.Valid -> {
                    val owner = seenPaths.put(resolved.path, op)
                    // Several property/text edits of one file compose (each is re-checked right before it writes).
                    if (owner != null && !(owner.isInPlaceEdit() && op.isInPlaceEdit())) {
                        errors += ValidationError(
                            stageId = StageId.MODULE_APPLICATION,
                            objectId = op.id,
                            fieldPath = op.targetPartitionPath().relativePath,
                            code = FileMutationCodes.OVERLAPPING_MUTATION,
                            severity = Severity.ERROR,
                            message = "Operation '${op.id}' targets same path '${resolved.path}' as '${owner.id}'",
                        )
                    }
                    planned += PlannedOperation(op, resolved.path, resolved.partitionRoot)
                }
            }
        }
        return if (errors.isEmpty()) CheckedPlan.Ready(planned) else CheckedPlan.Refused(ValidationReport(errors))
    }

    /**
     * What a copy or replace leaves at [target], for the edits after it (of this plan or a later one): the asset's
     * text when it is small text, else [UNREAD] (they cannot be checked against it, and are not refused for it).
     */
    private fun stageWrite(op: ConcreteOperation, target: Path, assetRoot: String, staged: MutableMap<Path, String>) {
        val asset = when (op) {
            is ConcreteOperation.Copy -> op.source.path
            is ConcreteOperation.Replace -> op.source.path
            is ConcreteOperation.Delete -> {
                staged.keys.filter { it.startsWith(target) }.forEach { staged[it] = DELETED }
                staged[target] = DELETED
                return
            }
            else -> return
        }
        val bytes = runCatching { Files.readAllBytes(Path.of(assetRoot).resolve(asset).normalize()) }.getOrNull()
        staged[target] = if (bytes != null && bytes.size <= STAGED_TEXT_LIMIT && 0.toByte() !in bytes) {
            bytes.decodeToString()
        } else {
            UNREAD
        }
    }

    /** Whether [path] is there after the earlier operations: deleted, written by a copy, or on disk. */
    private fun existsAfter(path: Path, staged: Map<Path, String>, allowDirectory: Boolean = false): Boolean {
        var cursor: Path? = path
        var resolved: Boolean? = null
        while (cursor != null && resolved == null) {
            when (staged[cursor]) {
                DELETED -> resolved = false
                null -> cursor = cursor.parent
                else -> resolved = cursor == path
            }
        }
        return resolved ?: if (allowDirectory) {
            Files.exists(path, LinkOption.NOFOLLOW_LINKS)
        } else {
            Files.isRegularFile(path)
        }
    }

    /** [path]'s sha256 after the earlier operations; null when an earlier copy left content that was not read. */
    private fun shaAfter(path: Path, staged: Map<Path, String>): String? = when (val state = staged[path]) {
        null -> sha256Of(path)
        UNREAD, DELETED -> null
        else -> if (state.startsWith(BINARY_PREFIX)) {
            sha256Bytes(java.util.Base64.getDecoder().decode(state.removePrefix(BINARY_PREFIX)))
        } else {
            CacheKeys.sha256(state)
        }
    }

    private fun validateOperation(
        op: ConcreteOperation,
        ctx: MutationContext,
        assetRoot: String,
        staged: MutableMap<Path, String>,
    ): List<ValidationError> = when (op) {
        is ConcreteOperation.ApkJarPatch -> unsupported(op.id, op.target.relativePath, "ApkJarPatch", "T059")
        is ConcreteOperation.Copy -> validateCopy(op, ctx, assetRoot)
        is ConcreteOperation.Replace -> validateReplace(op, ctx, assetRoot, staged)
        is ConcreteOperation.Delete -> validateDelete(op, ctx, staged)
        is ConcreteOperation.PropertyPatch -> validatePropertyPatch(op, ctx, staged)
        is ConcreteOperation.TextPatch -> validateTextPatch(op, ctx, staged)
        is ConcreteOperation.BinaryPatch -> validateBinaryPatch(op, ctx, staged)
    }

    /** Bytecode operations fail closed here; they are implemented by the adapters those tasks add. */
    private fun unsupported(opId: String, relativePath: String, kind: String, task: String) = listOf(
        ValidationError(
            stageId = StageId.MODULE_APPLICATION,
            objectId = opId,
            fieldPath = relativePath,
            code = FileMutationCodes.UNSUPPORTED_OPERATION,
            severity = Severity.ERROR,
            message = "Operation '$opId' of type $kind is unsupported here (implemented by task $task)",
        ),
    )

    private fun validateCopy(
        op: ConcreteOperation.Copy,
        ctx: MutationContext,
        assetRoot: String,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> errors.add(resolved.error)
            is ResolvedTarget.Valid -> Unit
        }

        val source = Path.of(assetRoot).resolve(op.source.path).normalize()
        if (!Files.exists(source) || !Files.isRegularFile(source)) {
            errors.add(
                ValidationError(
                    stageId = StageId.MODULE_APPLICATION,
                    objectId = op.id,
                    fieldPath = op.source.path,
                    code = FileMutationCodes.SOURCE_ASSET_MISSING,
                    severity = Severity.ERROR,
                    message = "Source asset '${op.source.path}' not found at '$source'",
                ),
            )
        }
        return errors
    }

    private fun validateReplace(
        op: ConcreteOperation.Replace,
        ctx: MutationContext,
        assetRoot: String,
        staged: Map<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val targetPath = when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> {
                errors.add(resolved.error)
                null
            }

            is ResolvedTarget.Valid -> resolved.path
        }

        val source = Path.of(assetRoot).resolve(op.source.path).normalize()
        if (!Files.exists(source) || !Files.isRegularFile(source)) {
            errors.add(
                ValidationError(
                    stageId = StageId.MODULE_APPLICATION,
                    objectId = op.id,
                    fieldPath = op.source.path,
                    code = FileMutationCodes.SOURCE_ASSET_MISSING,
                    severity = Severity.ERROR,
                    message = "Source asset '${op.source.path}' not found at '$source'",
                ),
            )
        }

        if (targetPath != null) {
            if (!existsAfter(targetPath, staged)) {
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.destination.relativePath,
                        code = FileMutationCodes.TARGET_MISSING,
                        severity = Severity.ERROR,
                        message = "Target file for replace '${op.destination.relativePath}' not found at '$targetPath'",
                    ),
                )
            } else {
                // Content an earlier copy left without reading it cannot be compared: not refused for it.
                val actualSha = shaAfter(targetPath, staged)
                if (actualSha != null && !actualSha.equals(op.expectedSha256, ignoreCase = true)) {
                    errors.add(
                        ValidationError(
                            stageId = StageId.MODULE_APPLICATION,
                            objectId = op.id,
                            fieldPath = op.destination.relativePath,
                            code = FileMutationCodes.PREIMAGE_MISMATCH,
                            severity = Severity.ERROR,
                            message = "Preimage mismatch for '${op.destination.relativePath}': " +
                                "expected ${op.expectedSha256}, actual $actualSha",
                        ),
                    )
                }
            }
        }
        return errors
    }

    private fun validateDelete(
        op: ConcreteOperation.Delete,
        ctx: MutationContext,
        staged: Map<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val targetPath = when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> {
                errors.add(resolved.error)
                null
            }

            is ResolvedTarget.Valid -> resolved.path
        }

        if (targetPath != null) {
            if (!existsAfter(targetPath, staged, allowDirectory = true)) {
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.target.relativePath,
                        code = FileMutationCodes.TARGET_MISSING,
                        severity = Severity.ERROR,
                        message = "Target file for delete '${op.target.relativePath}' not found at '$targetPath'",
                    ),
                )
            }
        }
        return errors
    }

    private fun validatePropertyPatch(
        op: ConcreteOperation.PropertyPatch,
        ctx: MutationContext,
        staged: MutableMap<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        FileEdits.propertyKeyProblem(op.key)?.let { problem ->
            errors.add(
                ValidationError(
                    stageId = StageId.MODULE_APPLICATION,
                    objectId = op.id,
                    fieldPath = op.key,
                    code = FileMutationCodes.PROPERTY_KEY_INVALID,
                    severity = Severity.ERROR,
                    message = problem,
                ),
            )
        }
        if (!op.remove) {
            FileEdits.propertyValueProblem(op.value)?.let { problem ->
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.key,
                        code = FileMutationCodes.PROPERTY_VALUE_INVALID,
                        severity = Severity.ERROR,
                        message = problem,
                    ),
                )
            }
        }

        val targetPath = when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> {
                errors.add(resolved.error)
                null
            }

            is ResolvedTarget.Valid -> resolved.path
        }

        if (targetPath != null && staged[targetPath] != UNREAD) {
            if (!existsAfter(targetPath, staged)) {
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.target.relativePath,
                        code = FileMutationCodes.TARGET_MISSING,
                        severity = Severity.ERROR,
                        message = "Target file for property patch '${op.target.relativePath}' " +
                            "not found at '$targetPath'",
                    ),
                )
            } else if (errors.isEmpty()) {
                val text = stagedTextOrDisk(targetPath, staged)
                val result = if (op.remove) {
                    FileEdits.propertyDelete(text, op.key)
                } else {
                    FileEdits.propertyPatch(text, op.key, op.value)
                }
                when (result) {
                    is EditResult.Changed -> staged[targetPath] = result.content

                    is EditResult.Failed -> errors.add(
                        ValidationError(
                            stageId = StageId.MODULE_APPLICATION,
                            objectId = op.id,
                            fieldPath = op.target.relativePath,
                            code = result.code,
                            severity = Severity.ERROR,
                            message = result.message,
                        ),
                    )
                }
            }
        }
        return errors
    }

    private fun validateBinaryPatch(
        op: ConcreteOperation.BinaryPatch,
        ctx: MutationContext,
        staged: MutableMap<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val targetPath = when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> {
                errors.add(resolved.error)
                null
            }

            is ResolvedTarget.Valid -> resolved.path
        }

        if (targetPath != null && staged[targetPath] != UNREAD) {
            if (!existsAfter(targetPath, staged)) {
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.target.relativePath,
                        code = FileMutationCodes.TARGET_MISSING,
                        severity = Severity.ERROR,
                        message = "Target file for binary patch '${op.target.relativePath}' not found at '$targetPath'",
                    ),
                )
            } else {
                errors.addAll(validateBinaryPatchBody(op, targetPath, staged))
            }
        }
        return errors
    }

    private fun validateBinaryPatchBody(
        op: ConcreteOperation.BinaryPatch,
        targetPath: Path,
        staged: MutableMap<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val actualSha = shaAfter(targetPath, staged)
        if (op.expectedSha256.isNotEmpty() && actualSha != null &&
            !actualSha.equals(op.expectedSha256, ignoreCase = true)
        ) {
            errors.add(
                ValidationError(
                    stageId = StageId.MODULE_APPLICATION,
                    objectId = op.id,
                    fieldPath = "expectedSha256",
                    code = FileMutationCodes.PREIMAGE_MISMATCH,
                    severity = Severity.ERROR,
                    message = "Preimage mismatch for '${op.target.relativePath}': " +
                        "expected ${op.expectedSha256}, actual $actualSha",
                ),
            )
        } else {
            val bytes = stagedBytesOrDisk(targetPath, staged)
            if (bytes != null) {
                val result = FileEdits.binaryPatch(
                    bytes,
                    op.findHex,
                    op.replaceHex,
                    op.replaceAll,
                    op.target.relativePath,
                )
                when (result) {
                    is FileEdits.BinaryEditResult.Changed -> staged[targetPath] =
                        BINARY_PREFIX + java.util.Base64.getEncoder().encodeToString(result.bytes)

                    is FileEdits.BinaryEditResult.Failed -> errors.add(
                        ValidationError(
                            stageId = StageId.MODULE_APPLICATION,
                            objectId = op.id,
                            fieldPath = op.target.relativePath,
                            code = result.code,
                            severity = Severity.ERROR,
                            message = result.message,
                        ),
                    )
                }
            }
        }
        return errors
    }

    private fun stagedTextOrDisk(path: Path, staged: Map<Path, String>): String = when (val state = staged[path]) {
        null -> Files.readString(path, Charsets.UTF_8)
        else -> if (state.startsWith(BINARY_PREFIX)) {
            java.util.Base64.getDecoder().decode(state.removePrefix(BINARY_PREFIX)).decodeToString()
        } else {
            state
        }
    }

    private fun stagedBytesOrDisk(path: Path, staged: Map<Path, String>): ByteArray? = when (val state = staged[path]) {
        null -> if (Files.size(path) <= STAGED_BINARY_LIMIT) Files.readAllBytes(path) else null
        UNREAD, DELETED -> null
        else -> if (state.startsWith(BINARY_PREFIX)) {
            java.util.Base64.getDecoder().decode(state.removePrefix(BINARY_PREFIX))
        } else {
            state.toByteArray(Charsets.UTF_8)
        }
    }

    private fun sha256Bytes(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun validateTextPatch(
        op: ConcreteOperation.TextPatch,
        ctx: MutationContext,
        staged: MutableMap<Path, String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val targetPath = when (val resolved = resolveOperationPath(op, ctx)) {
            is ResolvedTarget.Invalid -> {
                errors.add(resolved.error)
                null
            }

            is ResolvedTarget.Valid -> resolved.path
        }

        if (targetPath != null && staged[targetPath] != UNREAD) {
            if (!existsAfter(targetPath, staged)) {
                errors.add(
                    ValidationError(
                        stageId = StageId.MODULE_APPLICATION,
                        objectId = op.id,
                        fieldPath = op.target.relativePath,
                        code = FileMutationCodes.TARGET_MISSING,
                        severity = Severity.ERROR,
                        message = "Target file for text patch '${op.target.relativePath}' not found at '$targetPath'",
                    ),
                )
            } else {
                // An empty expected hash means the edit is anchored by its unique context alone.
                val actualSha = if (op.expectedSha256.isEmpty()) "" else shaAfter(targetPath, staged) ?: ""
                val text = stagedTextOrDisk(targetPath, staged)
                val relative = op.target.relativePath
                val result = FileEdits.textPatch(
                    text,
                    op.context,
                    op.replacement,
                    op.expectedSha256,
                    actualSha,
                    relative,
                )
                if (result is EditResult.Changed) staged[targetPath] = result.content
                if (result is EditResult.Failed) {
                    errors.add(
                        ValidationError(
                            stageId = StageId.MODULE_APPLICATION,
                            objectId = op.id,
                            fieldPath = relative,
                            code = result.code,
                            severity = Severity.ERROR,
                            message = result.message,
                        ),
                    )
                }
            }
        }
        return errors
    }

    private fun executeOperation(op: ConcreteOperation, targetPath: Path, assetRoot: String) {
        when (op) {
            is ConcreteOperation.Copy -> {
                val source = Path.of(assetRoot).resolve(op.source.path).normalize()
                targetPath.parent?.let { Files.createDirectories(it) }
                streamCopy(source, targetPath)
            }

            is ConcreteOperation.Replace -> {
                val source = Path.of(assetRoot).resolve(op.source.path).normalize()
                targetPath.parent?.let { Files.createDirectories(it) }
                streamCopy(source, targetPath)
            }

            is ConcreteOperation.Delete -> {
                if (Files.isDirectory(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                    targetPath.toFile().deleteRecursively()
                } else {
                    Files.delete(targetPath)
                }
            }

            is ConcreteOperation.PropertyPatch -> {
                applyPropertyPatch(targetPath, op.key, op.value, op.remove)
            }

            is ConcreteOperation.TextPatch -> {
                applyTextPatch(targetPath, op.context, op.replacement)
            }

            is ConcreteOperation.BinaryPatch -> {
                applyBinaryPatch(targetPath, op.findHex, op.replaceHex, op.replaceAll)
            }

            is ConcreteOperation.ApkJarPatch -> error("Cannot execute unsupported operation: ${op.id}")
        }
    }

    private fun computeEffect(op: ConcreteOperation, targetPath: Path, partitionRoot: Path): MutationEffect {
        val partPath = op.targetPartitionPath()
        val kind = when (op) {
            is ConcreteOperation.Copy -> if (Files.exists(targetPath)) EffectKind.REPLACED else EffectKind.CREATED
            is ConcreteOperation.Replace -> EffectKind.REPLACED
            is ConcreteOperation.Delete -> EffectKind.DELETED
            is ConcreteOperation.PropertyPatch -> EffectKind.PROPERTY_SET
            is ConcreteOperation.TextPatch -> EffectKind.TEXT_PATCHED
            is ConcreteOperation.BinaryPatch -> EffectKind.BINARY_PATCHED
            is ConcreteOperation.ApkJarPatch -> error("Unsupported operation cannot produce an effect: ${op.id}")
        }
        val sidecars = when (op) {
            is ConcreteOperation.Copy,
            is ConcreteOperation.Replace,
            is ConcreteOperation.Delete,
            -> findSidecarUpdates(partitionRoot, partPath.partition)

            is ConcreteOperation.PropertyPatch,
            is ConcreteOperation.TextPatch,
            is ConcreteOperation.BinaryPatch,
            is ConcreteOperation.ApkJarPatch,
            -> emptyList()
        }
        return MutationEffect(
            operationId = op.id,
            partition = partPath.partition,
            relativePath = partPath.relativePath,
            kind = kind,
            sidecarUpdates = sidecars,
        )
    }

    private fun resolveOperationPath(op: ConcreteOperation, ctx: MutationContext): ResolvedTarget =
        PartitionPathResolver.resolve(op.targetPartitionPath(), op.id, ctx)

    private fun findSidecarUpdates(partitionRoot: Path, partition: String): List<String> {
        val configsDir = partitionRoot.resolve("../configs").normalize()
        val results = mutableListOf<String>()
        val fsConfig = configsDir.resolve("fs_config-$partition").normalize()
        if (Files.exists(fsConfig)) {
            results.add(fsConfig.toString().replace('\\', '/'))
        }
        val fileContext = configsDir.resolve("file_context-$partition").normalize()
        if (Files.exists(fileContext)) {
            results.add(fileContext.toString().replace('\\', '/'))
        } else {
            val fileContexts = configsDir.resolve("file_contexts-$partition").normalize()
            if (Files.exists(fileContexts)) {
                results.add(fileContexts.toString().replace('\\', '/'))
            }
        }
        return results
    }

    private fun applyPropertyPatch(targetPath: Path, key: String, value: String, remove: Boolean) {
        val existing = Files.readString(targetPath, Charsets.UTF_8)
        val result = if (remove) {
            FileEdits.propertyDelete(existing, key)
        } else {
            FileEdits.propertyPatch(existing, key, value)
        }
        writeAtomically(targetPath, "prop-patch-", changedContent(result))
    }

    private fun applyTextPatch(targetPath: Path, context: String, replacement: String) {
        val existing = Files.readString(targetPath, Charsets.UTF_8)
        // Re-checked by validateOperation right before this: only the anchor decides here.
        val result = FileEdits.textPatch(existing, context, replacement, "", "", targetPath.fileName.toString())
        writeAtomically(targetPath, "text-patch-", changedContent(result))
    }

    private fun applyBinaryPatch(targetPath: Path, findHex: String, replaceHex: String, replaceAll: Boolean) {
        val existing = Files.readAllBytes(targetPath)
        val updated = when (
            val result = FileEdits.binaryPatch(
                existing,
                findHex,
                replaceHex,
                replaceAll,
                targetPath.fileName.toString(),
            )
        ) {
            is FileEdits.BinaryEditResult.Changed -> result.bytes
            is FileEdits.BinaryEditResult.Failed -> error(result.message)
        }
        val parent = targetPath.parent ?: error("Target path has no parent directory: '$targetPath'")
        Files.createDirectories(parent)
        val temp = Files.createTempFile(parent, ".hex-patch-", ".tmp")
        try {
            Files.write(temp, updated)
            moveReplacing(temp, targetPath)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun changedContent(result: EditResult): String = when (result) {
        is EditResult.Changed -> result.content
        is EditResult.Failed -> error(result.message)
    }

    private fun writeAtomically(targetPath: Path, prefix: String, content: String) {
        val tempFile = Files.createTempFile(targetPath.parent ?: Path.of("."), prefix, ".tmp")
        try {
            Files.writeString(tempFile, content, Charsets.UTF_8)
            moveReplacing(tempFile, targetPath)
        } finally {
            Files.deleteIfExists(tempFile)
        }
    }

    private fun streamCopy(source: Path, destination: Path) {
        val buffer = ByteArray(PluginPackagePolicy.TRANSFER_CHUNK_BYTES.toInt())
        Files.newInputStream(source).use { input ->
            Files.newOutputStream(destination).use { output ->
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                }
            }
        }
    }

    private fun sha256Of(file: Path): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(PluginPackagePolicy.TRANSFER_CHUNK_BYTES.toInt())
        Files.newInputStream(file).use { input ->
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                md.update(buffer, 0, bytesRead)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Staged for a file an earlier copy or replace wrote with content that is not read (binary, or large). */
private const val UNREAD = "\u0000unread"
private const val BINARY_PREFIX = "\u0000bin:"
private const val STAGED_TEXT_LIMIT = 1024 * 1024
private const val STAGED_BINARY_LIMIT = 64 * 1024 * 1024

/** Staged for a file an earlier operation deleted. */
private const val DELETED = "\u0000deleted"

/**
 * [source] moved onto [destination], atomically where the file system can. Over `\\wsl.localhost`, Windows refuses
 * to replace a file for a moment while something (a virus scan, the indexer) still holds it or the new copy: such a
 * refusal is tried again a few times before it fails, saying so.
 */
internal fun moveReplacing(source: Path, destination: Path, attempts: Int = MOVE_ATTEMPTS) {
    var attempt = 1
    while (true) {
        try {
            moveOnce(source, destination)
            return
        } catch (e: AccessDeniedException) {
            if (attempt == attempts) {
                throw AccessDeniedException(
                    "$source",
                    "$destination",
                    "Windows refused to replace it $attempts times; another program holds one of the files",
                ).apply { initCause(e) }
            }
            Thread.sleep(MOVE_PAUSE_MS * attempt++)
        }
    }
}

private fun moveOnce(source: Path, destination: Path) {
    atomicMove(source, destination)
}

private const val MOVE_ATTEMPTS = 5
private const val MOVE_PAUSE_MS = 200L
