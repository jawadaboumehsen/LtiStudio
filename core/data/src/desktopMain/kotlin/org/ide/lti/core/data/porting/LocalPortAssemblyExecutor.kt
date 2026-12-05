/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.porting

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.ide.lti.core.common.utils.sha256
import org.ide.lti.core.domain.porting.AppliedAdaptationRecord
import org.ide.lti.core.domain.porting.PortAssemblyExecutorPort
import org.ide.lti.core.domain.porting.PortAssemblyPlanner
import org.ide.lti.core.domain.porting.PortAssemblyReceipt
import org.ide.lti.core.domain.porting.PortAssemblyRequest
import org.ide.lti.core.domain.porting.SymlinkRecord
import org.ide.lti.core.model.profile.AdaptationLayer
import org.ide.lti.core.model.profile.AdaptationStep
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Host implementation of [PortAssemblyExecutorPort] that builds the port work tree
 * transactionally inside a staging directory (`work.staging.*`), keeps extracted input
 * trees strictly read-only, preserves metadata/sidecars/symlinks, runs ordered native
 * adaptations, and rolls back automatically on failure or cancellation (T4).
 */
class LocalPortAssemblyExecutor(private val activeDistro: () -> String? = { null }) : PortAssemblyExecutorPort {

    private val json = Json {
        encodeDefaults = true
        prettyPrint = true
    }

    @Suppress("LongMethod")
    override suspend fun assembleAndAdapt(request: PortAssemblyRequest): Result<PortAssemblyReceipt> =
        withContext(Dispatchers.IO) {
            val (targetDir, donorDir, workDir) = resolveValidatedDirs(request).getOrElse {
                return@withContext Result.failure(it)
            }
            val parentDir = workDir.parentFile ?: workDir.absoluteFile.parentFile

            val txId = UUID.randomUUID().toString().take(8)
            val stagingDir = File(parentDir, "${workDir.name}.staging.$txId")
            val backupDir = File(parentDir, "${workDir.name}.backup.$txId")
            val symlinks = mutableListOf<SymlinkRecord>()
            val copiedPartitions = mutableListOf<String>()
            var mergedSidecarLines = 0

            var stagingCreated = false
            try {
                validateAssemblyInputs(request, targetDir, donorDir)
                parentDir.mkdirs()
                Files.createDirectory(stagingDir.toPath())
                stagingCreated = true

                val foldedSystemExt = request.profile.systemExtLayout == SystemExtLayoutRule.FOLD_INTO_SYSTEM

                // 1. Copy partitions strictly from read-only inputs into staging
                copyPlannedPartitions(
                    request = request,
                    targetDir = targetDir,
                    donorDir = donorDir,
                    stagingDir = stagingDir,
                    symlinks = symlinks,
                    copiedPartitions = copiedPartitions,
                )

                // 2. Handle system_ext layout rule (FOLD_INTO_SYSTEM vs KEEP_SEPARATE)
                val donorSystemExt = File(donorDir, "system_ext")
                mergedSidecarLines += applySystemExtLayout(
                    foldedSystemExt = foldedSystemExt,
                    donorDir = donorDir,
                    donorSystemExt = donorSystemExt,
                    stagingDir = stagingDir,
                    symlinks = symlinks,
                    copiedPartitions = copiedPartitions,
                )

                // 3. Merge donor sound props into target vendor/build.prop in staging
                mergeVendorPropsIfPresent(donorDir, stagingDir)

                // 4. Copy kernel images from target read-only tree
                copyKernelImages(request.profile.kernelPartitions, targetDir, stagingDir)

                // 5. Execute ordered native adaptations cleanly inside staging
                val (appliedSteps, touchedPartitions) = executeNativeAdaptations(
                    request,
                    stagingDir,
                    targetDir,
                    donorDir,
                )

                // Persist symlink manifest + build receipt inside staging
                File(stagingDir, ".lti_symlinks.json").writeText(json.encodeToString(symlinks))

                val treeDigest = computeTreeDigest(stagingDir)
                val receipt = PortAssemblyReceipt(
                    profileId = request.profile.id,
                    profileRevision = request.profile.revision,
                    systemExtLayout = request.profile.systemExtLayout,
                    copiedPartitions = copiedPartitions.distinct(),
                    foldedSystemExt = foldedSystemExt && donorSystemExt.isDirectory,
                    mergedSidecarLines = mergedSidecarLines,
                    preservedSymlinks = symlinks.distinct(),
                    appliedAdaptations = appliedSteps,
                    affectedPartitions = touchedPartitions.toList(),
                    assembledTreeDigest = treeDigest,
                )
                File(stagingDir, ".lti_port_receipt.json").writeText(json.encodeToString(receipt))

                // 6. Transactional promote: swap old workDir -> backupDir, promote stagingDir -> workDir
                promoteStaging(stagingDir, workDir, backupDir)

                Result.success(receipt)
            } catch (e: CancellationException) {
                rollbackStaging(stagingCreated, stagingDir, workDir, backupDir)
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                rollbackStaging(stagingCreated, stagingDir, workDir, backupDir)
                Result.failure(e)
            }
        }

    private fun resolveValidatedDirs(request: PortAssemblyRequest): Result<Triple<File, File, File>> {
        val distro = request.wslDistro ?: activeDistro()
        val target = portHostFile(request.targetExtractedDir, distro)
        val donor = portHostFile(request.donorExtractedDir, distro)
        val work = portHostFile(request.workDir, distro)
        val failure = when {
            target == null -> "Select a WSL distribution to read the target."
            donor == null -> "Select a WSL distribution to read the donor."
            work == null -> "Select a WSL distribution for port assembly."
            else -> null
        }
        return if (failure != null) {
            Result.failure(IllegalArgumentException(failure))
        } else {
            Result.success(Triple(requireNotNull(target), requireNotNull(donor), requireNotNull(work)))
        }
    }

    private suspend fun copyPlannedPartitions(
        request: PortAssemblyRequest,
        targetDir: File,
        donorDir: File,
        stagingDir: File,
        symlinks: MutableList<SymlinkRecord>,
        copiedPartitions: MutableList<String>,
    ) {
        val activeRows = request.partitionPlan.filter {
            it.origin != PartitionOrigin.EXCLUDED && it.origin != PartitionOrigin.GENERATED
        }
        for (row in activeRows) {
            coroutineContext.ensureActive()
            val srcRoot = if (row.origin == PartitionOrigin.TARGET) targetDir else donorDir
            val srcPartitionDir = File(srcRoot, row.partition)
            val sourceExists = Files.isDirectory(srcPartitionDir.toPath(), LinkOption.NOFOLLOW_LINKS)
            if (!sourceExists && (row.estimatedBytes > 0L || row.partition == "system" || row.partition == "vendor")) {
                error("Planned partition '${row.partition}' is missing from ${srcRoot.absolutePath}")
            }
            if (sourceExists) {
                val destPartitionDir = File(stagingDir, row.partition)
                copyTreePreservingLinks(
                    src = srcPartitionDir.toPath(),
                    dst = destPartitionDir.toPath(),
                    baseStaging = stagingDir.toPath(),
                    symlinks = symlinks,
                    skipSystemExtInSystemRoot = row.partition == "system",
                )
                copySidecarIfPresent(srcRoot, stagingDir, "fs_config-${row.partition}")
                copySidecarIfPresent(srcRoot, stagingDir, "file_context-${row.partition}")
                copiedPartitions += row.partition
            }
        }
    }

    private fun applySystemExtLayout(
        foldedSystemExt: Boolean,
        donorDir: File,
        donorSystemExt: File,
        stagingDir: File,
        symlinks: MutableList<SymlinkRecord>,
        copiedPartitions: MutableList<String>,
    ): Int = when {
        !donorSystemExt.isDirectory -> 0
        foldedSystemExt -> {
            val foldedTarget = stagedPath(stagingDir, "system/system/system_ext")
            copyTreePreservingLinks(
                src = donorSystemExt.toPath(),
                dst = foldedTarget.toPath(),
                baseStaging = stagingDir.toPath(),
                symlinks = symlinks,
            )
            createLogicalSymlink(
                baseStaging = stagingDir,
                linkRel = "system/system_ext",
                target = "/system/system_ext",
                symlinks = symlinks,
            )
            mergeFoldedSystemExtSidecars(donorDir, stagingDir)
        }

        else -> {
            if ("system_ext" !in copiedPartitions) {
                val separateTarget = File(stagingDir, "system_ext")
                copyTreePreservingLinks(
                    src = donorSystemExt.toPath(),
                    dst = separateTarget.toPath(),
                    baseStaging = stagingDir.toPath(),
                    symlinks = symlinks,
                )
                copySidecarIfPresent(donorDir, stagingDir, "fs_config-system_ext")
                copySidecarIfPresent(donorDir, stagingDir, "file_context-system_ext")
                copiedPartitions += "system_ext"
            }
            createLogicalSymlink(
                baseStaging = stagingDir,
                linkRel = "system/system/system_ext",
                target = "/system_ext",
                symlinks = symlinks,
            )
            0
        }
    }

    private fun mergeVendorPropsIfPresent(donorDir: File, stagingDir: File) {
        val targetVendorProp = stagedPath(stagingDir, "vendor/build.prop")
        val donorVendorProp = File(donorDir, "vendor/build.prop")
        if (targetVendorProp.isFile && donorVendorProp.isFile) {
            val mergedLines = PortAssemblyPlanner.mergeVendorAudioProperties(
                targetVendorProps = targetVendorProp.readLines(),
                donorVendorProps = donorVendorProp.readLines(),
            )
            targetVendorProp.writeText(mergedLines.joinToString("\n") + "\n")
        }
    }

    private fun copyKernelImages(kernelPartitions: List<String>, targetDir: File, stagingDir: File) {
        val kernelDest = stagedPath(stagingDir, "kernel")
        kernelPartitions.forEach { kernelPart ->
            val srcKernel = File(targetDir, "kernel/$kernelPart.img").takeIf { it.isFile }
                ?: File(targetDir, "$kernelPart.img").takeIf { it.isFile }
            if (srcKernel != null) {
                kernelDest.mkdirs()
                Files.copy(
                    srcKernel.toPath(),
                    File(kernelDest, "$kernelPart.img").toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.COPY_ATTRIBUTES,
                )
            }
        }
    }

    private suspend fun executeNativeAdaptations(
        request: PortAssemblyRequest,
        stagingDir: File,
        targetDir: File,
        donorDir: File,
    ): Pair<List<AppliedAdaptationRecord>, Set<String>> {
        val appliedSteps = mutableListOf<AppliedAdaptationRecord>()
        val touchedPartitions = linkedSetOf<String>()
        val steps = PortAssemblyPlanner.orderedAdaptations(request.profile, request.disabledAdaptationIds)
        for (step in steps) {
            coroutineContext.ensureActive()
            if (request.failAtAdaptationId == step.id) {
                error("Simulated failure during adaptation step '${step.id}' (${step.name})")
            }
            val stepResult = applyNativeAdaptation(
                stagingDir = stagingDir,
                targetDir = targetDir,
                donorDir = donorDir,
                step = step,
                request = request,
            )
            appliedSteps += stepResult
            touchedPartitions += stepResult.affectedPartitions
        }
        return appliedSteps to touchedPartitions
    }

    private fun promoteStaging(stagingDir: File, workDir: File, backupDir: File) {
        if (workDir.exists()) {
            check(!Files.exists(backupDir.toPath(), LinkOption.NOFOLLOW_LINKS))
            check(workDir.renameTo(backupDir)) {
                "Failed to back up existing work directory prior to promote"
            }
        }
        if (!stagingDir.renameTo(workDir)) {
            if (backupDir.exists()) {
                backupDir.renameTo(workDir)
            }
            error("Atomic promote from staging to ${workDir.absolutePath} failed")
        }
        runCatching { removeTree(backupDir.toPath()) }
    }

    private fun copyTreePreservingLinks(
        src: Path,
        dst: Path,
        baseStaging: Path,
        symlinks: MutableList<SymlinkRecord>,
        skipSystemExtInSystemRoot: Boolean = false,
    ) {
        Files.walk(src).use { stream ->
            stream.forEach { current ->
                val rel = src.relativize(current)
                val relStr = rel.toString().replace('\\', '/')
                if (skipSystemExtInSystemRoot && isSystemExtPath(relStr)) {
                    return@forEach
                }
                val targetPath = if (relStr.isEmpty()) dst else dst.resolve(rel)
                if (Files.isSymbolicLink(current)) {
                    val linkTarget = Files.readSymbolicLink(current).toString()
                    targetPath.parent?.let { Files.createDirectories(it) }
                    val relFromStaging = baseStaging.relativize(targetPath).toString().replace('\\', '/')
                    symlinks += SymlinkRecord(relFromStaging, linkTarget)
                    runCatching {
                        Files.deleteIfExists(targetPath)
                        Files.createSymbolicLink(targetPath, Path.of(linkTarget))
                    }
                } else if (Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(targetPath)
                } else {
                    targetPath.parent?.let { Files.createDirectories(it) }
                    Files.copy(
                        current,
                        targetPath,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.COPY_ATTRIBUTES,
                        LinkOption.NOFOLLOW_LINKS,
                    )
                }
            }
        }
    }

    private fun createLogicalSymlink(
        baseStaging: File,
        linkRel: String,
        target: String,
        symlinks: MutableList<SymlinkRecord>,
    ) {
        val parent = stagedPath(baseStaging, linkRel.substringBeforeLast('/'))
        parent.mkdirs()
        val linkFile = File(parent, linkRel.substringAfterLast('/'))
        symlinks += SymlinkRecord(linkRel.replace('\\', '/'), target)
        runCatching {
            Files.deleteIfExists(linkFile.toPath())
            Files.createSymbolicLink(linkFile.toPath(), Path.of(target))
        }
    }

    private fun resolveSidecarSource(srcRoot: File, fileName: String): File? = listOf(
        File(srcRoot, fileName),
        File(srcRoot, "configs/$fileName"),
        File(srcRoot, "config/$fileName"),
    ).firstOrNull { it.isFile }

    private fun copySidecarIfPresent(srcRoot: File, stagingDir: File, fileName: String) {
        val src = resolveSidecarSource(srcRoot, fileName) ?: return
        val configsDir = stagedPath(stagingDir, "configs")
        configsDir.mkdirs()
        Files.copy(
            src.toPath(),
            File(configsDir, fileName).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.COPY_ATTRIBUTES,
        )
        Files.copy(
            src.toPath(),
            File(stagingDir, fileName).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.COPY_ATTRIBUTES,
        )
    }

    private fun mergeFoldedSystemExtSidecars(donorDir: File, stagingDir: File): Int {
        var added = 0
        val configsDir = stagedPath(stagingDir, "configs")
        val donorFc = resolveSidecarSource(donorDir, "file_context-system_ext")
        if (donorFc != null) {
            val rewritten = PortAssemblyPlanner.rewriteFoldedSystemExtFileContexts(donorFc.readLines())
            if (rewritten.isNotEmpty()) {
                val block = "\n# Folded system_ext contexts\n" + rewritten.joinToString("\n") + "\n"
                configsDir.mkdirs()
                File(configsDir, "file_context-system").appendText(block)
                File(stagingDir, "file_context-system").appendText(block)
                added += rewritten.size
            }
        }
        val donorFs = resolveSidecarSource(donorDir, "fs_config-system_ext")
        if (donorFs != null) {
            val rewritten = PortAssemblyPlanner.rewriteFoldedSystemExtFsConfig(donorFs.readLines())
            if (rewritten.isNotEmpty()) {
                val block = "\n" + rewritten.joinToString("\n") + "\n"
                configsDir.mkdirs()
                File(configsDir, "fs_config-system").appendText(block)
                File(stagingDir, "fs_config-system").appendText(block)
                added += rewritten.size
            }
        }
        return added
    }

    private fun applyNativeAdaptation(
        stagingDir: File,
        targetDir: File,
        donorDir: File,
        step: AdaptationStep,
        request: PortAssemblyRequest,
    ): AppliedAdaptationRecord {
        val stepId = step.id
        val stepName = step.name
        val layer = step.layer
        val markerDir = stagedPath(stagingDir, ".lti_adaptations")
        require(Regex("[A-Za-z0-9_-]+").matches(stepId)) { "Invalid adaptation ID" }
        markerDir.mkdirs()
        val affected = when (layer) {
            AdaptationLayer.HARDWARE_FAMILY -> listOf("vendor", "system")
            AdaptationLayer.TARGET_DEVICE -> listOf("vendor", "system", "product")
            AdaptationLayer.DONOR_FRAMEWORK -> listOf("system", "product")
            AdaptationLayer.CUSTOM_OVERLAY -> listOf("system", "product")
        }

        UnicaPortingAdaptations.applyStep(
            step = step,
            workDir = stagingDir,
            targetDir = targetDir,
            donorDir = donorDir,
            selectedVendorSku = request.selectedVendorSku,
        )

        when (layer) {
            AdaptationLayer.HARDWARE_FAMILY -> {
                appendProps(
                    stagedPath(stagingDir, "vendor/build.prop"),
                    listOf(
                        "ro.lti.port.platform=${request.profile.targetPlatform}",
                        "ro.lti.port.vendor_sku=${request.selectedVendorSku}",
                    ),
                )
            }

            AdaptationLayer.TARGET_DEVICE -> {
                appendProps(
                    stagedPath(stagingDir, "vendor/build.prop"),
                    listOf(
                        "ro.lti.port.target=${request.profile.targetCodename}",
                        "ro.lti.port.odm_sku=${request.selectedOdmSku}",
                    ),
                )
            }

            AdaptationLayer.DONOR_FRAMEWORK -> {
                appendProps(
                    stagedPath(stagingDir, "system/system/build.prop"),
                    listOf(
                        "ro.lti.port.donor=${request.profile.donorModel}",
                        "ro.lti.port.family=${request.profile.donorFirmwareFamily}",
                    ),
                )
            }

            AdaptationLayer.CUSTOM_OVERLAY -> {
                val customProps = request.profile.optionalPropertyEdits.entries.map { "${it.key}=${it.value}" }
                if (customProps.isNotEmpty()) {
                    appendProps(stagedPath(stagingDir, "system/system/build.prop"), customProps)
                }
            }
        }

        stagedPath(stagingDir, ".lti_adaptations/$stepId.applied").writeText("layer=${layer.name}\nname=$stepName\n")
        return AppliedAdaptationRecord(
            stepId = stepId,
            stepName = stepName,
            layer = layer.name,
            affectedPartitions = affected,
            changesSummary = "Applied native $stepName for ${request.selectedVendorSku}/${request.selectedOdmSku}",
        )
    }

    private fun stagedPath(root: File, relativePath: String): File {
        val rootPath = root.toPath()
        val path = rootPath.resolve(relativePath)
        var current = path
        while (current != rootPath) {
            require(!Files.isSymbolicLink(current)) { "Port assembly will not write through $relativePath" }
            current = current.parent
        }
        return path.toFile()
    }

    private fun appendProps(file: File, lines: List<String>) {
        file.parentFile?.mkdirs()
        val existing = if (file.isFile) file.readLines().toSet() else emptySet()
        val toAdd = lines.filter { it !in existing }
        if (toAdd.isNotEmpty()) {
            file.appendText(toAdd.joinToString("\n", prefix = "\n", postfix = "\n"))
        }
    }

    private suspend fun computeTreeDigest(root: File): String {
        val context = coroutineContext
        val rootPath = root.toPath()
        val fileDigest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val entries = Files.walk(rootPath).use { paths ->
            paths.sorted().iterator().asSequence().filter { it != rootPath }.map { path ->
                context.ensureActive()
                val relativePath = rootPath.relativize(path).joinToString("/")
                val content = when {
                    Files.isSymbolicLink(path) -> "link:" + Files.readSymbolicLink(path)
                    Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) -> "directory"
                    else -> {
                        fileDigest.reset()
                        Files.newInputStream(path).use { input ->
                            while (true) {
                                context.ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                fileDigest.update(buffer, 0, count)
                            }
                        }
                        "file:" + HexFormat.of().formatHex(fileDigest.digest())
                    }
                }
                "${relativePath.length}:$relativePath:${content.length}:$content"
            }.joinToString("\n")
        }
        return sha256(entries)
    }
}

private fun removeTree(root: Path) {
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
    Files.walk(root).use { entries ->
        entries.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) }
    }
}

private fun validateAssemblyInputs(request: PortAssemblyRequest, targetDir: File, donorDir: File) {
    require(targetDir.isDirectory) { "Target extracted tree does not exist: ${targetDir.absolutePath}" }
    require(donorDir.isDirectory) { "Donor extracted tree does not exist: ${donorDir.absolutePath}" }
    require(request.partitionPlan.all { it.resolved || it.origin == PartitionOrigin.EXCLUDED }) {
        "Cannot assemble: partition plan has unresolved partition rules"
    }
    val namePattern = Regex("[A-Za-z0-9_-]+")
    require(request.partitionPlan.isNotEmpty()) { "Cannot assemble an empty partition plan" }
    require(request.partitionPlan.all { namePattern.matches(it.partition) }) { "Invalid partition name" }
    require(request.profile.kernelPartitions.all(namePattern::matches)) { "Invalid kernel partition name" }
}

private fun rollbackStaging(stagingCreated: Boolean, stagingDir: File, workDir: File, backupDir: File) {
    if (stagingCreated) runCatching { removeTree(stagingDir.toPath()) }
    if (!workDir.exists() && backupDir.exists()) {
        backupDir.renameTo(workDir)
    }
}

private fun isSystemExtPath(relStr: String): Boolean = relStr == "system_ext" ||
    relStr.startsWith("system_ext/") ||
    relStr == "system/system_ext" ||
    relStr.startsWith("system/system_ext/")
