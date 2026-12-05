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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.ide.lti.core.common.utils.runCatchingCancellable
import org.ide.lti.core.domain.pipeline.HostRequest
import org.ide.lti.core.domain.pipeline.HostStepPort
import org.ide.lti.core.domain.pipeline.configuration.ValidationError
import org.ide.lti.core.domain.pipeline.configuration.ValidationReport
import org.ide.lti.core.domain.pipeline.stages.CoverageFixRequest
import org.ide.lti.core.domain.pipeline.stages.TreeEditSidecars
import org.ide.lti.core.domain.pipeline.stages.TreeEdits
import org.ide.lti.core.domain.pipeline.text.EntryKind
import org.ide.lti.core.domain.pipeline.text.PlatformMetadata
import org.ide.lti.core.domain.pipeline.text.SidecarEditor
import org.ide.lti.core.domain.pipeline.toolkit.CoverageCheckRequest
import org.ide.lti.core.domain.pipeline.toolkit.CoverageFix
import org.ide.lti.core.domain.pipeline.toolkit.CoverageGate
import org.ide.lti.core.domain.pipeline.toolkit.CoverageResult
import org.ide.lti.core.domain.pipeline.toolkit.CoverageRule
import org.ide.lti.core.domain.plugin.ApkJarOutcome
import org.ide.lti.core.domain.plugin.ApplyModules
import org.ide.lti.core.domain.plugin.COMPONENT_EDITS_UNCHECKED
import org.ide.lti.core.domain.plugin.CheckModules
import org.ide.lti.core.domain.plugin.ConcreteMutationPlan
import org.ide.lti.core.domain.plugin.ConcreteOperation
import org.ide.lti.core.domain.plugin.EffectKind
import org.ide.lti.core.domain.plugin.FileMutationPort
import org.ide.lti.core.domain.plugin.LabModules
import org.ide.lti.core.domain.plugin.LabRow
import org.ide.lti.core.domain.plugin.LabStatus
import org.ide.lti.core.domain.plugin.MutationContext
import org.ide.lti.core.domain.plugin.MutationEffect
import org.ide.lti.core.domain.plugin.MutationOutcome
import org.ide.lti.core.domain.plugin.shortMember
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.model.plugin.FileMetadata
import org.ide.lti.core.model.plugin.PartitionPath
import org.ide.lti.core.model.run.StageId
import org.ide.lti.core.model.workspace.Workspace
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Runs the Patches/Mods stage's [ApplyModules] in the app: the plans are applied by [files] straight to the
 * workspace's work tree in WSL, through its `\\wsl.localhost\<distro>\…` path, and every file a plan adds or
 * deletes gets its `fs_config` / `file_context` entries so the image build labels it.
 */
class ModuleHostSteps(
    private val files: FileMutationPort = FileMutationAdapter(),
    /** Runs apktool, signapk and zipalign for bytecode edits; null in apps that cannot reach the build service. */
    private val execution: PipelineExecutionPort? = null,
    /** The WSL distribution the workspaces live in; null when setup has not found one. */
    private val distro: () -> String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : HostStepPort {

    override suspend fun run(workspace: Workspace, request: HostRequest): String = withContext(ioDispatcher) {
        yield()
        when (request) {
            is ApplyModules -> applyModules(workspace, request)
            is CheckModules -> labRows(workspace, request.apply).summary()
            is LabModules -> LabRow.encode(labRows(workspace, request.apply, request.decode))
            is CoverageCheckRequest -> checkCoverage(workspace, request)
            is CoverageFixRequest -> fixCoverage(workspace, request)
            is TreeEditSidecars -> moveTreeEditSidecars(workspace, request)
            else -> error("unsupported host request ${request::class.simpleName}")
        }
    }

    /**
     * Applies every enabled mod's plan to work/ in order: file operations, then APK/JAR edits; returns the applied
     * operations.
     */
    private suspend fun applyModules(workspace: Workspace, request: ApplyModules): String {
        val work = workTree(workspace)
        val ctx = MutationContext(
            workTreeRelPath = work.toString(),
            partitionRoots = request.partitions.filter { Files.isDirectory(work.resolve(it)) }.associateWith { it },
        )
        val bytecode by lazy { bytecodeAdapter(workspace, work, request.platformKeyRef) }
        var changes = 0
        try {
            request.plans.forEach { plan ->
                yield()
                val key = "${plan.publisher}:${plan.id}:${plan.version}"
                val effects = plan.operations.runs { it.isComponentEdit() }.flatMap { (components, ops) ->
                    if (components) {
                        applyComponents(bytecode, ops, ctx, work, request, key)
                    } else {
                        applyFiles(plan.copy(operations = ops), ctx, work, request, key)
                    }
                }
                // Each plugin's own owner/mode/label: operation ids are only unique within one plan.
                val metadata = plan.operations.filterIsInstance<ConcreteOperation.Copy>()
                    .mapNotNull { op -> op.metadata?.let { op.id to it } }.toMap()
                yield()
                updateSidecars(work, effects, metadata)
                changes += effects.size
            }
        } catch (e: Throwable) {
            // work/ now holds part of the mods: the next build assembles it again rather than patch it twice.
            runCatchingCancellable {
                Files.deleteIfExists(
                    work.parent.resolve(".cache/${StageId.WORK_TREE_ASSEMBLY.name}.key"),
                )
            }
            throw e
        }
        return "ok: $changes change(s) from ${request.plans.size} module(s)"
    }

    /**
     * Each operation of [request]'s plans checked against the work tree without changing it, in plan order and each
     * against what the earlier ones left (the build applies them that way). APK/JAR edits need the package decoded:
     * with [decode] each package is decoded once and they are applied to it in memory ([componentVerdicts]),
     * otherwise only the build checks them, which is said, not passed over.
     */
    private suspend fun labRows(workspace: Workspace, request: ApplyModules, decode: Boolean = false): List<LabRow> {
        val work = workTree(workspace)
        val ctx = MutationContext(
            workTreeRelPath = work.toString(),
            partitionRoots = request.partitions.filter { Files.isDirectory(work.resolve(it)) }.associateWith { it },
        )
        val staged = mutableMapOf<String, String>()
        val mixedTargets = mixedComponentTargets(request.plans)
        val rows = request.plans.flatMap { plan ->
            yield()
            val mod = "${plan.publisher}:${plan.id}"
            val fileOps = plan.operations.filterNot { it.isComponentEdit() }
                .filterNot { it.targetPartitionPath().normalizedLabTarget() in mixedTargets }
            val outcome = files.previewAfter(
                plan.copy(operations = fileOps),
                ctx,
                request.assetRoots["$mod:${plan.version}"].orEmpty(),
                staged,
            )
            val errors = (outcome as? MutationOutcome.Refused)?.report?.errors.orEmpty().groupBy { it.objectId }
            plan.operations.map { op ->
                val refusal = errors[op.id]?.joinToString("; ") { "${it.code}: ${it.message}" }
                when {
                    op.targetPartitionPath().normalizedLabTarget() in mixedTargets -> LabRow(
                        mod,
                        op.id,
                        LabStatus.UNCHECKED,
                        "this package has both file-level and APK/JAR edits; " +
                            "\"Also check APK/JAR edits\" simulates them together in their original order",
                    )

                    op is ConcreteOperation.ApkJarPatch -> LabRow(
                        mod,
                        op.id,
                        LabStatus.UNCHECKED,
                        "edits ${op.target.partition}/${op.target.relativePath}: checked when the build decodes it",
                    )

                    refusal != null -> LabRow(mod, op.id, LabStatus.REFUSED, refusal)

                    else -> LabRow(mod, op.id, LabStatus.CHECKED)
                }
            } + plan.notApplicable.map { LabRow(mod, it.operationId, LabStatus.NOT_APPLICABLE, it.reason) }
        }
        if (!decode || rows.none { it.status == LabStatus.UNCHECKED }) return rows
        val values = buildValues(work, request)
        val edits = request.plans.flatMap { plan ->
            plan.operations.filter { it.isComponentEdit() }.map {
                "${plan.publisher}:${plan.id}" to it.withValues(
                    values,
                )
            }
        }
        val adapter = bytecodeAdapter(workspace, work, request.platformKeyRef)
        val verdicts = componentVerdicts(adapter, edits, ctx, mixedTargets) + if (mixedTargets.isEmpty()) {
            emptyMap()
        } else {
            sandboxVerdicts(
                Sandbox(work, work.parent.resolve(".cache").resolve("lab-sandbox"), request.assetRoots),
                files,
                adapter,
                request.plans,
                mixedTargets,
            ) { it.withValues(values) }
        }
        return rows.map { verdicts[it.mod to it.operationId] ?: it }
    }

    /** Consecutive runs of operations of one kind, in plan order: a later copy still lands after an earlier edit. */
    private fun <T> List<T>.runs(kind: (T) -> Boolean): List<Pair<Boolean, List<T>>> =
        fold(mutableListOf<Pair<Boolean, MutableList<T>>>()) { acc, op ->
            val k = kind(op)
            if (acc.lastOrNull()?.first == k) acc.last().second += op else acc += k to mutableListOf(op)
            acc
        }

    /** Applies one mod's file operations and writes the sidecar lines of the files they added or deleted. */
    private suspend fun applyFiles(
        plan: ConcreteMutationPlan,
        ctx: MutationContext,
        work: Path,
        request: ApplyModules,
        key: String,
    ): List<MutationEffect> {
        val effects = when (val outcome = files.apply(plan, ctx, request.assetRoots[key].orEmpty())) {
            is MutationOutcome.Applied -> outcome.effects
            is MutationOutcome.Refused -> refused(key, outcome.report.errors)
        }
        val copies = plan.operations.filter { it is ConcreteOperation.Copy || it is ConcreteOperation.Replace }
            .map { it.id }.toSet()
        val copied = effects.filter { it.operationId in copies }
        if (copied.isNotEmpty()) {
            val values = buildValues(work, request)
            copied.forEach {
                yield()
                fillValues(work.resolve(it.partition).resolve(it.relativePath), values)
            }
        }
        return effects
    }

    /** Applies one mod's APK/JAR edits, with the build values filled in, through the decode/rebuild adapter. */
    @Suppress("LongParameterList")
    private suspend fun applyComponents(
        bytecode: ApkJarMutationAdapter,
        ops: List<ConcreteOperation>,
        ctx: MutationContext,
        work: Path,
        request: ApplyModules,
        key: String,
    ): List<MutationEffect> {
        val values = buildValues(work, request)
        return when (val outcome = bytecode.apply(ops.map { it.withValues(values) }, ctx)) {
            is ApkJarOutcome.Applied -> outcome.effects
            is ApkJarOutcome.Refused -> refused(key, outcome.report.errors)
        }
    }

    /**
     * Values only the workspace knows, written where a plugin puts `{{name}}` (bytecode edits, copied text files):
     * `platform.certificate` (DER hex of the platform certificate, LtiRom's signature patch),
     * `platform.certificate.pem` (the certificate itself, for otacerts.zip) and, from the
     * firmware's vbmeta.img, `vbmeta.size`, `vbmeta.publickey.offset`, `vbmeta.publickey.size` (prophide).
     */
    private fun buildValues(work: Path, request: ApplyModules): Map<String, String> {
        val values = mutableMapOf<String, String>()
        val pem = work.parent.resolve("${request.platformKeyRef}.x509.pem")
        if (Files.isRegularFile(pem)) {
            val base64 = Files.readAllLines(pem).filterNot { it.startsWith("-----") }.joinToString("")
            val der = java.util.Base64.getMimeDecoder().decode(base64)
            values["platform.certificate"] = der.joinToString("") { "%02x".format(it) }
            values["platform.certificate.pem"] = Files.readString(pem)
        }
        val vbmeta = work.parent.resolve("firmware").resolve("extracted").resolve("vbmeta.img")
        val bytes = if (Files.isRegularFile(
                vbmeta,
            )
        ) {
            Files.newInputStream(vbmeta).use { it.readNBytes(AVB_HEADER) }
        } else {
            null
        }
        // Only a whole AVB header ("AVB0") gives values; a short or foreign file gives none, so only a plugin that
        // asks for them fails ("no value for {{vbmeta.size}}"), never an unrelated copy.
        if (bytes != null && bytes.size == AVB_HEADER && String(bytes, 0, AVB_MAGIC.length) == AVB_MAGIC) {
            // AVB header: authentication / auxiliary block sizes at 12 / 20, public key offset / size at 64 / 72.
            val header = java.nio.ByteBuffer.wrap(bytes)
            val auth = header.getLong(12)
            values["vbmeta.size"] = (AVB_HEADER + auth + header.getLong(20)).toString()
            values["vbmeta.publickey.offset"] = (AVB_HEADER + auth + header.getLong(64)).toString()
            values["vbmeta.publickey.size"] = header.getLong(72).toString()
        }
        return values
    }

    /** Writes the build values into a copied text file, or the text members of a copied zip, that ask for them. */
    private fun fillValues(file: Path, values: Map<String, String>) {
        val zip = file.fileName.toString().endsWith(".zip")
        if (!Files.isRegularFile(file) || Files.size(file) > if (zip) ZIP_EXPANDED_LIMIT else TEXT_LIMIT) return
        val bytes = Files.readAllBytes(file)
        val filled = if (zip) fillZip(bytes, values) else fill(bytes, values)
        filled?.let { Files.write(file, it) }
    }

    /** The text with its values written, or null when it is binary or asks for none. */
    private fun fill(bytes: ByteArray, values: Map<String, String>): ByteArray? {
        val text = bytes.takeIf { 0.toByte() !in it }?.let(::String)?.takeIf { BUILD_VALUE.find(it) != null }
            ?: return null
        val filled = values.entries.fold(text) { acc, (name, value) -> acc.replace("{{$name}}", value) }
        BUILD_VALUE.find(filled)?.let { error("no value for ${it.value}") }
        return filled.toByteArray()
    }

    /** A copied zip with the build values filled into its text members; null when it has none to fill. */
    private fun fillZip(bytes: ByteArray, values: Map<String, String>): ByteArray? {
        // Read with a cap: a small zip of highly compressible members must not expand without bound in memory.
        var expanded = 0L
        val members = java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.map { entry ->
                val content = zip.readNBytes((ZIP_EXPANDED_LIMIT - expanded + 1).toInt())
                expanded += content.size
                check(expanded <= ZIP_EXPANDED_LIMIT) {
                    "${entry.name}: the copied zip expands beyond ${ZIP_EXPANDED_LIMIT / MIB} MiB; " +
                        "values are not filled in it"
                }
                entry.name to content
            }.toList()
        }
        val filled = members.map { (name, content) -> Triple(name, content, fill(content, values)) }
        if (filled.none { it.third != null }) return null
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            filled.forEach { (name, content, new) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(new ?: content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** This APK/JAR edit with the build values filled into its texts; other operations as they are. */
    private fun ConcreteOperation.withValues(values: Map<String, String>): ConcreteOperation =
        if (this !is ConcreteOperation.ApkJarPatch) {
            this
        } else {
            copy(
                edits = edits.map { edit ->
                    fun fill(text: String): String {
                        val filled = values.entries.fold(text) { t, (name, value) -> t.replace("{{$name}}", value) }
                        BUILD_VALUE.find(filled)?.let { error("${edit.memberDescriptor}: no value for ${it.value}") }
                        return filled
                    }
                    edit.copy(
                        unifiedDiff = fill(edit.unifiedDiff),
                        xml = edit.xml.map { it.copy(fragment = fill(it.fragment)) },
                    )
                },
            )
        }

    /** Stops the run: mod [key] was refused for [errors]. */
    private fun refused(key: String, errors: List<ValidationError>): Nothing =
        error("$key refused: " + errors.joinToString("; ") { "${it.code}: ${it.message}" })

    /** An edit inside an APK or JAR (applied by decoding it), not a file operation. */
    private fun ConcreteOperation.isComponentEdit() = this is ConcreteOperation.ApkJarPatch

    /** apktool on the build service; the framework tag is the firmware's incremental, as LtiRom's apktool.sh. */
    private fun bytecodeAdapter(workspace: Workspace, work: Path, platformKeyRef: String): ApkJarMutationAdapter {
        val port = checkNotNull(execution) { "this app cannot run apktool" }
        val linuxRoot = checkNotNull(workspace.linuxPath)
        val uncRoot = work.parent.toString()
        val buildProp = Files.readString(work.resolve("system").resolve("system").resolve("build.prop"))
        val tag = buildProp.lineSequence().firstOrNull { it.startsWith("ro.build.version.incremental=") }
            ?.substringAfter('=')?.trim() ?: "default"
        return ApkJarMutationAdapter(
            ApktoolComponentPort(
                port = port,
                ws = workspace,
                frameworkTag = tag,
                platformKeyRef = platformKeyRef,
                toLinux = { path -> linuxRoot + path.removePrefix(uncRoot).replace('\\', '/') },
                toWindows = { path -> Path.of(uncRoot + path.removePrefix(linuxRoot).replace('/', '\\')) },
            ),
        )
    }

    /** The workspace's work/ folder as a Windows path through \\wsl.localhost. */
    private fun workTree(workspace: Workspace): Path {
        val linux = checkNotNull(workspace.linuxPath) { "workspace ${workspace.id} has no WSL folder" }
        val name = checkNotNull(workspace.environmentId?.distro ?: distro()) { "no WSL distribution is selected" }
        return Path.of("\\\\wsl.localhost\\$name\\" + linux.trim('/').replace('/', '\\'), "work")
    }

    /** One read and one write of each partition's two sidecars, whatever the number of changes. */
    private suspend fun updateSidecars(work: Path, effects: List<MutationEffect>, metadata: Map<String, FileMetadata>) {
        effects.filter { it.kind == EffectKind.DELETED || it.kind == EffectKind.CREATED || it.operationId in metadata }
            .groupBy { it.partition }
            .forEach { (partition, changes) ->
                yield()
                val fsFile = work.resolve("configs").resolve("fs_config-$partition")
                val ctxFile = work.resolve("configs").resolve("file_context-$partition")
                var fs = Files.readString(fsFile)
                var ctx = Files.readString(ctxFile)
                val platform = platformOf(work)
                changes.forEach { change ->
                    if (change.kind == EffectKind.DELETED) {
                        fs = SidecarEditor.withoutFsConfig(fs, partition, listOf(change.relativePath))
                        ctx = SidecarEditor.withoutFileContext(ctx, partition, listOf(change.relativePath))
                        val prefix = "${change.relativePath}/"
                        val fsChildren = fs.lineSequence()
                            .map { it.substringBefore(' ') }
                            .filter { it.startsWith("$partition/$prefix") }
                            .map { it.removePrefix("$partition/") }
                            .toList()
                        if (fsChildren.isNotEmpty()) {
                            fs = SidecarEditor.withoutFsConfig(fs, partition, fsChildren)
                        }
                    } else if (change.kind == EffectKind.CREATED || change.kind == EffectKind.REPLACED) {
                        val entry = work.resolve(partition).resolve(change.relativePath)
                        val isDir = Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)
                        val meta = metadata[change.operationId]
                        fs = SidecarEditor.withFsConfig(fs, partition, change.relativePath, isDir, meta, platform)
                        ctx = SidecarEditor.withFileContext(
                            ctx,
                            partition,
                            change.relativePath,
                            meta?.label,
                            kindOf(entry),
                            platform,
                        )
                    }
                }
                Files.writeString(fsFile, fs)
                Files.writeString(ctxFile, ctx)
            }
    }

    private companion object {
        const val AVB_HEADER = 256
        const val AVB_MAGIC = "AVB0"
        const val TEXT_LIMIT = 256L * 1024
        const val MIB = 1024L * 1024L
        const val ZIP_EXPANDED_LIMIT = 64L * MIB
        val BUILD_VALUE = Regex("""\{\{[a-z]+(\.[a-z]+)+}}""")
    }

    /** Gives every entry of work/ without sidecar lines the lines of its nearest covered parent (scripts). */
    private fun fixCoverage(workspace: Workspace, request: CoverageFixRequest): String {
        val work = workTree(workspace)
        val configs = work.resolve("configs")
        // The validator refuses bad lines before a build starts; any left here are skipped.
        val rules = CoverageRule.parse(request.rules).first
        // The ROM's own file_contexts rules and fs_config tables label new files as Android's build would.
        val platform = platformOf(work)
        var added = 0
        for (partition in request.partitions.filter { Files.isDirectory(work.resolve(it)) }) {
            val partDir = work.resolve(partition)
            val fsFile = configs.resolve("fs_config-$partition")
            val ctxFile = configs.resolve("file_context-$partition")
            val fsText = if (Files.isRegularFile(fsFile)) Files.readString(fsFile) else ""
            val ctxText = if (Files.isRegularFile(ctxFile)) Files.readString(ctxFile) else ""
            val missing = CoverageGate.check(partition, treePaths(partDir), fsText, ctxText)
            if (missing.isClean) continue
            Files.writeString(
                fsFile,
                CoverageFix.fixFsConfig(
                    fsText,
                    partition,
                    missing.uncoveredFsConfig,
                    isDirectory = { Files.isDirectory(partDir.resolve(it), LinkOption.NOFOLLOW_LINKS) },
                    rules = rules,
                    platform = platform,
                ),
            )
            Files.writeString(
                ctxFile,
                CoverageFix.fixFileContexts(
                    ctxText,
                    partition,
                    missing.uncoveredContexts,
                    rules = rules,
                    kindOf = { kindOf(partDir.resolve(it)) },
                    platform = platform,
                ),
            )
            added += (missing.uncoveredFsConfig + missing.uncoveredContexts).distinct().size
        }
        return """{"added":$added}"""
    }

    /** The fs_config and SELinux lines follow each renamed or deleted item (the files were moved in WSL). */
    private fun moveTreeEditSidecars(workspace: Workspace, request: TreeEditSidecars): String {
        val configs = workTree(workspace).resolve("configs")
        request.edits.map { it.partition }.distinct().forEach { partition ->
            val fsFile = configs.resolve("fs_config-$partition")
            val ctxFile = configs.resolve("file_context-$partition")
            if (!Files.isRegularFile(fsFile) || !Files.isRegularFile(ctxFile)) return@forEach
            val (fs, ctx) = TreeEdits.sidecars(
                partition,
                request.edits,
                Files.readString(fsFile),
                Files.readString(ctxFile),
            )
            Files.writeString(fsFile, fs)
            Files.writeString(ctxFile, ctx)
        }
        return """{"edits":${request.edits.size}}"""
    }

    /** The work-tree files with no fs_config or file_contexts line, as the coverage result. */
    private fun checkCoverage(workspace: Workspace, request: CoverageCheckRequest): String {
        val work = workTree(workspace)
        val configs = work.resolve("configs")
        val uncoveredFs = mutableListOf<String>()
        val uncoveredCtx = mutableListOf<String>()
        val unbuildable = mutableListOf<String>()

        for (partition in request.partitions) {
            val partDir = work.resolve(partition)
            if (!Files.isDirectory(partDir)) continue
            val fsFile = configs.resolve("fs_config-$partition")
            val ctxFile = configs.resolve("file_context-$partition")
            val fsText = if (Files.isRegularFile(fsFile)) Files.readString(fsFile) else ""
            val ctxText = if (Files.isRegularFile(ctxFile)) Files.readString(ctxFile) else ""
            val result = CoverageGate.check(partition, treePaths(partDir), fsText, ctxText)
            uncoveredFs += result.uncoveredFsConfig
            uncoveredCtx += result.uncoveredContexts
            unbuildable += result.unbuildableNames.map { "$partition/$it" }
        }
        return CoverageResult.encode(
            CoverageResult(
                uncoveredFsConfig = uncoveredFs.distinct(),
                uncoveredContexts = uncoveredCtx.distinct(),
                unbuildableNames = unbuildable.distinct(),
            ),
        )
    }

    /**
     * Every entry under [root], relative and with `/`, links included and never followed: each needs its own
     * sidecar lines. Over `\\wsl.localhost` an absolute link (`lib/modules -> /system_dlkm/lib/modules`) cannot be
     * read ("Incorrect function"); it is still an entry, so it is listed and the walk goes on.
     */
    private fun treePaths(root: Path): List<String> {
        val paths = linkedSetOf<String>()
        fun add(p: Path) = root.relativize(p).toString().replace('\\', '/').takeIf { it.isNotBlank() }?.let(paths::add)
        Files.walkFileTree(
            root,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    add(dir)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    add(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    add(file)
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return paths.toList()
    }
}

/** The work tree's labelling rules (absent files are skipped; links are never followed out of work/). */
private fun platformOf(work: Path): PlatformMetadata = PlatformMetadata.load { rel ->
    work.resolve(rel).takeIf { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }?.let(Files::readAllBytes)
}

/** File, folder or link, without following a link. */
private fun kindOf(entry: Path): EntryKind = when {
    Files.isSymbolicLink(entry) -> EntryKind.Link
    Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) -> EntryKind.Directory
    else -> EntryKind.File
}

private const val ERRORS_SHOWN = 3
private const val METHODS_SHOWN = 3
private const val DIFF_LINES = 400

/** Packages whose bytes cannot be previewed independently of their surrounding file operations. */
internal fun mixedComponentTargets(plans: List<ConcreteMutationPlan>): Set<PartitionPath> {
    val operations = plans.flatMap { it.operations }
    val components = operations.filterIsInstance<ConcreteOperation.ApkJarPatch>()
        .map { it.target.normalizedLabTarget() }.toSet()
    return operations.filterNot { it is ConcreteOperation.ApkJarPatch }
        .map { it.targetPartitionPath().normalizedLabTarget() }.filter { it in components }.toSet()
}

/** The same path with `.` and `..` resolved and forward slashes, so the lab matches edits of one file. */
private fun PartitionPath.normalizedLabTarget(): PartitionPath =
    copy(relativePath = Path.of(relativePath).normalize().toString().replace('\\', '/'))

/**
 * The mod lab's APK/JAR check: each package decoded once, every mod's edits of it applied in plan order in memory
 * (`preview`: nothing is rebuilt and the decode is discarded). An edit after a refused one is not reached.
 */
internal suspend fun componentVerdicts(
    adapter: ApkJarMutationAdapter,
    edits: List<Pair<String, ConcreteOperation>>,
    ctx: MutationContext,
    changedFiles: Set<PartitionPath> = emptySet(),
): Map<Pair<String, String>, LabRow> {
    // IDs are unique within a mod only. The adapter's objectId must identify one operation across all mods.
    val original = edits.mapIndexed { index, pair -> "lab-$index" to pair }.toMap()
    val scoped = original.map { (id, pair) ->
        val op = pair.second as ConcreteOperation.ApkJarPatch
        pair.first to op.copy(id = id, target = op.target.normalizedLabTarget())
    }
    val changed = changedFiles.map { it.normalizedLabTarget() }.toSet()
    return scopedComponentVerdicts(adapter, scoped, ctx, changed).values.associate { row ->
        val (mod, op) = original.getValue(row.operationId)
        (mod to op.id) to row.copy(operationId = op.id)
    }
}

/** The lab rows of [edits], per package: decoded once, each mod's edits applied in order, in memory. */
private suspend fun scopedComponentVerdicts(
    adapter: ApkJarMutationAdapter,
    edits: List<Pair<String, ConcreteOperation>>,
    ctx: MutationContext,
    changedFiles: Set<PartitionPath>,
): Map<Pair<String, String>, LabRow> = edits
    .groupBy { (_, op) -> (op as ConcreteOperation.ApkJarPatch).target }
    .flatMap { (target, group) ->
        yield()
        val name = "${target.partition}/${target.relativePath}"
        if (target in changedFiles) {
            return@flatMap group.map { (mod, op) ->
                (mod to op.id) to LabRow(
                    mod,
                    op.id,
                    LabStatus.UNCHECKED,
                    "$name also has file-level edits; the build checks these operations in their original order",
                )
            }
        }
        when (val outcome = adapter.apply(group.map { it.second }, ctx, preview = true)) {
            is ApkJarOutcome.Applied -> {
                val methods = outcome.receipts.flatMap { it.changedMethods }.distinct()
                // The package's changes from every mod: counted, with the first few by short name.
                val said = "applies to $name" + methods.takeIf { it.isNotEmpty() }?.let { all ->
                    val more = if (all.size > METHODS_SHOWN) ", +${all.size - METHODS_SHOWN} more" else ""
                    "; the package's edits change ${all.size}: " +
                        all.take(METHODS_SHOWN).joinToString(transform = ::shortMember) + more
                }.orEmpty()
                val lines = outcome.receipts.flatMap { it.diffs.entries }
                    .flatMap { (member, hunk) -> listOf("=== $member") + hunk }
                val cut = lines.size - DIFF_LINES
                val detail = (lines.take(DIFF_LINES) + listOfNotNull("… ($cut more lines)".takeIf { cut > 0 }))
                    .joinToString("\n")
                // The package's before/after goes with its first edit only: every edit of it shares one decode.
                val files = outcome.receipts.flatMap { it.diffs.keys }.distinct()
                group.mapIndexed { i, (mod, op) ->
                    val row = LabRow(mod, op.id, LabStatus.CHECKED, said)
                    (mod to op.id) to if (i == 0) row.copy(detail = detail, methods = methods, files = files) else row
                }
            }

            is ApkJarOutcome.Refused -> {
                val errors = outcome.report.errors.groupBy { it.objectId }
                val all = outcome.report.errors.joinToString("; ") { "${it.code}: ${it.message}" }
                val first = group.indexOfFirst { it.second.id in errors }
                group.mapIndexed { i, (mod, op) ->
                    val row = when {
                        op.id in errors || first < 0 -> LabRow(
                            mod,
                            op.id,
                            LabStatus.REFUSED,
                            errors[op.id]?.joinToString("; ") { "${it.code}: ${it.message}" } ?: all,
                        )

                        i > first -> LabRow(
                            mod,
                            op.id,
                            LabStatus.UNCHECKED,
                            "not reached: an earlier edit of $name was refused",
                        )

                        else -> LabRow(mod, op.id, LabStatus.CHECKED, "applies to $name")
                    }
                    (mod to op.id) to row
                }
            }
        }
    }.toMap()

/** Where [sandboxVerdicts] works: the real [work] tree it copies from, the scratch [root], the mods' assets. */
internal data class Sandbox(val work: Path, val root: Path, val assetRoots: Map<String, String>)

/**
 * The packages that both file operations and APK/JAR edits change ([mixed]), simulated together as the build
 * would: each is copied from work/ into the scratch tree (one a mod adds starts absent), then every mod's
 * operations on them run there in plan order, file operations through [files] and APK/JAR edits decoded, edited and
 * rebuilt through [adapter]. work/ is never written; the scratch tree is deleted after. An operation after a refused
 * one on the same package is not reached.
 */
@Suppress("LongParameterList")
internal suspend fun sandboxVerdicts(
    sandbox: Sandbox,
    files: FileMutationPort,
    adapter: ApkJarMutationAdapter,
    plans: List<ConcreteMutationPlan>,
    mixed: Set<PartitionPath>,
    prepare: (ConcreteOperation) -> ConcreteOperation,
): Map<Pair<String, String>, LabRow> = withContext(Dispatchers.IO) {
    val root = sandbox.root
    root.toFile().deleteRecursively()
    try {
        mixed.forEach { target ->
            val from = sandbox.work.resolve(target.partition).resolve(target.relativePath)
            val to = root.resolve(target.partition).resolve(target.relativePath)
            Files.createDirectories(to.parent)
            // A link in work/ is not followed out of it.
            if (Files.isRegularFile(from, LinkOption.NOFOLLOW_LINKS)) Files.copy(from, to)
        }
        val ctx = MutationContext(root.toString(), mixed.map { it.partition }.distinct().associateWith { it })
        val run = SandboxRun(sandbox, files, adapter, ctx, prepare)
        plans.forEach { plan -> run.simulate(plan, mixed) }
        run.rows
    } finally {
        withContext(NonCancellable) { runCatching { root.toFile().deleteRecursively() } }
    }
}

/** [sandboxVerdicts]' state across the mods: the rows so far, and the packages a refusal stopped. */
private class SandboxRun(
    private val sandbox: Sandbox,
    private val files: FileMutationPort,
    private val adapter: ApkJarMutationAdapter,
    private val ctx: MutationContext,
    private val prepare: (ConcreteOperation) -> ConcreteOperation,
) {
    val rows = mutableMapOf<Pair<String, String>, LabRow>()
    private val stopped = mutableMapOf<PartitionPath, String>()

    /** [plan]'s operations on the [mixed] packages, in order, as runs of one kind. */
    suspend fun simulate(plan: ConcreteMutationPlan, mixed: Set<PartitionPath>) {
        val mod = "${plan.publisher}:${plan.id}"
        val ops = plan.operations.filter { it.labTarget() in mixed }
        ops.kindRuns().forEach { (components, run) ->
            yield()
            val (ready, blocked) = run.partition { it.labTarget() !in stopped }
            blocked.forEach {
                rows[mod to it.id] = LabRow(
                    mod,
                    it.id,
                    LabStatus.UNCHECKED,
                    stopped.getValue(it.labTarget()),
                )
            }
            if (ready.isNotEmpty()) apply(plan, mod, components, ready)
        }
    }

    private suspend fun apply(
        plan: ConcreteMutationPlan,
        mod: String,
        components: Boolean,
        ready: List<ConcreteOperation>,
    ) {
        val result = if (components) {
            simulateComponents(adapter, ready.map(prepare), ctx)
        } else {
            simulateFiles(files, plan.copy(operations = ready), ctx, sandbox.assetRoots["$mod:${plan.version}"])
        }
        ready.forEach { op -> rows[mod to op.id] = sandboxRow(mod, op, result) }
        if (result.errors.isEmpty()) return
        ready.forEach { stopped[it.labTarget()] = "not reached: an earlier operation on ${it.labName()} was refused" }
    }
}

/** One run's outcome in the sandbox: errors by operation id, and the methods the APK/JAR edits changed. */
private data class SandboxResult(val errors: Map<String, String>, val methods: List<String> = emptyList())

private suspend fun simulateComponents(
    adapter: ApkJarMutationAdapter,
    ops: List<ConcreteOperation>,
    ctx: MutationContext,
): SandboxResult = when (val outcome = adapter.apply(ops, ctx)) {
    is ApkJarOutcome.Applied -> SandboxResult(emptyMap(), outcome.receipts.flatMap { it.changedMethods }.distinct())
    is ApkJarOutcome.Refused -> SandboxResult(outcome.report.byOperation())
}

private suspend fun simulateFiles(
    files: FileMutationPort,
    plan: ConcreteMutationPlan,
    ctx: MutationContext,
    assetRoot: String?,
): SandboxResult = when (val outcome = files.apply(plan, ctx, assetRoot.orEmpty())) {
    is MutationOutcome.Applied -> SandboxResult(emptyMap())
    is MutationOutcome.Refused -> SandboxResult(outcome.report.byOperation())
}

private fun ValidationReport.byOperation(): Map<String, String> = errors.groupBy { it.objectId.orEmpty() }
    .mapValues { (_, list) -> list.joinToString("; ") { "${it.code}: ${it.message}" } }

private fun sandboxRow(mod: String, op: ConcreteOperation, result: SandboxResult): LabRow {
    val name = op.labName()
    val error = result.errors[op.id]
    return when {
        error != null -> LabRow(mod, op.id, LabStatus.REFUSED, error)

        result.errors.isNotEmpty() -> LabRow(
            mod,
            op.id,
            LabStatus.UNCHECKED,
            "not reached: another operation of this mod on $name was refused",
        )

        else -> {
            val methods = result.methods.takeIf { it.isNotEmpty() && op is ConcreteOperation.ApkJarPatch }?.let { all ->
                val more = if (all.size > METHODS_SHOWN) ", +${all.size - METHODS_SHOWN} more" else ""
                "; changes " + all.take(METHODS_SHOWN).joinToString(transform = ::shortMember) + more
            }.orEmpty()
            val changed = result.methods.takeIf { op is ConcreteOperation.ApkJarPatch }.orEmpty()
            LabRow(mod, op.id, LabStatus.CHECKED, "simulated with the other edits of $name in plan order$methods")
                .copy(methods = changed)
        }
    }
}

/** Consecutive runs of file operations or APK/JAR edits, in plan order. */
private fun List<ConcreteOperation>.kindRuns(): List<Pair<Boolean, List<ConcreteOperation>>> =
    fold(mutableListOf<Pair<Boolean, MutableList<ConcreteOperation>>>()) { acc, op ->
        val k = op is ConcreteOperation.ApkJarPatch
        if (acc.lastOrNull()?.first == k) acc.last().second += op else acc += k to mutableListOf(op)
        acc
    }

private fun ConcreteOperation.labTarget(): PartitionPath = targetPartitionPath().normalizedLabTarget()

private fun ConcreteOperation.labName(): String = labTarget().let { "${it.partition}/${it.relativePath}" }

/** The preflight's mod check: one line per mod the build would refuse, with why; `ok` when none. */
private fun List<LabRow>.summary(): String {
    val refused = filter { it.status == LabStatus.REFUSED }.groupBy { it.mod }.map { (mod, rows) ->
        "${mod.substringAfter(':')}: " + rows.take(ERRORS_SHOWN).joinToString("; ") { "${it.operationId} ${it.reason}" }
    }
    val components = filter { it.status == LabStatus.UNCHECKED }.map { it.mod.substringAfter(':') }.distinct()
    val unchecked = components.takeIf { it.isNotEmpty() }?.joinToString(prefix = COMPONENT_EDITS_UNCHECKED)
    return (refused.ifEmpty { listOf("ok") } + listOfNotNull(unchecked)).joinToString("\n")
}
