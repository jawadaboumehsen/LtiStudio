/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.plugin.edit

import org.ide.lti.core.domain.plugin.FileMutationCodes

/**
 * The one engine for the text and property edits of a work-tree file, used by the build
 * (`FileMutationAdapter`) and by the SDK's mod check alike. It works on the file's text; reading and writing the
 * file is the caller's.
 */
object FileEdits {

    /** Why [key] cannot be a property key, or null when it can. */
    fun propertyKeyProblem(key: String): String? {
        val invalid = key.isEmpty() || key.first() in COMMENT_STARTS ||
            key.any { it in INVALID_KEY_CHARS || it.isWhitespace() }
        return "Invalid property key '$key': must not be empty, start a comment, or contain '=', whitespace or NUL"
            .takeIf { invalid }
    }

    /** Why [value] cannot be one property's value, or null when it can: another line would be another property. */
    fun propertyValueProblem(value: String): String? =
        "Invalid value for a property: must not contain a line break or NUL".takeIf {
            value.any { it in INVALID_VALUE_CHARS }
        }

    /**
     * [existing] with every non-comment `key=...` line removed. Lines are rewritten with `\n`.
     */
    fun propertyDelete(content: String, key: String): EditResult {
        val refused = propertyKeyProblem(key)?.let { EditResult.Failed(FileMutationCodes.PROPERTY_KEY_INVALID, it) }
        if (refused != null) return refused
        val lines = content.replace("\r\n", "\n").split("\n").let { if (it.lastOrNull() == "") it.dropLast(1) else it }
        val filtered = lines.filterNot { isKeyLine(it, key) }
        return EditResult.Changed(filtered.joinToString("") { "$it\n" }, key)
    }

    sealed interface BinaryEditResult {
        data class Changed(val bytes: ByteArray, val matchesReplaced: Int) : BinaryEditResult
        data class Failed(val code: String, val message: String) : BinaryEditResult
    }

    fun binaryPatch(
        bytes: ByteArray,
        findHex: String,
        replaceHex: String,
        replaceAll: Boolean,
        path: String,
    ): BinaryEditResult {
        val find = hexToBytes(findHex)
        val replace = hexToBytes(replaceHex)
        val offsets = if (find != null && replace != null && find.isNotEmpty() && find.size == replace.size) {
            findOccurrences(bytes, find)
        } else {
            emptyList()
        }
        return when {
            find == null || replace == null || find.isEmpty() || find.size != replace.size -> BinaryEditResult.Failed(
                FileMutationCodes.UNSUPPORTED_OPERATION,
                "Invalid binary patch hex lengths for $path",
            )
            offsets.isEmpty() -> BinaryEditResult.Failed(
                FileMutationCodes.BINARY_PATTERN_NOT_FOUND,
                "Hex pattern $findHex not found in $path",
            )
            !replaceAll && offsets.size > 1 -> BinaryEditResult.Failed(
                FileMutationCodes.BINARY_PATTERN_AMBIGUOUS,
                "Hex pattern $findHex matched ${offsets.size} times in $path",
            )
            else -> {
                val updated = bytes.copyOf()
                val toApply = if (replaceAll) offsets else listOf(offsets.single())
                for (offset in toApply) {
                    replace.copyInto(updated, destinationOffset = offset)
                }
                BinaryEditResult.Changed(updated, toApply.size)
            }
        }
    }

    private fun findOccurrences(bytes: ByteArray, find: ByteArray): List<Int> {
        val offsets = mutableListOf<Int>()
        var i = 0
        while (i <= bytes.size - find.size) {
            if (find.indices.all { j -> bytes[i + j] == find[j] }) {
                offsets += i
                i += find.size
            } else {
                i++
            }
        }
        return offsets
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val nibbles = hex.map { it.digitToIntOrNull(16) ?: -1 }
        return if (nibbles.any { it < 0 }) {
            null
        } else {
            ByteArray(nibbles.size / 2) { idx -> ((nibbles[idx * 2] shl 4) or nibbles[idx * 2 + 1]).toByte() }
        }
    }

    fun propertyPatch(existing: String, key: String, value: String): EditResult {
        val refused = propertyKeyProblem(key)?.let { EditResult.Failed(FileMutationCodes.PROPERTY_KEY_INVALID, it) }
            ?: propertyValueProblem(value)?.let { EditResult.Failed(FileMutationCodes.PROPERTY_VALUE_INVALID, it) }
        if (refused != null) return refused
        val lines = existing.replace("\r\n", "\n").split("\n").let { if (it.lastOrNull() == "") it.dropLast(1) else it }
        val at = lines.indexOfFirst { isKeyLine(it, key) }
        val patched = if (at == -1) lines + "$key=$value" else lines.toMutableList().also { it[at] = "$key=$value" }
        return EditResult.Changed(patched.joinToString("") { "$it\n" }, key)
    }

    private val INVALID_KEY_CHARS = setOf('=', '\n', '\r', '\u0000')
    private val INVALID_VALUE_CHARS = setOf('\n', '\r', '\u0000')
    private val COMMENT_STARTS = setOf('#', '!')

    private fun isKeyLine(line: String, key: String): Boolean {
        val eq = line.indexOf('=')
        return !line.trimStart().startsWith("#") && eq != -1 && line.substring(0, eq).trim() == key
    }

    /**
     * [existing] with the one occurrence of [context] replaced by [replacement]. A non-empty [expectedSha256] pins
     * the file first against [actualSha256] (the file's own hash); an empty one anchors the edit by [context] alone.
     * [member] names the file in the messages.
     */
    fun textPatch(
        existing: String,
        context: String,
        replacement: String,
        expectedSha256: String,
        actualSha256: String,
        member: String,
    ): EditResult {
        val pinned = expectedSha256.isNotEmpty() && !actualSha256.equals(expectedSha256, ignoreCase = true)
        val count = countOccurrences(existing, context)
        return when {
            pinned -> EditResult.Failed(
                FileMutationCodes.PREIMAGE_MISMATCH,
                "Preimage mismatch for '$member': expected $expectedSha256, actual $actualSha256",
            )

            count == 0 -> EditResult.Failed(
                FileMutationCodes.TEXT_CONTEXT_NOT_FOUND,
                "Context anchor '$context' not found in '$member'",
            )

            count > 1 -> EditResult.Failed(
                FileMutationCodes.TEXT_CONTEXT_AMBIGUOUS,
                "Context anchor '$context' is ambiguous (found $count times) in '$member'",
            )

            else -> {
                val at = existing.indexOf(context)
                val patched = existing.substring(0, at) + replacement + existing.substring(at + context.length)
                EditResult.Changed(patched, member)
            }
        }
    }

    private fun countOccurrences(text: String, context: String): Int {
        if (context.isEmpty()) return 0
        var count = 0
        var from = 0
        while (true) {
            val found = text.indexOf(context, from)
            if (found == -1) return count
            count++
            // One character on: `aa` occurs twice in `aaa`, so that context does not say where to patch.
            from = found + 1
        }
    }
}
