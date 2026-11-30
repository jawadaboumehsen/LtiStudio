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

/** One member of an archive: its size unpacked and packed, and how it is packed (`Deflate`, `Store`, `LZMA2:23`). */
data class ArchiveMember(
    val path: String,
    val size: Long?,
    val packedSize: Long?,
    val method: String?,
    val folder: Boolean = false,
)

/**
 * What one level of an archive holds. [format] is read from the file's first bytes; a file
 * that is not an archive (an image, a payload) has no [members], and [notArchive] says so.
 */
data class ArchiveListing(
    val format: PackageFormat,
    val members: List<ArchiveMember> = emptyList(),
    val notArchive: Boolean = false,
)

/**
 * Browses an archive and the archives inside it with 7-Zip (zip, 7z, rar, tar, gz, xz, zstd, bz2) and lz4, which
 * 7-Zip does not read. A chain of members leads inside: each is unpacked into a cache folder in turn, after its
 * first 512 bytes show it is an archive, so opening a 7 GB payload never unpacks it.
 */
object ArchiveBrowser {
    /** Single-stream compressors: one member, unpacked without naming it. */
    private val STREAMS = setOf(
        PackageFormat.Gz,
        PackageFormat.Xz,
        PackageFormat.Zstd,
        PackageFormat.Bz2,
        PackageFormat.Lz4,
        PackageFormat.Brotli,
    )

    /** `ArchiveBrowseOps.list` output for the file named [name] (its last chain member, or the archive itself). */
    fun parse(output: String, name: String): ArchiveListing {
        val lines = output.lines()
        val format = lines.firstOrNull { it.startsWith("magic ") }?.removePrefix("magic ")
            ?.let { FormatDetector.detect(FormatDetector.fromHex(it)) } ?: PackageFormat.Unknown
        // A single stream's one member is the file without its compression suffix (7-Zip may not name it).
        val inner = name.substringAfterLast('/').substringBeforeLast('.').ifEmpty { name }
        return when {
            lines.any { it.startsWith("notarchive ") } -> ArchiveListing(format, notArchive = true)
            "lz4" in lines -> ArchiveListing(format, listOf(ArchiveMember(inner, null, null, "LZ4")))
            else -> members(lines, format, inner)
        }
    }

    private fun members(lines: List<String>, format: PackageFormat, inner: String): ArchiveListing {
        val members = blocks(lines).mapNotNull { fields ->
            val path = fields["Path"]?.takeIf { it.isNotEmpty() } ?: inner.takeIf { format in STREAMS }
                ?: return@mapNotNull null
            ArchiveMember(
                path = path,
                size = fields["Size"]?.toLongOrNull(),
                packedSize = fields["Packed Size"]?.toLongOrNull(),
                method = fields["Method"]?.takeIf { it.isNotEmpty() },
                folder = fields["Folder"] == "+",
            )
        }
        return ArchiveListing(format, members, notArchive = members.isEmpty() && format !in ARCHIVES)
    }

    /** Formats 7-Zip lists members of. */
    private val ARCHIVES =
        STREAMS + setOf(PackageFormat.Zip, PackageFormat.SevenZ, PackageFormat.Rar, PackageFormat.Tar)

    /** `-slt` output as one map per member (`Key = value` lines, a blank line between members). */
    private fun blocks(lines: List<String>): List<Map<String, String>> {
        val all = mutableListOf<Map<String, String>>()
        var current = mutableMapOf<String, String>()
        lines.filterNot { it.startsWith("magic ") }.forEach { line ->
            val eq = line.indexOf(" = ")
            when {
                line.isBlank() -> if (current.isNotEmpty()) {
                    all += current
                    current = mutableMapOf()
                }

                eq > 0 -> current[line.substring(0, eq)] = line.substring(eq + 3)

                // "Path = " with nothing after it ends without the space.
                line.endsWith(" =") -> current[line.removeSuffix(" =")] = ""
            }
        }
        if (current.isNotEmpty()) all += current
        return all
    }
}
