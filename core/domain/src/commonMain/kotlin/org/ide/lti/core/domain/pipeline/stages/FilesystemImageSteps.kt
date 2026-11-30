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

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.Ext4
import io.ltirom.tooling.operations.F2fs
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.ext4MeasureKey
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.ext4TrialKey
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.f2fsPrepareKey
import org.ide.lti.core.domain.pipeline.stages.BuildFlashableZipStage.Companion.f2fsTrialKey
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.Ext4Image
import org.ide.lti.core.domain.pipeline.toolkit.F2fsImage
import io.ltirom.tooling.adapters.dumpe2fs.ExecuteCommand as Dumpe2fsCommand
import io.ltirom.tooling.adapters.e2fsck.ExecuteCommand as E2fsckCommand
import io.ltirom.tooling.adapters.e2fsdroid.ExecuteCommand as E2fsdroidCommand
import io.ltirom.tooling.adapters.fsckf2fs.ExecuteCommand as FsckF2fsCommand
import io.ltirom.tooling.adapters.make_f2fs.ExecuteCommand as MakeF2fsCommand
import io.ltirom.tooling.adapters.mkdir.ExecuteCommand as MkdirCommand
import io.ltirom.tooling.adapters.mke2fs.ExecuteCommand as Mke2fsCommand
import io.ltirom.tooling.adapters.rm.ExecuteCommand as RmCommand
import io.ltirom.tooling.adapters.sload_f2fs.ExecuteCommand as SloadF2fsCommand
import io.ltirom.tooling.adapters.truncate.ExecuteCommand as TruncateCommand

/** The Build stage's ext4 and F2FS image steps; EROFS is one mkfs.erofs call in the stage itself. */
internal object FilesystemImageSteps {
    private const val MIB = 1024L * 1024
    private const val INODES_PER_MIB = 64

    /**
     * Adds the steps that put [p]'s image in out/images to [steps]: the stock one for a partition kept as shipped,
     * else one built as its filesystem ([erofs] builds EROFS; null until it can be planned). True: an image is there
     * for the steps that follow.
     */
    fun image(
        ctx: StageContext,
        p: String,
        steps: MutableList<PipelineStep>,
        erofs: () -> List<PipelineStep>?,
    ): Boolean = when {
        p in ctx.snapshot.build.keepStock -> KeptPartition.steps(ctx, p, steps)

        else -> ReusedImage.steps(ctx, p, steps) ?: when (BuildFilesystems.of(ctx.snapshot.build, p)) {
            BuildFilesystems.EXT4 -> ext4(ctx, p, steps)
            BuildFilesystems.F2FS -> f2fs(ctx, p, steps)
            else -> erofs()?.let { steps += it } != null
        }
    }

    /**
     * [p] as a read-only ext4 image (`Ext4Image`): measured, built once to learn its size, then built at that
     * size and checked with e2fsck, into [steps]. False while the measure or the trial has not run yet.
     */
    fun ext4(ctx: StageContext, p: String, steps: MutableList<PipelineStep>): Boolean {
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        val dir = ctx.abs("out/ext4/$p")
        val tree = ctx.abs("work/$p")
        val mountPoint = if (p == "system") "/" else "/$p"
        val blockSize = ctx.snapshot.build.blockSize
        val trial = "$dir/trial.img"
        steps += listOf(
            PipelineStep.Tool(MkdirCommand(parents = true, directories = listOf(dir)).toStep(ws), "mkdir ext4 $p"),
            PipelineStep.Tool(
                Ext4.writeSidecars(
                    fsConfig = ToolPath(ctx.abs("work/configs/fs_config-$p")),
                    fileContexts = ToolPath(ctx.abs("work/configs/file_context-$p")),
                    outDir = ToolPath(dir),
                    partition = p,
                ).toStep(ws),
                "ext4 sidecars $p",
            ),
            PipelineStep.Tool(
                Ext4.measureTree(treeDir = ToolPath(tree)).toStep(ws),
                "measure $p",
                ext4MeasureKey(p),
            ),
        )
        val measure = ctx.value(ext4MeasureKey(p))?.let(Ext4Image::parseMeasure) ?: return false
        val trialBlocks = Ext4Image.trialBlocks(measure, blockSize)
        steps += PipelineStep.Tool(RmCommand(force = true, paths = listOf(trial, img)).toStep(ws), "clear ext4 $p")
        steps += PipelineStep.Tool(
            Mke2fsCommand(
                positionalArgs = Ext4Image.mke2fsArgs(p, mountPoint, blockSize, measure.inodes, trial, trialBlocks),
            ).toStep(ws),
            "mke2fs trial $p",
        )
        steps += PipelineStep.Tool(
            E2fsdroidCommand(positionalArgs = Ext4Image.e2fsdroidArgs(mountPoint, dir, tree, trial)).toStep(ws),
            "e2fsdroid trial $p",
        )
        steps += PipelineStep.Tool(
            Dumpe2fsCommand(headerOnly = true, device = trial).toStep(ws),
            "dumpe2fs trial $p",
            ext4TrialKey(p),
        )
        val free = ctx.value(ext4TrialKey(p))?.let(Ext4Image::parseFreeBlocks)
        val content = free?.let { Ext4Image.finalBlocks(trialBlocks, it) }
        val fixed = ctx.snapshot.build.partitionSizeBytes[p]?.div(blockSize)
        if (content != null && fixed != null && fixed < content) {
            steps += tooSmall(p, "ext4", fixed * blockSize, content * blockSize)
        } else if (content != null) {
            // Free space asked for (or a fixed size), with inodes to match (one per 16 KiB), so files can be added.
            val freeMib = ctx.snapshot.build.partitionFreeMib[p] ?: 0
            val blocks = fixed ?: (content + freeMib * MIB / blockSize)
            val inodes = measure.inodes + (blocks - content) * blockSize / MIB * INODES_PER_MIB
            steps += PipelineStep.Tool(RmCommand(force = true, paths = listOf(trial)).toStep(ws), "drop ext4 trial $p")
            steps += PipelineStep.Tool(
                Mke2fsCommand(
                    positionalArgs = Ext4Image.mke2fsArgs(p, mountPoint, blockSize, inodes, img, blocks),
                ).toStep(ws),
                "mke2fs $p",
            )
            steps += PipelineStep.Tool(
                E2fsdroidCommand(positionalArgs = Ext4Image.e2fsdroidArgs(mountPoint, dir, tree, img)).toStep(ws),
                "e2fsdroid $p",
            )
            // The filesystem's own consistency check, read-only (-n): a corrupt image is caught here.
            steps += PipelineStep.Tool(E2fsckCommand(forceNoModify = true, device = img).toStep(ws), "e2fsck $p")
        }
        return free != null
    }

    /**
     * [p] as a read-only F2FS image (`F2fsImage`): a generous trial tells sload's max image size, then it is built
     * at that size and checked with fsck.f2fs, into [steps]. False while the prepare or the trial has not run yet.
     */
    fun f2fs(ctx: StageContext, p: String, steps: MutableList<PipelineStep>): Boolean {
        val ws = ctx.wsPath
        val img = ctx.abs("out/images/$p.img")
        val dir = ctx.abs("out/f2fs/$p")
        val tree = ctx.abs("work/$p")
        val fsConfig = ctx.abs("work/configs/fs_config-$p")
        val mountPoint = if (p == "system") "/" else "/$p"
        val trial = "$dir/trial.img"
        steps += PipelineStep.Tool(MkdirCommand(parents = true, directories = listOf(dir)).toStep(ws), "mkdir f2fs $p")
        steps += PipelineStep.Tool(
            F2fs.writeSidecars(
                fsConfig = ToolPath(fsConfig),
                fileContexts = ToolPath(ctx.abs("work/configs/file_context-$p")),
                outDir = ToolPath(dir),
                partition = p,
                treeDir = ToolPath(tree),
            ).toStep(ws),
            "f2fs prepare $p",
            f2fsPrepareKey(p),
        )
        val prepared = ctx.value(f2fsPrepareKey(p))?.let(F2fsImage::parsePrepare) ?: return false
        fun build(bytes: Long, target: String, label: String, resultKey: String? = null) {
            steps += PipelineStep.Tool(RmCommand(force = true, paths = listOf(target)).toStep(ws), "clear $label")
            steps += PipelineStep.Tool(
                TruncateCommand(size = bytes.toString(), files = listOf(target)).toStep(ws),
                "size $label",
            )
            steps += PipelineStep.Tool(
                MakeF2fsCommand(positionalArgs = F2fsImage.makeArgs(prepared.rootOwner, target)).toStep(ws),
                "make_f2fs $label",
            )
            steps += PipelineStep.Tool(
                SloadF2fsCommand(
                    positionalArgs = F2fsImage.sloadArgs(fsConfig, "$dir/file_contexts", mountPoint, tree, target),
                ).toStep(ws),
                "sload_f2fs $label",
                resultKey,
            )
        }
        build(F2fsImage.trialBytes(prepared.measure), trial, "trial $p", f2fsTrialKey(p))
        val maxMib = ctx.value(f2fsTrialKey(p))?.let(F2fsImage::parseMaxImageMib)
        val content = maxMib?.let(F2fsImage::finalBytes)
        val fixed = ctx.snapshot.build.partitionSizeBytes[p]
        if (content != null && fixed != null && fixed < content) {
            steps += tooSmall(p, "F2FS", fixed, content)
        } else if (content != null) {
            steps += PipelineStep.Tool(RmCommand(force = true, paths = listOf(trial)).toStep(ws), "drop f2fs trial $p")
            build(fixed ?: content, img, p)
            // The filesystem's own consistency check, without fixing anything: a corrupt image is caught here.
            steps += PipelineStep.Tool(
                FsckF2fsCommand(dryRun = true, force = true, image = img).toStep(ws),
                "fsck.f2fs $p",
            )
        }
        return maxMib != null
    }

    /** A fixed size ([org.ide.lti.core.model.workspace.BuildSettings.partitionSizeBytes]) the content does not fit. */
    private fun tooSmall(p: String, fs: String, fixedBytes: Long, neededBytes: Long) =
        PipelineStep.Check("partition size $p") {
            "PARTITION_TOO_SMALL: $p needs ${neededBytes.ceilKib()} KiB as $fs, but its size is set to " +
                "${fixedBytes / KIB} KiB. Raise it in Build & Sign > Compression, or set it back to automatic."
        }

    private const val KIB = 1024L

    private fun Long.ceilKib(): Long = (this + KIB - 1) / KIB
}
