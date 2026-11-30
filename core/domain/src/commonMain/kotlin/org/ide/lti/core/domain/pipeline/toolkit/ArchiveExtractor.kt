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

import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.toStep
import io.ltirom.tooling.operations.Archive
import io.ltirom.tooling.operations.ArchiveStreamTool
import org.ide.lti.core.model.run.StepCommand
import io.ltirom.tooling.adapters.sevenzz.ExtractCommand as SevenZzExtractCommand
import io.ltirom.tooling.adapters.tar.ExecuteCommand as TarCommand
import io.ltirom.tooling.adapters.unzip.ExecuteCommand as UnzipCommand

/**
 * Adapter that produces execution commands for archive extraction and decompression (FR-001).
 *
 * Supports multi-file archives (ZIP, 7z, RAR, TAR) and single-file stream compressors
 * (Gz, Xz, Lz4, Bz2, Zstd, Brotli).
 */
object ArchiveExtractor {

    fun extractionCommand(
        format: PackageFormat,
        archivePath: String,
        destDir: String,
        workingDir: String,
    ): StepCommand = when (format) {
        PackageFormat.Zip -> UnzipCommand(overwrite = true, archive = archivePath, directory = destDir)
            .toStep(workingDir)
        // 7zz is the full 7-Zip: it reads RAR 1.5 to 5 too.
        PackageFormat.SevenZ, PackageFormat.Rar ->
            SevenZzExtractCommand(yes = true, outputDir = destDir, archive = archivePath).toStep(workingDir)
        PackageFormat.Tar -> TarCommand(extractFile = archivePath, directory = destDir).toStep(workingDir)
        PackageFormat.Gz -> singleFileDecompress(ArchiveStreamTool.GZIP, archivePath, destDir, workingDir)
        PackageFormat.Xz -> singleFileDecompress(ArchiveStreamTool.XZ, archivePath, destDir, workingDir)
        PackageFormat.Lz4 -> singleFileDecompress(ArchiveStreamTool.LZ4, archivePath, destDir, workingDir)
        PackageFormat.Bz2 -> singleFileDecompress(ArchiveStreamTool.BZIP2, archivePath, destDir, workingDir)
        PackageFormat.Zstd -> singleFileDecompress(ArchiveStreamTool.ZSTD, archivePath, destDir, workingDir)
        PackageFormat.Brotli -> singleFileDecompress(ArchiveStreamTool.BROTLI, archivePath, destDir, workingDir)
        else -> throw IllegalArgumentException("Format $format is not a generic archive or stream compressor")
    }

    // The paths travel as positional arguments ($1, $2), never inside the script text.
    private fun singleFileDecompress(
        tool: ArchiveStreamTool,
        archivePath: String,
        destDir: String,
        workingDir: String,
    ): StepCommand {
        val outFileName = archivePath.substringAfterLast('/').substringBeforeLast('.')
        return Archive.decompress(
            tool = tool,
            archivePath = ToolPath(archivePath),
            destFile = ToolPath("$destDir/$outFileName"),
        ).toStep(workingDir)
    }
}
