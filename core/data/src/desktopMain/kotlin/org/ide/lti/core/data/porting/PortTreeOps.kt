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

import org.ide.lti.core.domain.plugin.edit.EditResult
import org.ide.lti.core.domain.plugin.edit.FileEdits
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal object PortTreeOps {

    fun copyFromTargetIfPresent(sourceRoot: File, workDir: File, relPath: String): Boolean {
        val src = findTreeFile(sourceRoot, relPath) ?: return false
        val dst = File(workDir, relPath)
        dst.parentFile?.mkdirs()
        Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return true
    }

    fun copyDirectoryFromTargetIfPresent(sourceRoot: File, workDir: File, relPath: String) {
        val src = findTreeDir(sourceRoot, relPath) ?: return
        val dst = File(workDir, relPath)
        dst.deleteRecursively()
        src.copyRecursively(dst, overwrite = true)
    }

    fun findTreeFile(root: File, relPath: String): File? =
        candidateRelPaths(relPath).map { File(root, it) }.firstOrNull { it.isFile }

    fun findTreeDir(root: File, relPath: String): File? =
        candidateRelPaths(relPath).map { File(root, it) }.firstOrNull { it.isDirectory }

    private fun candidateRelPaths(relPath: String): List<String> = buildList {
        add(relPath)
        if (relPath.startsWith("system/system/")) add(relPath.removePrefix("system/"))
    }

    fun hexPatchIfPresent(file: File, findHex: String, replaceHex: String, replaceAll: Boolean = false) {
        val bytes = file.readBytes()
        when (val result = FileEdits.binaryPatch(bytes, findHex, replaceHex, replaceAll, file.name)) {
            is FileEdits.BinaryEditResult.Changed -> file.writeBytes(result.bytes)
            is FileEdits.BinaryEditResult.Failed -> Unit
        }
    }

    fun setProp(file: File, key: String, value: String) {
        val result = FileEdits.propertyPatch(file.readText(), key, value)
        if (result is EditResult.Changed) file.writeText(result.content)
    }

    fun deleteProp(file: File, key: String) {
        val result = FileEdits.propertyDelete(file.readText(), key)
        if (result is EditResult.Changed) file.writeText(result.content)
    }

    fun readProp(file: File, key: String): String {
        if (!file.isFile) return ""
        return file.readLines()
            .firstOrNull { !it.trimStart().startsWith("#") && it.substringBefore('=').trim() == key }
            ?.substringAfter('=', "")
            ?.trim()
            .orEmpty()
    }

    fun appendUniqueLines(file: File, lines: List<String>) {
        val existing = file.readLines().toSet()
        val missing = lines.filter { it !in existing }
        if (missing.isEmpty()) return
        val prefix = file.readText().let { if (it.isEmpty() || it.endsWith('\n')) it else "$it\n" }
        file.writeText(prefix + missing.joinToString("\n") + "\n")
    }

    fun deleteIfExists(file: File) {
        if (file.exists()) file.deleteRecursively()
    }
}
