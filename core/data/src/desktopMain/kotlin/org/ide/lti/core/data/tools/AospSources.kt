/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.tools

import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.operations.Aosp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.ide.lti.core.domain.setup.RecipeConfig
import org.ide.lti.core.domain.tools.ToolError
import java.util.Base64

/**
 * Readies an [RecipeConfig.AospCMake] source for its CMake build: each of its AOSP projects fetched to
 * `aosp/<path>` at its commit (checked), and the build files the app carries (resources `tool-recipes/<bundle>/`)
 * written to [BUNDLED_DIR]. [run] runs a typed operation in the source and returns its exit code; an exit outside
 * the codes it is given fails the install. Files are written by a command (base64 in an argument): the build service
 * takes uploads only into workspaces, and the tools folder is not one.
 */
internal class AospSources(private val run: suspend (operation: PureToolOperation<*>, accepted: Set<Int>) -> Int) {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    /** The folder of the written build files (CMake's source). */
    suspend fun prepare(srcDir: String, recipe: RecipeConfig.AospCMake): String {
        for (project in recipe.projects) {
            KotlinStoreLayout.validateRelativePath(project.path)
            val op = Aosp.fetchProject(
                projectDir = ToolPath("$srcDir/aosp/${project.path}"),
                repoUrl = project.url,
                commit = project.commit,
            )
            // One retry: a shallow fetch over a slow link may drop; the folder is made again. Exit 5 is final.
            if (run(op, setOf(0, 1)) != 0) run(op, setOf(0))
        }
        val buildFiles = "$srcDir/$BUNDLED_DIR"
        for (file in recipe.bundledFiles) {
            KotlinStoreLayout.validateRelativePath(file)
            val bytes = withContext(ioDispatcher) {
                javaClass.getResourceAsStream("/tool-recipes/${recipe.bundle}/$file")?.use { it.readBytes() }
            } ?: throw ToolErrorException(
                ToolError.BuildFailed("The app lacks its build file ${recipe.bundle}/$file"),
            )
            val base64 = Base64.getEncoder().encodeToString(bytes)
            run(Aosp.writeBase64File(filePath = ToolPath("$buildFiles/$file"), base64Content = base64), setOf(0))
        }
        return buildFiles
    }

    companion object {
        /** An [RecipeConfig.AospCMake] build's own files, under its source (CMake's source folder). */
        const val BUNDLED_DIR = "ltirom-build"
    }
}
