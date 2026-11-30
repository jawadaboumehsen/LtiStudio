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
import io.ltirom.tooling.operations.Avb
import io.ltirom.tooling.operations.Partition
import org.ide.lti.core.domain.pipeline.PipelineStep
import org.ide.lti.core.domain.pipeline.StageContext
import org.ide.lti.core.domain.pipeline.toolkit.BuildFilesystems
import org.ide.lti.core.domain.pipeline.toolkit.FormatDetector
import org.ide.lti.core.domain.pipeline.toolkit.FsTypes
import io.ltirom.tooling.adapters.xxd.ExecuteCommand as XxdCommand

/**
 * A dynamic partition packaged as shipped (`BuildSettings.keepStock`): its stock image is used instead of one built
 * from work/, so a build rebuilds only the partitions it changes. The stock image is copied, its vendor footer erased,
 * and it then goes through the same read-back verify, hash and workspace-key footer as a built image. Refused when the
 * partition's tree or sidecars differ from stock: those changes would silently not reach the phone.
 */
internal object KeptPartition {
    fun diffKey(p: String): String = "image.$p.kept.diff"

    fun fsKey(p: String): String = "image.$p.kept.fs"

    private const val SHOWN = 10

    /** Adds [p]'s steps to [steps]; true: an image is in out/images for the steps that follow. */
    fun steps(ctx: StageContext, p: String, steps: MutableList<PipelineStep>): Boolean {
        val ws = ctx.wsPath
        val extracted = FirmwareExtractionStage.EXTRACTED
        val stock = ctx.abs("$extracted/$p.img")
        val img = ctx.abs("out/images/$p.img")
        steps += PipelineStep.Tool(
            command = Partition.unchanged(
                workTree = ToolPath(ctx.abs("work/$p")),
                stockTree = ToolPath(ctx.abs("$extracted/$p")),
                workFsConfig = ToolPath(ctx.abs("work/configs/fs_config-$p")),
                stockFsConfig = ToolPath(ctx.abs("$extracted/fs_config-$p")),
                workFileContext = ToolPath(ctx.abs("work/configs/file_context-$p")),
                stockFileContext = ToolPath(ctx.abs("$extracted/file_context-$p")),
            ).toStep(ws),
            label = "compare $p with stock",
            resultKey = diffKey(p),
        )
        steps += PipelineStep.Check("$p unchanged from stock") { values ->
            values[diffKey(p)]?.lines()?.map(String::trim)?.filter(String::isNotEmpty)?.takeIf { it.isNotEmpty() }
                ?.let {
                    "KEPT_PARTITION_CHANGED: $p is kept as shipped, but work/$p differs from its stock image: " +
                        it.take(SHOWN).joinToString() + ". Build it instead (Build & Sign > Partitions), or undo " +
                        "those changes."
                }
        }
        steps += PipelineStep.Tool(
            command = XxdCommand(plain = true, seek = "1024", length = "64", file = stock).toStep(ws),
            label = "read stock $p superblock",
            resultKey = fsKey(p),
        )
        steps += PipelineStep.Tool(
            Partition.copyStock(stockImage = ToolPath(stock), destImage = ToolPath(img)).toStep(ws),
            "copy stock $p",
        )
        steps += PipelineStep.Tool(
            Avb.eraseFooterIfPresent(image = ToolPath(img)).toStep(ws, pinnedTools = ctx.toolPaths),
            "erase stock footer $p",
        )
        return true
    }

    /** The filesystem of [p]'s image: the stock one's for a kept partition (once read), else the build's choice. */
    fun imageFilesystem(ctx: StageContext, p: String): String =
        ctx.value(fsKey(p))?.takeIf { p in ctx.snapshot.build.keepStock }
            ?.let { FsTypes.fromSuperblock(FormatDetector.fromHex(it.trim())).name.lowercase() }
            ?: BuildFilesystems.of(ctx.snapshot.build, p)
}
