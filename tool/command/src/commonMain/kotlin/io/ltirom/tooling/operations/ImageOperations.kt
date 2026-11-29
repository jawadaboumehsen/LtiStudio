/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
@file:Suppress("MaxLineLength")

package io.ltirom.tooling.operations

import io.ltirom.tooling.core.CommandExecutionResult
import io.ltirom.tooling.core.PureToolOperation
import io.ltirom.tooling.core.ToolPath
import io.ltirom.tooling.core.ToolRisk

/** Measured size and SHA-256 digest of a partition image on disk. */
data class MeasuredImage(val name: String, val sizeBytes: Long, val sha256: String)

/** Result of fingerprinting a partition tree, its sidecars, and its build recipe against a prior image. */
data class ImageFingerprintStatus(val matches: Boolean, val fingerprint: String)

/** Typed operations for measuring partition images and managing image reuse recipes. */
object Image {
    private const val MEASURED_FIELDS = 3
    private const val SHA256_HEX = 64

    internal const val IMAGE_STAT: String = "%s %y %z %i"

    internal const val MEASURE_SCRIPT: String = """for f; do
  [ -f "${'$'}f" ] || continue
  n=${'$'}{f##*/}
  s=${'$'}(sha256sum "${'$'}f" | cut -d' ' -f1)
  printf '%s\t%s\t%s\n' "${'$'}{n%.img}" "${'$'}(stat -c %s "${'$'}f")" "${'$'}s"
done"""

    internal const val FINGERPRINT_SCRIPT: String = """
t=${'$'}(mktemp -d) || exit 1; trap 'rm -rf "${'$'}t"' EXIT
cd "$1" || exit 1
find . -printf '%P\t%y\t%s\t%m\t%l\n' > "${'$'}t/l" || exit 1
find . -type f -print0 > "${'$'}t/f" || exit 1
xargs -0 -r -P8 -n64 md5sum < "${'$'}t/f" > "${'$'}t/m" || exit 1
cat "$2" "$3" > "${'$'}t/s" || exit 1
fp=${'$'}( { printf '%s\n' "$6"; LC_ALL=C sort "${'$'}t/l"; LC_ALL=C sort "${'$'}t/m"; cat "${'$'}t/s"; } | sha256sum | cut -d' ' -f1)
# The image recorded with it is this very file (size, times, inode): one put there by hand is not reused.
if [ -f "$4" ] && [ -f "$5" ] && [ "${'$'}(cat "$5")" = "${'$'}fp ${'$'}(stat -c '%s %y %z %i' "$4")" ]; then
  echo "same ${'$'}fp"
else
  echo "changed ${'$'}fp"
fi"""

    internal const val RECORD_RECIPE_SCRIPT: String =
        "printf '%s %s' \"\$2\" \"\$(stat -c '$IMAGE_STAT' \"\$3\")\" > \"\$1\""

    internal const val TOUCH_KEEPING_RECIPES_SCRIPT: String = """e=${'$'}1; shift
for f; do
  r="${'$'}{f%.img}.recipe"; keep=
  [ -f "${'$'}r" ] && [ "${'$'}(cut -d' ' -f2- "${'$'}r")" = "${'$'}(stat -c '$IMAGE_STAT' "${'$'}f")" ] && keep=1
  touch -h -d "@${'$'}e" "${'$'}f" || exit 1
  [ -z "${'$'}keep" ] || printf '%s %s' "${'$'}(cut -d' ' -f1 "${'$'}r")" "${'$'}(stat -c '$IMAGE_STAT' "${'$'}f")" > "${'$'}r" || exit 1
done"""

    fun measure(images: List<ToolPath>): PureToolOperation<Map<String, MeasuredImage>> = Measure(images)

    fun fingerprint(
        treeDir: ToolPath,
        fsConfig: ToolPath,
        fileContexts: ToolPath,
        image: ToolPath,
        recipeFile: ToolPath,
        recipe: String,
    ): PureToolOperation<ImageFingerprintStatus> = Fingerprint(
        treeDir = treeDir,
        fsConfig = fsConfig,
        fileContexts = fileContexts,
        image = image,
        recipeFile = recipeFile,
        recipe = recipe,
    )

    fun recordRecipe(recipeFile: ToolPath, fingerprint: String, image: ToolPath): PureToolOperation<Unit> =
        RecordRecipe(recipeFile = recipeFile, fingerprint = fingerprint, image = image)

    fun normalizeTimestampsKeepingRecipes(epochSeconds: String, files: List<ToolPath>): PureToolOperation<Unit> =
        TouchKeepingRecipes(epochSeconds = epochSeconds, files = files)

    internal fun parseMeasured(text: String): Map<String, MeasuredImage> = text.lines().mapNotNull { line ->
        val parts = line.split('\t').takeIf { it.size == MEASURED_FIELDS } ?: return@mapNotNull null
        val bytes = parts[1].toLongOrNull() ?: return@mapNotNull null
        val sha = parts[2].takeIf { it.length == SHA256_HEX } ?: return@mapNotNull null
        parts[0] to MeasuredImage(parts[0], bytes, sha)
    }.toMap()

    internal fun parseFingerprint(text: String): ImageFingerprintStatus {
        val trimmed = text.trim()
        val status = trimmed.substringBefore(' ')
        val fp = trimmed.substringAfter(' ', "")
        return ImageFingerprintStatus(matches = status == "same", fingerprint = fp)
    }

    data class Measure(val images: List<ToolPath>) : PureToolOperation<Map<String, MeasuredImage>> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf("-c", MEASURE_SCRIPT, "sh") + images.map { it.value }

        override fun parseResult(result: CommandExecutionResult): Map<String, MeasuredImage> =
            parseMeasured(result.stdout)
    }

    data class Fingerprint(
        val treeDir: ToolPath,
        val fsConfig: ToolPath,
        val fileContexts: ToolPath,
        val image: ToolPath,
        val recipeFile: ToolPath,
        val recipe: String,
    ) : PureToolOperation<ImageFingerprintStatus> {
        override val risk: ToolRisk = ToolRisk.READ_ONLY

        override fun getArguments(): List<String> = listOf(
            "-c",
            FINGERPRINT_SCRIPT,
            "sh",
            treeDir.value,
            fsConfig.value,
            fileContexts.value,
            image.value,
            recipeFile.value,
            recipe,
        )

        override fun parseResult(result: CommandExecutionResult): ImageFingerprintStatus =
            parseFingerprint(result.stdout)
    }

    data class RecordRecipe(val recipeFile: ToolPath, val fingerprint: String, val image: ToolPath) :
        PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> = listOf(
            "-c",
            RECORD_RECIPE_SCRIPT,
            "sh",
            recipeFile.value,
            fingerprint,
            image.value,
        )

        override fun parseResult(result: CommandExecutionResult) = Unit
    }

    data class TouchKeepingRecipes(val epochSeconds: String, val files: List<ToolPath>) : PureToolOperation<Unit> {
        override val risk: ToolRisk = ToolRisk.HOST_WRITE

        override fun getArguments(): List<String> =
            listOf("-c", TOUCH_KEEPING_RECIPES_SCRIPT, "sh", epochSeconds) + files.map { it.value }

        override fun parseResult(result: CommandExecutionResult) = Unit
    }
}
