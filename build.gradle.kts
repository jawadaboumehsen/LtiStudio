buildscript {
    dependencies {
        classpath(libs.android.gradlePlugin)
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.dependencyGuard) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.ktlint) apply false
    // Multiplatform plugins
    alias(libs.plugins.jetbrainsCompose) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.wire) apply false
    alias(libs.plugins.ktrofit) apply false
    alias(libs.plugins.roborazzi) apply false
}

object DynamicVersion {
    fun setDynamicVersion(file: File, version: String) {
        val cleanedVersion = version.split('+')[0]
        file.writeText(cleanedVersion)
    }
}

tasks.register("versionFile") {
    val file = File(projectDir, "version.txt")
    val versionProvider = provider { project.version.toString() }
    outputs.file(file)

    doLast {
        DynamicVersion.setDynamicVersion(file, versionProvider.get())
    }
}
allprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        compilerOptions {
            freeCompilerArgs.add("-Xskip-metadata-version-check")
        }
    }

    configurations.all {
        resolutionStrategy {
            // com.materialkolor:material-kolor transitively pulls an alpha
            // org.jetbrains.compose.material3:material3 build that depends on
            // kotlinx-datetime 0.7.x, which removed kotlinx.datetime.Instant in favor of
            // kotlin.time.Instant. Gradle's default "highest wins" conflict resolution
            // would otherwise silently upgrade the whole runtime classpath to that
            // incompatible version, causing a NoClassDefFoundError at runtime for any code
            // (e.g. GlassMessageBubble.kt) still using kotlinx.datetime.Instant. Force the
            // version this app's code is actually written against.
            force("org.jetbrains.kotlinx:kotlinx-datetime:${libs.versions.kotlinxDatetime.get()}")
        }
    }
}

/**
 * Fails the build when UI code hardcodes colors/dimensions/alpha/motion values that bypass the
 * centralized design-system tokens (core/designsystem theme/Color.kt, Dimens.kt, Alpha.kt, Motion.kt),
 * when a feature/app module imports a raw Material3 component that has a Glass equivalent, or
 * when a token constant is defined but never referenced anywhere.
 */
tasks.register("verifyDesignSystemGuardrails") {
    group = "verification"
    description = "Enforces design-system token usage and component-location boundaries."
    val root = rootDir
    inputs.files(
        fileTree(root) {
            include("**/*.kt")
            exclude("**/build/**", ".gradle/**", "tool/**")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)

    val markerFile = layout.buildDirectory.file("reports/guardrails/verified.txt")
    outputs.file(markerFile)

    doLast {
        val violations = mutableListOf<String>()

        fun ktFiles(dir: File): List<File> =
            if (dir.exists()) {
                dir.walkTopDown()
                    .onEnter { it.name != "build" }
                    .filter { it.isFile && it.extension == "kt" }
                    .toList()
            } else {
                emptyList()
            }

        fun isCommentOrImport(line: String): Boolean {
            val t = line.trim()
            return t.isEmpty() || t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") || t.startsWith("import ")
        }

        // ---- 1a. Color/alpha bypass scan: everywhere UI code lives, excluding the theme/ package ----
        // ---- itself. Colors and alpha are fully centralized, so this applies repo-wide.         ----
        val colorAlphaScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )

        for (scanRoot in colorAlphaScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    val line = rawLine.trim()
                    if (Regex("""Color\(0x""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw color literal " +
                            "bypasses theme/Color.kt. [$line]"
                    }
                    if (Regex("""alpha\s*=\s*0\.\d""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw alpha literal " +
                            "bypasses theme/Alpha.kt (AlphaTokens). [$line]"
                    }
                }
            }
        }

        // ---- 1b. Dimension bypass scan: everywhere UI code lives, excluding the theme/ package ----
        // ---- itself. Dimensions are fully centralized, so this applies repo-wide.              ----
        val dimensionScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )

        for (scanRoot in dimensionScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    val line = rawLine.trim()
                    if (Regex("""\d+f?\.dp\b""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw dp literal " +
                            "bypasses theme/Dimens.kt. [$line]"
                    }
                }
            }
        }

        // ---- 1c. Motion bypass scan: everywhere UI code lives, excluding the theme/ package ----
        // ---- itself. Motion tokens are fully centralized, so this applies repo-wide.         ----
        val motionScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )

        for (scanRoot in motionScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    val line = rawLine.trim()
                    if (Regex("""durationMillis\s*=\s*[0-9]""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw durationMillis literal " +
                            "bypasses theme/Motion.kt (MotionDuration). [$line]"
                    }
                    if (Regex("""\btween\s*\(\s*[0-9]""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw tween duration literal " +
                            "bypasses theme/Motion.kt (MotionDuration). [$line]"
                    }
                    if (Regex("""\bspring\s*\(\s*[0-9]""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw spring numeric literal " +
                            "bypasses theme/Motion.kt (MotionSpring). [$line]"
                    }
                    if (Regex("""\b(?:dampingRatio|stiffness)\s*=\s*[0-9]""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw spring parameter literal " +
                            "bypasses theme/Motion.kt (MotionSpring). [$line]"
                    }
                    if (Regex("""\bCubicBezierEasing\s*\(\s*[0-9]""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw CubicBezierEasing literal " +
                            "bypasses theme/Motion.kt (MotionEasing). [$line]"
                    }
                }
            }
        }

        // ---- 1d. Shape bypass scan: UI code may not instantiate shapes inline or import shape ----
        // ---- primitives directly — use canonical GlassShapes/GlassTheme.shapes tokens.         ----
        val shapeScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )
        val forbiddenShapeImports = setOf(
            "import androidx.compose.foundation.shape.RoundedCornerShape",
            "import androidx.compose.foundation.shape.CutCornerShape",
            "import com.kyant.capsule.ContinuousRoundedRectangle",
            "import com.kyant.capsule.ContinuousCapsule",
            "import com.kyant.capsule.Continuity",
            "import com.kyant.capsule.continuities.G2Continuity",
            "import com.kyant.capsule.continuities.G1Continuity",
            "import com.kyant.capsule.concentricInset",
            "import com.kyant.capsule.concentricOutset",
            "import com.kyant.capsule.lerp",
        )

        for (scanRoot in shapeScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/") || path.contains("/desktopTest/") || path.contains("/test/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    val line = rawLine.trim()
                    if (forbiddenShapeImports.contains(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: forbidden raw shape import " +
                            "bypasses theme/Shape.kt (GlassShapes). [$line]"
                        return@forEachIndexed
                    }
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    if (Regex("""\b(?:RoundedCornerShape|ContinuousRoundedRectangle|CutCornerShape)\s*\(""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw inline shape constructor " +
                            "bypasses theme/Shape.kt (use GlassShapes.<Preset> instead). [$line]"
                    }
                    if (Regex("""\bContinuousCapsule\b""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: ContinuousCapsule direct usage " +
                            "bypasses theme/Shape.kt (use GlassShapes.Capsule instead). [$line]"
                    }
                }
            }
        }

        // ---- 1e. Font/typography bypass scan: UI code may not declare raw .sp literals or raw font ----
        // ---- families inline — use theme/Type.kt tokens (FontSize, LineHeight, codeFontFamily). ----
        val fontScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )
        val forbiddenFontImports = setOf(
            "import androidx.compose.ui.unit.sp",
            "import androidx.compose.ui.text.font.FontFamily",
        )

        for (scanRoot in fontScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/") || path.contains("/desktopTest/") || path.contains("/test/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    val line = rawLine.trim()
                    if (forbiddenFontImports.contains(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: forbidden raw font/unit import " +
                            "bypasses theme/Type.kt tokens (FontSize/LineHeight/codeFontFamily). [$line]"
                        return@forEachIndexed
                    }
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    if (Regex("""\b[0-9]+(?:\.[0-9]+)?f?\.sp\b""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw .sp literal bypasses " +
                            "theme/Type.kt tokens (FontSize/LineHeight/LetterSpacing). [$line]"
                    }
                    if (Regex("""\bFontFamily\.(?:Monospace|Default|SansSerif|Serif|Cursive)\b""").containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: direct FontFamily reference bypasses " +
                            "theme/Type.kt (use codeFontFamily() or GlassTheme.typography). [$line]"
                    }
                }
            }
        }

        // ---- 1f. Named-color bypass scan: UI code may not reference a raw Compose named color ----
        // ---- constant (Color.White, Color.Black, Color.Red, ...) outside theme/ - these have  ----
        // ---- the exact same "silently wrong in the other theme mode" failure as a raw hex      ----
        // ---- literal (1a), but slip past that regex since they're not Color(0x...). Transparent ----
        // ---- and Unspecified are load-bearing sentinel values (not real colors) and allowlisted. ----
        val namedColorScanRoots = listOf(
            File(root, "core/designsystem/src"),
            File(root, "core/ui/src"),
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )
        val namedColorRegex = Regex(
            """\bColor\.(White|Black|Red|Green|Blue|Yellow|Cyan|Magenta|Gray|LightGray|DarkGray)\b""",
        )

        for (scanRoot in namedColorScanRoots) {
            ktFiles(scanRoot).forEach { file ->
                val path = file.absolutePath.replace('\\', '/')
                if (path.contains("/theme/")) return@forEach
                file.readLines().forEachIndexed { idx, rawLine ->
                    if (isCommentOrImport(rawLine)) return@forEachIndexed
                    val line = rawLine.trim()
                    if (namedColorRegex.containsMatchIn(line)) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: raw named color constant " +
                            "bypasses theme/Color.kt - add a real token (e.g. BrandColors/ThemeColors/" +
                            "InteractionColors) instead. [$line]"
                    }
                }
            }
        }

        // ---- 2. Component-boundary roots: feature/*, lti-shared, lti-desktop and catalog consume ----
        // ---- design-system components; they are scanned by the Material3 check below.          ----
        val boundaryScanRoots = listOf(
            File(root, "feature"),
            File(root, "lti-shared/src"),
            File(root, "lti-desktop/src"),
            File(root, "catalog/src"),
        )

        // ---- 2b. Material3-substitution scan: feature/*, lti-shared, lti-desktop, catalog must use the ----
        // ---- Glass equivalent instead of importing a raw Material3 component that has one.           ----
        val forbiddenMaterial3Import = mapOf(
            "import androidx.compose.material3.Button" to "GlassButton/GlassPrimaryButton",
            "import androidx.compose.material3.OutlinedButton" to "GlassButton",
            "import androidx.compose.material3.TextButton" to "GlassTextButton",
            "import androidx.compose.material3.ElevatedButton" to "GlassButton",
            "import androidx.compose.material3.FilledTonalButton" to "GlassButton",
            "import androidx.compose.material3.IconButton" to "GlassIconButton",
            "import androidx.compose.material3.FilledIconButton" to "GlassIconButton",
            "import androidx.compose.material3.OutlinedIconButton" to "GlassIconButton",
            "import androidx.compose.material3.IconToggleButton" to "GlassIconToggleButton",
            "import androidx.compose.material3.FilledIconToggleButton" to "GlassIconToggleButton",
            "import androidx.compose.material3.TextField" to "GlassTextField",
            "import androidx.compose.material3.OutlinedTextField" to "GlassTextField",
            "import androidx.compose.material3.Switch" to "GlassToggle",
            "import androidx.compose.material3.Slider" to "GlassSlider",
            "import androidx.compose.material3.RangeSlider" to "GlassSlider",
            "import androidx.compose.material3.AlertDialog" to "GlassDialog",
            "import androidx.compose.material3.CircularProgressIndicator" to "GlassSpinner",
            "import androidx.compose.material3.Card" to "GlassCard",
            "import androidx.compose.material3.ElevatedCard" to "GlassCard",
            "import androidx.compose.material3.OutlinedCard" to "GlassCard",
            "import androidx.compose.material3.NavigationBar" to "GlassNavigationBar",
            "import androidx.compose.material3.NavigationBarItem" to "GlassNavigationBarItem",
            "import androidx.compose.material3.NavigationRail" to "GlassNavigationRail",
            "import androidx.compose.material3.NavigationRailItem" to "GlassNavigationRailItem",
            "import androidx.compose.material3.Tab" to "GlassTab/GlassTabBar",
            "import androidx.compose.material3.TabRow" to "GlassTabBar",
            "import androidx.compose.material3.ScrollableTabRow" to "GlassScrollableTabRow",
            "import androidx.compose.material3.ModalBottomSheet" to "GlassBottomSheet",
            "import androidx.compose.material3.BottomSheetScaffold" to "GlassBottomSheetScaffold",
        )

        boundaryScanRoots.forEach { scanRoot ->
            ktFiles(scanRoot).forEach { file ->
                file.readLines().forEachIndexed { idx, rawLine ->
                    val line = rawLine.trim()
                    val glassEquivalent = forbiddenMaterial3Import[line]
                    if (glassEquivalent != null) {
                        violations += "${file.relativeTo(root).path}:${idx + 1}: this module may not import " +
                            "a raw Material3 component that has a design-system equivalent - use " +
                            "$glassEquivalent instead. [$line]"
                    }
                }
            }
        }

        // ---- 3. Unused-token scan: every named constant in Color.kt/Dimens.kt/Alpha.kt/Motion.kt must be ----
        // ---- referenced somewhere outside its own declaring file.                               ----
        val themeDir = File(root, "core/designsystem/src/commonMain/kotlin/org/ide/lti/core/designsystem/theme")
        val tokenFiles = listOf("Color.kt", "Dimens.kt", "Alpha.kt", "Motion.kt").map { File(themeDir, it) }

        val allSearchRoots = listOf(
            File(root, "core"),
            File(root, "feature"),
            File(root, "lti-shared"),
            File(root, "lti-desktop"),
            File(root, "catalog"),
        )
        val allSourceContents: Map<String, String> = allSearchRoots
            .flatMap { ktFiles(it) }
            .associate { it.absolutePath to it.readText() }

        tokenFiles.forEach { tf ->
            if (!tf.exists()) return@forEach
            var currentObject: String? = null
            var currentEnclosingClass: String? = null
            tf.readLines().forEach { rawLine ->
                val line = rawLine.trim()
                Regex("""^(?:data\s+class|class|sealed\s+class|abstract\s+class|interface)\s+(\w+)""").find(line)?.let {
                    currentEnclosingClass = it.groupValues[1]
                }
                Regex("""^object\s+(\w+)""").find(line)?.let {
                    currentObject = it.groupValues[1]
                }
                if (Regex("""^companion\s+object\b""").containsMatchIn(line)) {
                    currentObject = currentEnclosingClass
                }
                val obj = currentObject
                if (obj != null) {
                    Regex("""^(?:val|const val)\s+(\w+)\s*[:=]""").find(line)?.let { m ->
                        val token = "$obj.${m.groupValues[1]}"
                        val used = allSourceContents.entries.any { (path, content) ->
                            path != tf.absolutePath && content.contains(token)
                        }
                        if (!used) {
                            violations += "${tf.relativeTo(root).path}: $token is defined but never " +
                                "referenced anywhere. Remove it or wire it into a component."
                        }
                    }
                }
                if (line == "}") currentObject = null
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Design-system guardrail failed with ${violations.size} violation(s):\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }

        val marker = markerFile.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText("VERIFIED\n")
    }
}

/**
 * Fails the build when a feature module violates architectural boundaries by directly depending
 * on forbidden infrastructure modules (:core:data, :core:datastore, :core:network, :core:cli, :tool:runtime, :tool:adapter:*).
 * Features must interact with infrastructure exclusively through domain ports in :core:domain or -api modules.
 */
tasks.register("checkArchitecture") {
    group = "verification"
    description = "Enforces architectural modularization rules and prevents forbidden dependency edges."
    val root = rootDir

    inputs.files(
        subprojects.filter { it.path.startsWith(":feature:") }.map { it.buildFile }
    ).withPathSensitivity(PathSensitivity.RELATIVE)

    val markerFile = layout.buildDirectory.file("reports/architecture/verified.txt")
    outputs.file(markerFile)

    doLast {
        val forbiddenModules = listOf(
            "core.data",
            "core:data",
            "core.datastore",
            "core:datastore",
            "core.network",
            "core:network",
            "core.cli",
            "core:cli",
            "tool.runtime",
            "tool:runtime",
            "tool.adapter",
            "tool:adapter",
        )

        val violations = mutableListOf<String>()
        val featureDir = File(root, "feature")
        if (featureDir.exists()) {
            featureDir.walkTopDown()
                .filter { it.isFile && it.name == "build.gradle.kts" }
                .forEach { buildFile ->
                    val relPath = buildFile.relativeTo(root).path.replace('\\', '/')
                    val lines = buildFile.readLines()
                    lines.forEachIndexed { idx, rawLine ->
                        val line = rawLine.trim()
                        if (line.startsWith("//")) return@forEachIndexed
                        for (forbidden in forbiddenModules) {
                            if (line.contains("projects.$forbidden") || line.contains("project(\":$forbidden\")")) {
                                violations += "$relPath:${idx + 1}: Feature module has forbidden dependency on '$forbidden'. Feature modules must depend on domain ports instead."
                            }
                        }

                        // Rule 1: No stage imports another stage
                        if (relPath.contains("feature/rom-studio/stage-")) {
                            val currentStage = relPath.substringAfter("feature/rom-studio/").substringBefore('/')
                            if (Regex("""projects\.feature\.romStudio\.stage[A-Z]\w+""").containsMatchIn(line) ||
                                Regex("""project\([\"']:feature:rom-studio:stage-[^\"']+[\"']\)""").containsMatchIn(line)) {
                                violations += "$relPath:${idx + 1}: Stage module '$currentStage' has forbidden dependency on another stage. Stages must remain isolated."
                            }
                        }

                        // Rule 2: stage-patch has no sdk:patch-mod dependency
                        if (relPath.contains("feature/rom-studio/stage-patch")) {
                            if (line.contains("patchMod") || line.contains("patch-mod")) {
                                violations += "$relPath:${idx + 1}: stage-patch must not depend on sdk:patch-mod. Connect via domain models only."
                            }
                        }

                        // Rule 3: feature:workspace depends only on romStudioApi (no shell, no stages)
                        if (relPath.startsWith("feature/workspace/build.gradle.kts")) {
                            if (line.contains("feature.romStudio.shell") || line.contains("feature.romStudio.stage")) {
                                violations += "$relPath:${idx + 1}: feature:workspace must depend only on romStudioApi, not concrete shell or stages."
                            }
                        }

                        // Rule 4: romStudio.shell depends only on romStudioApi (no concrete stages)
                        if (relPath.contains("feature/rom-studio/shell/")) {
                            if (line.contains("feature.romStudio.stage")) {
                                violations += "$relPath:${idx + 1}: rom-studio shell must not depend directly on concrete stage modules. Stages are discovered via DI."
                            }
                        }
                    }
                }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Architecture guardrail failed with ${violations.size} violation(s):\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }

        val marker = markerFile.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText("VERIFIED\n")
    }
}

allprojects {
    tasks.matching { it.name == "compileKotlinDesktop" }.configureEach {
        dependsOn(rootProject.tasks.named("verifyDesignSystemGuardrails"))
        dependsOn(rootProject.tasks.named("checkArchitecture"))
    }
}

// Points git at the versioned hooks in scripts/git-hooks (the pre-push rule gate). Nothing is copied into
// .git/hooks, so hook edits apply immediately. Running, building or cleaning any module installs them, so a
// fresh clone is covered without a manual step (the app is usually started with :lti-desktop:run).
val installGitHooks by tasks.registering(Exec::class) {
    description = "Points core.hooksPath at scripts/git-hooks."
    group = "git hooks"
    workingDir = rootDir
    commandLine("git", "config", "core.hooksPath", "scripts/git-hooks")
}
allprojects {
    tasks.matching { it.name in setOf("run", "build", "assemble", "clean") }.configureEach {
        dependsOn(installGitHooks)
    }
}

// Tests must never write into the developer's real app data (setup logs, journals, run files):
// point LOCALAPPDATA, the Windows root used by resolveAppDataDir(), at each module's build folder.
allprojects {
    tasks.withType<Test>().configureEach {
        environment("LOCALAPPDATA", layout.buildDirectory.dir("test-appdata").get().asFile.absolutePath)
    }
}

// The patch-mod SDK as a library for mod projects outside this repo (LtiRomMods): it and the modules its POM
// names are published under one fixed version, not the per-build git version (`./gradlew publishSdkToMavenLocal`).
val sdkVersion = "1.0.0-SNAPSHOT"
val sdkModules = listOf(
    ":core:common",
    ":core:model",
    ":core:domain",
    ":tool:command",
    ":sdk:patch-mod-runtime",
    ":sdk:patch-mod",
    ":sdk:patch-mod-hooks",
)
subprojects {
    if (path in sdkModules) {
        version = sdkVersion
        apply(plugin = "maven-publish")
    }
}
tasks.register("publishSdkToMavenLocal") {
    group = "sdk"
    description = "Publishes the patch-mod SDK $sdkVersion and its dependencies to ~/.m2."
    dependsOn(sdkModules.map { "$it:publishToMavenLocal" })
}

/**
 * Enforces the tool-layer boundary outside `:tool` modules on main source sets (`*Main`).
 * Fails when raw `StepCommand(`, `stepCommand(`, `ToolExecutionRequest(`,
 * `transport.(execute|stream|startRun)(`, shell `"sh", "-c"` invocations, or local `WslCliExecutor`
 * calls increase beyond `config/architecture/tool-boundary.baseline` — or decrease without
 * lowering the baseline so freed slack cannot be reused.
 */
abstract class CheckToolBoundaryTask : DefaultTask() {
    @get:Internal
    abstract val repoRoot: DirectoryProperty

    @get:Input
    abstract val writeBaseline: Property<Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    /** `:tool` main sources, read only to learn subtypes of the executor and transport types. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val typeSourceFiles: ConfigurableFileCollection

    @get:Input
    @get:Optional
    abstract val baselineContent: Property<String>

    @get:Internal
    abstract val baselineTarget: RegularFileProperty

    @get:OutputFile
    abstract val markerFile: RegularFileProperty

    @TaskAction
    fun check() {
        val root = repoRoot.get().asFile
        val actualCounts = scanBoundaryHits(root)

        val targetFile = baselineTarget.get().asFile
        if (writeBaseline.get()) {
            val existingAllows =
                if (targetFile.isFile) {
                    parseBaseline(targetFile.readText()).first
                } else {
                    emptyMap()
                }
            val filtered = actualCounts.filterKeys { it !in existingAllows }
            targetFile.parentFile.mkdirs()
            targetFile.writeText(formatBaseline(existingAllows, filtered))
            writeMarker("BASELINE_WRITTEN (${filtered.values.sum()} entries)\n")
            return
        }

        val rawBaseline = baselineContent.orNull
            ?: throw GradleException(
                "Missing tool boundary baseline at ${targetFile.relativeTo(root).path.replace('\\', '/')}. " +
                    "Run `./gradlew checkToolBoundary -PwriteToolBoundaryBaseline=true` to create it.",
            )
        val (allows, expectedCounts) = parseBaseline(rawBaseline)
        val errors = mutableListOf<String>()

        for ((key, reason) in allows) {
            if (reason.isBlank()) {
                errors += "Allow entry ${key.first} [${key.second}] is missing a reason."
            }
            if ((actualCounts[key] ?: 0) == 0) {
                errors += "Stale allow entry ${key.first} [${key.second}]: no matching calls remain; remove it."
            }
        }

        val nonAllowedActual = actualCounts.filterKeys { it !in allows }
        val allKeys = (nonAllowedActual.keys + expectedCounts.keys).sortedWith(compareBy({ it.first }, { it.second }))
        for (key in allKeys) {
            val actual = nonAllowedActual[key] ?: 0
            val expected = expectedCounts[key] ?: 0
            when {
                actual > expected ->
                    errors += "${key.first} [${key.second}]: count $actual exceeds baseline $expected " +
                        "(new tool-boundary violation)."
                actual < expected ->
                    errors += "${key.first} [${key.second}]: count dropped from baseline $expected to $actual; " +
                        "lower config/architecture/tool-boundary.baseline (-PwriteToolBoundaryBaseline=true)."
            }
        }

        if (errors.isNotEmpty()) {
            throw GradleException(
                "Tool boundary check failed with ${errors.size} issue(s):\n" +
                    errors.joinToString("\n") { "  - $it" },
            )
        }
        writeMarker("VERIFIED (${nonAllowedActual.values.sum()} baseline hits, ${allows.size} allowed)\n")
    }

    private fun writeMarker(text: String) {
        val marker = markerFile.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText(text)
    }

    private fun scanBoundaryHits(root: File): Map<Pair<String, String>, Int> {
        val counts = linkedMapOf<Pair<String, String>, Int>()
        val stepCmdRegex = Regex("""\b[Ss]tepCommand\s*\(""")
        val stepCmdDeclRegex = Regex("""\bclass\s+StepCommand\s*\(""")
        val execReqRegex = Regex("""\bToolExecutionRequest\s*\(""")
        val shellRegex = Regex("\"sh\"\\s*,\\s*(?:listOf\\s*\\(\\s*)?\"-c\"")

        val files = sourceFiles.files.sortedBy { it.relativeTo(root).path.replace('\\', '/') }
        val raw = files.associateWith { it.readText() }
        val code = raw.mapValues { (_, text) -> stripKotlin(text, blankStrings = true) }
        // Subtypes are declared in :tool too (TransportCliExecutor, KtorRemoteTransportAdapter), so look there as well.
        val typeCode = code.values + typeSourceFiles.files.map { stripKotlin(it.readText(), blankStrings = true) }
        val executorTypes = subtypesOf("WslCliExecutor", typeCode)
        val transportTypes = subtypesOf("RemoteTransportPort", typeCode)

        for (file in files) {
            val relPath = file.relativeTo(root).path.replace('\\', '/')
            val text = code.getValue(file)
            fun record(pattern: String, hits: Int) {
                if (hits > 0) counts[relPath to pattern] = hits
            }
            record("step_command", stepCmdRegex.findAll(text).count() - stepCmdDeclRegex.findAll(text).count())
            record("tool_execution_request", execReqRegex.findAll(text).count())
            record("transport_exec", callsOn(text, transportTypes, "execute|stream|startRun"))
            // Shell is spotted by its string literals, so this one pattern reads the text with strings kept.
            record("shell", shellRegex.findAll(stripKotlin(raw.getValue(file), blankStrings = false)).count())
            record("local_wsl", callsOn(text, executorTypes, "execute|run"))
        }
        return counts
    }

    /** [base] and every class in [sources] that extends it, directly or through another one found here. */
    private fun subtypesOf(base: String, sources: List<String>): Set<String> {
        val types = mutableSetOf(base)
        val headers = sources.flatMap { classHeaders(it) }
        do {
            val alt = types.joinToString("|") { Regex.escape(it) }
            val supertype = Regex("""^\s*:[^{]*\b(?:$alt)\b""")
            val found = headers.filter { (name, rest) -> name !in types && supertype.containsMatchIn(rest) }
            types += found.map { it.first }
        } while (found.isNotEmpty())
        return types
    }

    /** Each class's name with the text after its constructor, up to its body: where its supertypes are listed. */
    private fun classHeaders(code: String): List<Pair<String, String>> =
        Regex("""\bclass\s+(\w+)""").findAll(code).map { match ->
            var i = match.range.last + 1
            while (i < code.length && code[i].isWhitespace()) i++
            if (i < code.length && code[i] == '<') i = closing(code, i, '<', '>') + 1
            while (i < code.length && code[i].isWhitespace()) i++
            if (i < code.length && code[i] == '(') i = closing(code, i, '(', ')') + 1
            val end = code.indexOf('{', i).let { if (it < 0) code.length else it }
            match.groupValues[1] to code.substring(i, minOf(end, i + HEADER_LIMIT))
        }.toList()

    private fun closing(code: String, start: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in start until code.length) {
            if (code[i] == open) depth++
            if (code[i] == close && --depth == 0) return i
        }
        return code.length - 1
    }

    /**
     * Calls of [methods] on a value of one of [types]: a name declared with that type (`cli: WslCliExecutor`), one
     * constructed from it, a simple alias of either (`val c = cli ?: …`), a `get<T>()` or a chained construction.
     */
    private fun callsOn(code: String, types: Set<String>, methods: String): Int {
        val typeAlt = types.joinToString("|") { Regex.escape(it) }
        val names = mutableSetOf<String>()
        Regex("""\b(\w+)\s*:\s*(?:$typeAlt)\b""").findAll(code).forEach { names += it.groupValues[1] }
        Regex("""\b(?:val|var)\s+(\w+)\s*=\s*(?:$typeAlt)\s*\(""").findAll(code).forEach { names += it.groupValues[1] }
        do {
            val before = names.size
            if (names.isNotEmpty()) {
                val alias = Regex("""\b(?:val|var)\s+(\w+)\s*=\s*(?:${names.joinToString("|") { Regex.escape(it) }})\b(?!\s*\??\.)""")
                alias.findAll(code).forEach { names += it.groupValues[1] }
            }
        } while (names.size > before)
        var hits = Regex("""\bget\s*<\s*(?:$typeAlt)\s*>\s*\(\s*\)\s*\.\s*(?:$methods)\s*\(""").findAll(code).count() +
            Regex("""\b(?:$typeAlt)\s*\([^()]*\)\s*\.\s*(?:$methods)\s*\(""").findAll(code).count()
        if (names.isNotEmpty()) {
            val receiver = names.joinToString("|") { Regex.escape(it) }
            hits += Regex("""\b(?:$receiver)\s*\??\s*\.\s*(?:$methods)\s*\(""").findAll(code).count()
        }
        return hits
    }

    private fun parseBaseline(raw: String): Pair<Map<Pair<String, String>, String>, Map<Pair<String, String>, Int>> {
        val allows = linkedMapOf<Pair<String, String>, String>()
        val counts = linkedMapOf<Pair<String, String>, Int>()
        var section = ""
        for ((idx, rawLine) in raw.lines().withIndex()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            when (line) {
                "allow:" -> section = "allow"
                "counts:" -> section = "counts"
                else -> {
                    val parts = line.split("|").map { it.trim() }
                    when (section) {
                        "allow" -> {
                            require(parts.size >= 3) {
                                "Malformed baseline allow entry on line ${idx + 1}: $rawLine"
                            }
                            allows[parts[0] to parts[1]] = parts.drop(2).joinToString(" | ")
                        }
                        "counts" -> {
                            require(parts.size == 3) {
                                "Malformed baseline count entry on line ${idx + 1}: $rawLine"
                            }
                            val n = parts[2].toIntOrNull()
                                ?: error("Invalid count on line ${idx + 1}: ${parts[2]}")
                            counts[parts[0] to parts[1]] = n
                        }
                        else -> error("Baseline entry outside section on line ${idx + 1}: $rawLine")
                    }
                }
            }
        }
        return allows to counts
    }

    private fun formatBaseline(
        allows: Map<Pair<String, String>, String>,
        counts: Map<Pair<String, String>, Int>,
    ): String = buildString {
        appendLine("# Tool boundary ratchet baseline (checked by `:checkToolBoundary` / `:checkArchitecture`).")
        appendLine("# Write intentionally via `./gradlew checkToolBoundary -PwriteToolBoundaryBaseline=true`.")
        appendLine("allow:")
        for ((key, reason) in allows.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))) {
            appendLine("${key.first} | ${key.second} | $reason")
        }
        appendLine()
        appendLine("counts:")
        for ((key, count) in counts.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))) {
            appendLine("${key.first} | ${key.second} | $count")
        }
    }

    /**
     * [source] without comments; with [blankStrings] also without string contents, so text that only mentions a
     * call is not counted. Template expressions (`${…}`) are code and stay. Newlines are kept so lines line up.
     */
    private fun stripKotlin(source: String, blankStrings: Boolean): String {
        val out = StringBuilder(source.length)
        // The innermost context: 'c' code inside a template, 's' a "string", 'r' a """raw string""". Empty is code.
        val modes = ArrayDeque<Char>()
        val braces = ArrayDeque<Int>()
        fun blank(c: Char) = out.append(if (c == '\n') '\n' else ' ')
        fun content(c: Char) = if (blankStrings) blank(c) else out.append(c)
        var i = 0
        while (i < source.length) {
            val c = source[i]
            val next = source.getOrElse(i + 1) { '\u0000' }
            val mode = modes.lastOrNull()
            if (mode == 's' || mode == 'r') {
                val raw = mode == 'r'
                when {
                    !raw && c == '\\' -> {
                        content(c)
                        if (i + 1 < source.length) content(source[i + 1])
                        i += 2
                    }
                    raw && source.startsWith("\"\"\"", i) -> {
                        var end = i + 3
                        while (end < source.length && source[end] == '"') end++
                        repeat(end - i - 3) { content('"') }
                        out.append("\"\"\"")
                        i = end
                        modes.removeLast()
                    }
                    !raw && (c == '"' || c == '\n') -> {
                        out.append(c)
                        i++
                        modes.removeLast()
                    }
                    c == '$' && next == '{' -> {
                        out.append("\${")
                        i += 2
                        modes.addLast('c')
                        braces.addLast(0)
                    }
                    else -> {
                        content(c)
                        i++
                    }
                }
                continue
            }
            when {
                c == '/' && next == '/' -> {
                    while (i < source.length && source[i] != '\n') blank(source[i++])
                }
                c == '/' && next == '*' -> {
                    var depth = 0
                    do {
                        when {
                            source.startsWith("/*", i) -> { depth++; out.append("  "); i += 2 }
                            source.startsWith("*/", i) -> { depth--; out.append("  "); i += 2 }
                            else -> blank(source[i++])
                        }
                    } while (depth > 0 && i < source.length)
                }
                source.startsWith("\"\"\"", i) -> {
                    out.append("\"\"\"")
                    i += 3
                    modes.addLast('r')
                }
                c == '"' -> {
                    out.append(c)
                    i++
                    modes.addLast('s')
                }
                c == '\'' -> {
                    // A char literal, so a quote inside it ('"') opens no string.
                    var end = i + if (next == '\\') 3 else 2
                    while (end < source.length && source[end] != '\'' && source[end] != '\n') end++
                    out.append(source, i, minOf(end + 1, source.length))
                    i = end + 1
                }
                mode == 'c' && c == '{' -> {
                    braces.addLast(braces.removeLast() + 1)
                    out.append(c)
                    i++
                }
                mode == 'c' && c == '}' -> {
                    val depth = braces.removeLast()
                    if (depth == 0) modes.removeLast() else braces.addLast(depth - 1)
                    out.append(c)
                    i++
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private companion object {
        /** How far after a constructor its supertype list may run. */
        const val HEADER_LIMIT = 400
    }
}

val baselineFileProvider = layout.projectDirectory.file("config/architecture/tool-boundary.baseline")
val checkToolBoundaryTask = tasks.register<CheckToolBoundaryTask>("checkToolBoundary") {
    group = "verification"
    description = "Enforces typed tool boundaries outside :tool modules via a ratchet baseline."
    repoRoot.set(layout.projectDirectory)
    writeBaseline.set(
        providers.gradleProperty("writeToolBoundaryBaseline")
            .map { it.isEmpty() || it.equals("true", ignoreCase = true) }
            .orElse(false),
    )
    sourceFiles.from(
        fileTree(layout.projectDirectory) {
            include("**/src/*Main/**/*.kt")
            exclude("tool/**", "build/**", "**/build/**", "build-logic/**", ".gradle/**")
        },
    )
    typeSourceFiles.from(
        fileTree(layout.projectDirectory.dir("tool")) {
            include("**/src/main/**/*.kt", "**/src/*Main/**/*.kt")
            exclude("**/build/**")
        },
    )
    baselineContent.set(providers.fileContents(baselineFileProvider).asText)
    baselineTarget.set(baselineFileProvider)
    markerFile.set(layout.buildDirectory.file("reports/architecture/tool-boundary-verified.txt"))
}

tasks.named("checkArchitecture").configure {
    dependsOn(checkToolBoundaryTask)
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        val reportsEnabled = providers.gradleProperty("composeCompilerReports").orNull == "true"
        extensions.configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            val stabilityConfig = rootProject.layout.projectDirectory.file("config/compose/stability_config.conf")
            if (stabilityConfig.asFile.exists()) {
                stabilityConfigurationFiles.add(stabilityConfig)
            }
            if (reportsEnabled) {
                val outputDir = layout.buildDirectory.dir("compose_compiler")
                reportsDestination.set(outputDir)
                metricsDestination.set(outputDir)
            }
        }
        if (reportsEnabled) {
            val safeModuleName =
                "${rootProject.name}_${project.path.removePrefix(":").replace(":", "_")}"
            tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
                compilerOptions.moduleName.set(safeModuleName)
            }
        }
    }
}
