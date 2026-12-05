/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.patch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.IdeHintText
import org.ide.lti.core.designsystem.component.display.IdeMonoText
import org.ide.lti.core.designsystem.component.display.IdeSectionCard
import org.ide.lti.core.designsystem.component.progress.GlassLoadingStatus
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.codeFontFamily
import org.ide.lti.core.designsystem.theme.ideFontFamily
import org.ide.lti.core.domain.plugin.LabRow
import org.ide.lti.core.domain.plugin.LabStatus
import org.ide.lti.core.domain.plugin.key
import org.ide.lti.core.domain.plugin.shortMember
import org.ide.lti.core.model.plugin.Condition
import org.ide.lti.core.model.plugin.Operation
import org.ide.lti.core.model.plugin.ValueRef
import org.ide.lti.core.model.workspace.CustomizationSettings

/**
 * Patches/Mods: the installed plugins (enable them here; dependencies come along) and what the enabled ones
 * change, read from their plans. Plugins are installed on the Plugins page.
 */
@Suppress("LongParameterList")
@Composable
fun PatchEditor(
    settings: CustomizationSettings,
    facts: PatchFacts,
    onToggle: (String) -> Unit,
    onRefresh: () -> Unit,
    lab: LabState = LabState(),
    onCheckTogether: (Boolean) -> Unit = {},
    onOpenPlugins: () -> Unit = {},
    selectedObjectId: String = "module-catalog",
    modifier: Modifier = Modifier,
    saveError: String? = null,
) {
    // Every time it is shown: plugins are installed or updated on the Plugins page in between.
    LaunchedEffect(Unit) { onRefresh() }
    val selected = selectedObjectId.lowercase().replace('_', '-')
    val changes = remember(facts.plans) { facts.plans.flatMap { (mod, plan) -> plan.operations.map { mod to it } } }
    val missingPlans = remember(settings.enabledPackages, facts.plans) {
        settings.enabledPackages.filterNot(facts.plans::containsKey)
    }

    val listState = rememberLazyListState()
    GlassVerticalScrollBox(
        listState = listState,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().testTag("PatchEditor"), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = GlassDimens.OverviewMaxContentWidth)
                    .padding(horizontal = Spacing.ExtraLarge, vertical = Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                saveError?.let { message -> item { PatchProblem("Changes could not be saved. $message") } }
                facts.lockError?.let { message -> item { PatchProblem(message) } }
                if (facts.loaded && !facts.plansLoading && selected in PLAN_PREVIEWS && missingPlans.isNotEmpty()) {
                    item { PatchProblem("Locked plugin plans unavailable: ${missingPlans.joinToString()}.") }
                }
                item {
                    if (selected in PLAN_PREVIEWS && (facts.loading || facts.plansLoading)) {
                        GlassLoadingStatus("Reading mod plans…")
                    } else {
                        PatchSelectedView(
                            selected = selected,
                            settings = settings,
                            facts = facts,
                            lab = lab,
                            changes = changes,
                            onToggle = onToggle,
                            onCheckTogether = onCheckTogether,
                            onOpenPlugins = onOpenPlugins,
                            onRefresh = onRefresh,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun PatchSelectedView(
    selected: String,
    settings: CustomizationSettings,
    facts: PatchFacts,
    lab: LabState,
    changes: List<Pair<String, Operation>>,
    onToggle: (String) -> Unit,
    onCheckTogether: (Boolean) -> Unit,
    onOpenPlugins: () -> Unit,
    onRefresh: () -> Unit,
) {
    when (selected) {
        "enabled-ordered-modules" -> Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            // Above the list: with many mods enabled the list is long, the check is what is asked for.
            if (settings.enabledPackages.isNotEmpty()) ModLabCard(lab, facts, onCheckTogether)
            EnabledCard(settings, facts, onToggle)
        }

        "file-changes" -> ChangesCard(
            "File changes",
            changes.filter { (_, op) -> op !is Operation.TextPatch && op !is Operation.PropertyPatch },
        )

        "text-patches" ->
            ChangesCard("Text patches", changes.filter { (_, op) -> op is Operation.TextPatch })

        "property-patches" ->
            ChangesCard("Property patches", changes.filter { (_, op) -> op is Operation.PropertyPatch })

        "conflicts" -> ConflictsCard(changes)

        else -> PatchCatalog(settings, facts, onToggle, onOpenPlugins, onRefresh)
    }
}

private val PLAN_PREVIEWS = setOf("file-changes", "text-patches", "property-patches", "conflicts")

@Composable
private fun EnabledCard(settings: CustomizationSettings, facts: PatchFacts, onToggle: (String) -> Unit) {
    IdeSectionCard(
        modifier = Modifier.testTag("PatchEnabled"),
        title = "Enabled plugins, in the order they apply",
        titleFontSize = FontSize.BodySmall,
    ) {
        if (settings.enabledPackages.isEmpty()) IdeHintText("No plugins enabled.", fontSize = FontSize.Micro)
        settings.enabledPackages.forEachIndexed { index, pkg ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pin = settings.lockedEntry(pkg)
                val record = if (pin != null) {
                    facts.installedVersions.firstOrNull { it.matches(pin) }
                } else {
                    facts.installed.firstOrNull { it.key == pkg }
                }
                val name = record?.displayName?.takeIf { it.isNotBlank() }
                IdeMonoText("${index + 1}. ${name ?: pkg}")
                GlassButton(
                    onClick = { onToggle(pkg) },
                    variant = GlassButtonVariant.Standard,
                    enabled = facts.canChangePlugins,
                ) {
                    Text("Disable", fontSize = FontSize.Micro)
                }
            }
        }
        IdeHintText("A plugin's dependencies always apply before it.", fontSize = FontSize.Micro)
    }
}

@Composable
private fun ChangesCard(title: String, changes: List<Pair<String, Operation>>) {
    IdeSectionCard(modifier = Modifier.testTag("PatchChanges"), title = title, titleFontSize = FontSize.BodySmall) {
        if (changes.isEmpty()) {
            IdeHintText("The enabled plugins make no changes of this kind.", fontSize = FontSize.Micro)
        }
        changes.forEach { (mod, op) ->
            IdeMonoText(describe(op) + if (op.condition == Condition.Always) "" else "  (when its condition holds)")
            IdeHintText(mod.substringAfter(':') + " · " + op.id, fontSize = FontSize.Micro)
        }
    }
}

/**
 * Whole-file changes (add, replace, delete) to one path from two plugins: only the last one would win. Text,
 * property and bytecode edits are not among them: each plugin's edits apply on top of the one before it.
 */
internal fun conflictsOf(changes: List<Pair<String, Operation>>): Map<String, List<Pair<String, Operation>>> = changes
    .filter { (_, op) -> op is Operation.Copy || op is Operation.Replace || op is Operation.Delete }
    .groupBy { (_, op) -> targetOf(op) }
    .filterValues { ops -> ops.map { it.first }.distinct().size > 1 }

@Composable
private fun ConflictsCard(changes: List<Pair<String, Operation>>) {
    val conflicts = remember(changes) { conflictsOf(changes) }
    IdeSectionCard(
        modifier = Modifier.testTag("PatchConflicts"),
        title = "Conflicts",
        titleFontSize = FontSize.BodySmall,
    ) {
        if (conflicts.isEmpty()) {
            IdeHintText("No two enabled plugins replace the same file.", fontSize = FontSize.Micro)
        }
        conflicts.forEach { (path, ops) -> PatchProblem("$path: ${ops.joinToString { it.first.substringAfter(':') }}") }
    }
}

private fun targetOf(op: Operation): String = when (op) {
    is Operation.Copy -> op.destination
    is Operation.Replace -> op.destination
    is Operation.Delete -> op.target
    is Operation.PropertyPatch -> op.target
    is Operation.TextPatch -> op.target
    is Operation.BinaryPatch -> op.target
    is Operation.ApkJarPatch -> op.target
}.let { "${it.partition}/${it.relativePath}" }

private fun describe(op: Operation): String = when (op) {
    is Operation.Copy -> {
        val meta = op.metadata?.let { " (${it.mode}, ${it.label ?: "folder label"})" }
        "add ${targetOf(op)}${meta.orEmpty()}"
    }

    is Operation.Replace -> "replace ${targetOf(op)}"

    is Operation.Delete -> "delete ${targetOf(op)}"

    is Operation.PropertyPatch -> if (op.remove) {
        "${targetOf(op)}: delete ${op.key}"
    } else {
        "${targetOf(op)}: ${op.key}=${valueOf(op.value)}"
    }

    is Operation.TextPatch -> "${targetOf(op)}: at \"${op.context.take(CONTEXT_PREVIEW)}…\""

    is Operation.BinaryPatch -> "binary ${targetOf(op)} (${op.findHex.take(12)}…)"

    is Operation.ApkJarPatch -> "smali ${targetOf(op)} (${op.edits.size} edits)"
}

private fun valueOf(value: ValueRef): String = when (value) {
    is ValueRef.Literal -> value.value
    is ValueRef.Setting -> "<setting ${value.settingId}>"
    is ValueRef.TargetFact -> "<${value.factId}>"
}

@Composable
internal fun PatchProblem(text: String) {
    Text(
        text = text,
        fontSize = FontSize.Micro,
        fontFamily = ideFontFamily(),
        color = GlassTheme.diagnosticColors.error,
    )
}

private const val CONTEXT_PREVIEW = 48

/** The mod lab: every operation of the enabled mods, in the order they apply, as the build would meet it. */
@Composable
private fun ModLabCard(lab: LabState, facts: PatchFacts, onCheck: (Boolean) -> Unit) {
    IdeSectionCard(
        modifier = Modifier.testTag("PatchModLab"),
        title = "Check them together",
        titleFontSize = FontSize.BodySmall,
    ) {
        IdeHintText(
            "Checks each operation against the assembled work tree, after the ones before it, as the build applies " +
                "them. Nothing is written.",
            fontSize = FontSize.Micro,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            GlassButton(
                onClick = { onCheck(false) },
                loading = lab.checking,
                variant = GlassButtonVariant.Standard,
                modifier = Modifier.testTag("PatchModLabCheck"),
            ) { Text(if (lab.checking) "Checking…" else "Check against this firmware", fontSize = FontSize.Micro) }
            // Decoding takes about a minute per package: asked for, not done on every check.
            GlassButton(
                onClick = { onCheck(true) },
                enabled = !lab.checking,
                variant = GlassButtonVariant.Text,
                modifier = Modifier.testTag("PatchModLabDecode"),
            ) { Text("Also check APK/JAR edits (decodes each package)", fontSize = FontSize.Micro) }
        }
        lab.error?.let { PatchProblem(it) }
        val result = lab.result ?: return@IdeSectionCard
        result.problems.forEach { PatchProblem(it) }
        val counts = remember(result.rows) { result.rows.groupingBy { it.status }.eachCount() }
        if (result.rows.isNotEmpty()) {
            IdeHintText(
                LabStatus.entries.mapNotNull { s -> counts[s]?.let { "$it ${LAB_WORDS.getValue(s)}" } }
                    .joinToString(" · "),
                fontSize = FontSize.Micro,
            )
        }
        var byPackage by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            listOf(false to "By mod", true to "By package").forEach { (value, label) ->
                GlassChip(
                    label = label,
                    selected = byPackage == value,
                    onClick = { byPackage = value },
                    modifier = Modifier.testTag("PatchModLab_$label"),
                )
            }
        }
        if (byPackage) LabPackages(result.rows, facts) else LabMods(result.rows, facts)
    }
}

/** The lab by mod: each mod's operations in plan order, with what the check said. */
@Composable
private fun LabMods(rows: List<LabRow>, facts: PatchFacts) {
    val groupedRows = remember(rows) { rows.groupBy { it.mod } }
    groupedRows.forEach { (mod, group) ->
        IdeMonoText(modName(mod, facts))
        group.forEach { row ->
            LabLine(row, labOperation(row, facts)?.let(::describe) ?: row.operationId)
            if (row.detail.isNotEmpty()) BeforeAfter(row.detail)
        }
    }
}

/**
 * The lab by package: each file the mods change (those several mods touch first), then each mod and what it does
 * there, then for an APK or JAR the methods its edits change and the files inside it they touch.
 */
@Composable
private fun LabPackages(rows: List<LabRow>, facts: PatchFacts) {
    val groupedPackages = remember(rows, facts) {
        labByPackage(rows) { row -> labOperation(row, facts)?.let(::targetOf) }
    }
    groupedPackages.forEach { pkg ->
        val mods = pkg.rows.map { it.mod }.distinct()
        IdeMonoText(pkg.target + if (mods.size > 1) "  (${mods.size} mods)" else "")
        pkg.rows.forEach { row ->
            // The package's methods are listed once below, not after each of its edits.
            val shown = row.copy(reason = row.reason.substringBefore("; the package's edits change"))
            LabLine(
                shown,
                "${modName(row.mod, facts)}: ${labOperation(row, facts)?.let(::describe) ?: row.operationId}",
            )
            if (row.detail.isNotEmpty()) BeforeAfter(row.detail)
        }
        if (pkg.methods.isNotEmpty()) {
            IdeHintText("Methods it changes (${pkg.methods.size}):", fontSize = FontSize.Micro)
            pkg.methods.forEach { IdeHintText("    ${shortMember(it)}   $it", fontSize = FontSize.Micro) }
        }
        if (pkg.files.isNotEmpty()) {
            IdeHintText("Files inside it: ${pkg.files.joinToString()}", fontSize = FontSize.Micro)
        }
    }
}

@Composable
private fun LabLine(row: LabRow, what: String) {
    val reason = row.reason.takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
    val text = "${LAB_MARKS.getValue(row.status)} $what$reason"
    if (row.status == LabStatus.REFUSED) PatchProblem(text) else IdeHintText(text, fontSize = FontSize.Micro)
}

private fun labOperation(row: LabRow, facts: PatchFacts): Operation? =
    facts.plans[row.mod]?.operations?.firstOrNull { it.id == row.operationId }

private fun modName(mod: String, facts: PatchFacts): String =
    facts.installed.firstOrNull { it.key == mod }?.displayName?.takeIf { it.isNotBlank() } ?: mod

/** A package's edits before and after: `- ` removed, `+ ` added, `  ` unchanged lines, `=== member` headers. */
@Composable
private fun BeforeAfter(detail: String) {
    var open by remember { mutableStateOf(false) }
    GlassButton(
        onClick = { open = !open },
        variant = GlassButtonVariant.Text,
        modifier = Modifier.testTag("PatchModLabDiff"),
    ) { Text(if (open) "Hide changes" else "Show changes (before / after)", fontSize = FontSize.Micro) }
    if (!open) return
    detail.lines().forEach { line ->
        Text(
            text = line,
            fontSize = FontSize.Micro,
            fontFamily = codeFontFamily(),
            color = when {
                line.startsWith("+ ") -> GlassTheme.diagnosticColors.success
                line.startsWith("- ") -> GlassTheme.diagnosticColors.error
                line.startsWith("===") || line.startsWith("@@") -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private val LAB_WORDS = mapOf(
    LabStatus.CHECKED to "checked",
    LabStatus.REFUSED to "refused",
    LabStatus.UNCHECKED to "checked only by the build",
    LabStatus.NOT_APPLICABLE to "left out",
)

private val LAB_MARKS = mapOf(
    LabStatus.CHECKED to "✓",
    LabStatus.REFUSED to "✗",
    LabStatus.UNCHECKED to "?",
    LabStatus.NOT_APPLICABLE to "–",
)
