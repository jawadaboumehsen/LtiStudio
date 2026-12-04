/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.debloat

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.IdeHintText
import org.ide.lti.core.designsystem.component.display.ideShellCardSurface
import org.ide.lti.core.designsystem.component.display.rememberCopyToClipboard
import org.ide.lti.core.designsystem.component.feedback.GlassBanner
import org.ide.lti.core.designsystem.component.feedback.GlassBannerAction
import org.ide.lti.core.designsystem.component.feedback.GlassBannerSeverity
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.inputs.GlassToggle
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuAction
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuArea
import org.ide.lti.core.designsystem.component.progress.GlassLoadingStatus
import org.ide.lti.core.designsystem.component.progress.GlassProgressBar
import org.ide.lti.core.designsystem.component.progress.GlassSkeletonList
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.icon.AppIcons
import org.ide.lti.core.designsystem.icon.GlassIcon
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.codeFontFamily
import org.ide.lti.core.designsystem.theme.ideFontFamily
import org.ide.lti.core.domain.debloat.AppFacts
import org.ide.lti.core.domain.debloat.AppImpact
import org.ide.lti.core.domain.debloat.AppRisk
import org.ide.lti.core.domain.debloat.DebloatCandidate
import org.ide.lti.core.domain.debloat.DebloatInventory
import org.ide.lti.core.domain.debloat.DebloatRisk
import org.ide.lti.core.domain.debloat.PackageMentions
import org.ide.lti.core.domain.pipeline.toolkit.CommunityOpinion
import org.ide.lti.core.domain.pipeline.toolkit.RestorePoint
import org.ide.lti.core.model.workspace.DebloatSettings
import org.ide.lti.core.ui.toolkit.RefusalView
import org.ide.lti.feature.rom.studio.api.formatBytes
import java.io.File
import org.jetbrains.skia.Image as SkiaImage

/**
 * Debloat: pick apps of the assembled work tree to remove. The inventory is the real tree (run the build
 * through Assemble first); protected apps cannot be picked; the stage refuses picks that no longer exist.
 */
@Suppress("LongParameterList")
@Composable
fun DebloatEditor(
    settings: DebloatSettings,
    facts: DebloatFacts,
    onChange: (DebloatSettings) -> Unit,
    onToggle: (DebloatCandidate) -> Unit,
    onUnpick: (String) -> Unit,
    onRefresh: () -> Unit,
    selectedObjectId: String = "inventory",
    actions: DebloatActions = DebloatActions(),
    /** Shown under the size goal when the apps leave it short by the given bytes (the compression trials). */
    goalShort: @Composable (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { if (!facts.loaded) onRefresh() }
    var query by remember { mutableStateOf("") }
    var filtered by remember(facts.inventory, facts.apps, query) { mutableStateOf<List<DebloatCandidate>?>(null) }
    LaunchedEffect(facts.inventory, facts.apps, query) {
        if (query.isEmpty()) return@LaunchedEffect
        filtered = withContext(Dispatchers.Default) {
            facts.inventory.filter { candidate ->
                ensureActive()
                val label = facts.apps[DebloatViewModel.selectorOf(candidate)]?.label
                val matchPath = candidate.relativePath.contains(query, ignoreCase = true)
                val matchLabel = label?.contains(query, ignoreCase = true) == true
                matchPath || matchLabel
            }
        }
    }
    val shown = if (query.isEmpty()) facts.inventory else filtered
    val picked = settings.removeSelectors.toSet()
    val risks = remember(facts.inventory, facts.apps, picked) { facts.risks(picked) }

    val listState = rememberLazyListState()
    GlassVerticalScrollBox(
        listState = listState,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().testTag("DebloatEditor"), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = GlassDimens.OverviewMaxContentWidth)
                    .padding(horizontal = Spacing.ExtraLarge, vertical = Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                item { Header(settings, facts, onChange, onRefresh) }
                item { Feedback(facts, actions) }
                when (selectedObjectId.lowercase()) {
                    "remove-selections", "remove_selections" -> {
                        suggestions(facts, picked, onToggle, goalShort)
                        removeSelections(settings, facts, picked, actions, onUnpick)
                    }

                    "keep-rules", "keep_rules" -> keepRules(facts, risks)

                    "risk-review", "risk_review" -> riskReview(settings, facts, risks, onUnpick)

                    "results" -> results(facts, actions)

                    "app-map", "app_map" -> appMap(facts)

                    else -> inventorySection(
                        query = query,
                        onQueryChange = { query = it },
                        shown = shown,
                        facts = facts,
                        picked = picked,
                        risks = risks,
                        onToggle = onToggle,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.inventorySection(
    query: String,
    onQueryChange: (String) -> Unit,
    shown: List<DebloatCandidate>?,
    facts: DebloatFacts,
    picked: Set<String>,
    risks: Map<String, AppRisk>,
    onToggle: (DebloatCandidate) -> Unit,
) {
    item {
        GlassTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search apps",
            modifier = Modifier.fillMaxWidth().testTag("DebloatSearch"),
        )
    }
    if (shown == null || (facts.loading && facts.inventory.isEmpty())) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                GlassLoadingStatus(if (shown == null) "Searching apps…" else "Reading apps inventory…")
                GlassProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                GlassSkeletonList(
                    count = 5,
                    hasIcon = true,
                    hasSubtitle = true,
                    hasTrailingBadge = true,
                )
            }
        }
    } else if (facts.loading) {
        item {
            GlassProgressBar(
                progress = null,
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.ExtraSmall),
            )
        }
    }
    items(
        items = shown.orEmpty(),
        key = { DebloatViewModel.selectorOf(it) },
        contentType = { "debloat_candidate" },
    ) { candidate ->
        val selector = DebloatViewModel.selectorOf(candidate)
        val details = remember(facts.apps, selector) { details(facts.apps[selector], selector, facts) }
        InventoryRow(
            candidate,
            selector in picked,
            risks[selector],
            facts.app(selector),
            details,
            onToggle,
            facts.opinions(facts.apps[selector]?.packageId),
        )
    }
}

/** What the Debloat editor can ask for besides picking (see DebloatViewModel). */
@Immutable
class DebloatActions(
    val restore: (RestorePoint) -> Unit = {},
    val restoreAll: () -> Unit = {},
    val importList: () -> Unit = {},
    val exportList: () -> Unit = {},
    val savePreset: (String) -> Unit = {},
    val applyPreset: (String) -> Unit = {},
    val deletePreset: (String) -> Unit = {},
    val applyDevicePicks: () -> Unit = {},
    val dismiss: () -> Unit = {},
)

@Composable
private fun Feedback(facts: DebloatFacts, actions: DebloatActions) {
    facts.refusal?.let { RefusalView(refusal = it, actionLabel = "Dismiss", onAction = actions.dismiss) }
    facts.message?.let { GlassBanner(severity = GlassBannerSeverity.INFO, title = it, onDismiss = actions.dismiss) }
    facts.devicePicks?.let { kept ->
        GlassBanner(
            severity = GlassBannerSeverity.INFO,
            title = "${kept.entries.size} app(s) were picked for this phone (${kept.device}) in another workspace.",
            description = "Matched here by package name; protected apps and those the device needs are not picked.",
            primaryAction = GlassBannerAction("Pick them", actions.applyDevicePicks),
            modifier = Modifier.testTag("DevicePicksBanner"),
        )
    }
}

@Composable
private fun Header(
    settings: DebloatSettings,
    facts: DebloatFacts,
    onChange: (DebloatSettings) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ideShellCardSurface(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassToggle(
                checked = settings.enabled,
                onCheckedChange = { onChange(settings.copy(enabled = it)) },
                activeColor = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = if (settings.enabled) "Debloat on" else "Debloat off (nothing is removed)",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = FontSize.BodySmall,
                fontWeight = FontWeight.SemiBold,
                fontFamily = ideFontFamily(),
                modifier = Modifier.weight(1f),
            )
            GlassButton(onClick = onRefresh, loading = facts.loading, variant = GlassButtonVariant.Standard) {
                Text(if (facts.loading) "Reading…" else "Refresh", fontSize = FontSize.BodySmall)
            }
        }
        if (facts.loaded && facts.inventory.isEmpty()) {
            IdeHintText("No assembled work tree yet. In Run history, run through Assemble, then refresh.")
        } else if (facts.loaded) {
            val picked = settings.removeSelectors.toSet()
            val freed = facts.inventory.filter { DebloatViewModel.selectorOf(it) in picked }.sumOf { it.sizeBytes }
            val configs = PackageMentions.orphaned(
                facts.mentions,
                picked.mapNotNull { facts.apps[it]?.packageId }.toSet(),
            )
            IdeHintText(
                "${facts.inventory.size} apps in the assembled tree." +
                    (if (picked.isNotEmpty()) " The ${picked.size} picked would free ${formatBytes(freed)}." else "") +
                    (
                        if (configs.isNotEmpty()) {
                            " ${configs.size} config file(s) naming only them go too: " +
                                configs.joinToString { it.substringAfterLast('/') } + "."
                        } else {
                            ""
                        }
                        ),
            )
        }
    }
}

private fun buildInventoryContextMenuActions(
    candidate: DebloatCandidate,
    picked: Boolean,
    canToggle: Boolean,
    onToggle: (DebloatCandidate) -> Unit,
    copyToClipboard: (String) -> Unit,
): List<GlassContextMenuAction> = buildList {
    val apkPath = "${candidate.partition}/${candidate.relativePath}"
    if (canToggle) {
        add(
            GlassContextMenuAction(
                label = if (picked) "Keep App" else "Mark for Removal",
            ) { onToggle(candidate) },
        )
    }
    candidate.packageId?.takeIf { it.isNotBlank() }?.let { packageId ->
        add(
            GlassContextMenuAction(
                label = "Copy Package ID",
                isDividerBefore = canToggle,
            ) { copyToClipboard(packageId) },
        )
    }
    add(
        GlassContextMenuAction(
            label = "Copy APK Path",
            isDividerBefore = canToggle && candidate.packageId.isNullOrBlank(),
        ) { copyToClipboard(apkPath) },
    )
}

@Composable
private fun InventoryRow(
    candidate: DebloatCandidate,
    picked: Boolean,
    risk: AppRisk?,
    app: ShownApp,
    details: List<Pair<String, String>>?,
    onToggle: (DebloatCandidate) -> Unit,
    opinions: List<Pair<String, CommunityOpinion>> = emptyList(),
) {
    val protected = DebloatInventory.isProtected(candidate)
    val needed = !risk?.blockers.isNullOrEmpty()
    val canToggle = !protected && (picked || !needed)
    val copyToClipboard = rememberCopyToClipboard()

    GlassContextMenuArea(
        items = {
            buildInventoryContextMenuActions(
                candidate = candidate,
                picked = picked,
                canToggle = canToggle,
                onToggle = onToggle,
                copyToClipboard = copyToClipboard,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().testTag("DebloatRow")) {
            InventoryRowHeader(
                candidate = candidate,
                picked = picked,
                canToggle = canToggle,
                badgeLabel = when {
                    protected -> "Protected"
                    needed -> "Needed"
                    else -> null
                },
                app = app,
                opinions = opinions,
                onToggle = onToggle,
            )
            risk?.let { Reasons(it) }
            opinions.mapNotNull { (list, opinion) -> opinion.note?.let { "$list says: $it" } }
                .forEach { IdeHintText(it) }
            details?.let { Facts(it) }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun InventoryRowHeader(
    candidate: DebloatCandidate,
    picked: Boolean,
    canToggle: Boolean,
    badgeLabel: String?,
    app: ShownApp,
    opinions: List<Pair<String, CommunityOpinion>>,
    onToggle: (DebloatCandidate) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = picked,
            onCheckedChange = { onToggle(candidate) },
            enabled = canToggle,
        )
        AppIcon(app.iconFile)
        Column(modifier = Modifier.weight(1f)) {
            app.name?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = FontSize.BodySmall,
                    fontWeight = FontWeight.Medium,
                    fontFamily = ideFontFamily(),
                )
            }
            Text(
                text = label(candidate),
                color = if (app.name == null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontSize = if (app.name == null) FontSize.BodySmall else FontSize.Micro,
                fontFamily = codeFontFamily(),
            )
        }
        badgeLabel?.let { GlassChip(label = it, selected = false) }
        // A community list's opinion, beside the verdict above and never part of it.
        opinions.forEach { (list, opinion) ->
            GlassChip(
                label = "$list: ${opinion.rating}",
                selected = false,
                modifier = Modifier.testTag("CommunityOpinion_$list"),
            )
        }
        Text(
            text = formatBytes(candidate.sizeBytes),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = FontSize.Micro,
            fontFamily = codeFontFamily(),
        )
    }
}

/**
 * The app in both directions, as labelled facts: who would notice it gone (version, signer, needed by, overlaid
 * by, looked for by, shared user id, config files naming it), then what it relies on (uses, overlays, looks for).
 */
private fun details(app: AppFacts?, selector: String, facts: DebloatFacts): List<Pair<String, String>>? {
    app ?: return null
    val impact = DebloatRisk.impact(selector, facts.apps)
    return listOfNotNull(
        app.version?.let {
            "Version" to listOfNotNull(
                it,
                app.targetSdk?.let { sdk -> "target SDK $sdk" },
            ).joinToString(", ")
        },
        signer(app, impact),
        impact.neededBy.labelled("Needed by"),
        impact.overlaidBy.labelled("Overlaid by"),
        impact.askedBy.labelled("Looked for by"),
        impact.sharesUidWith.takeIf {
            it.isNotEmpty()
        }?.let { "Shares user" to "${app.sharedUserId} (${it.size} apps)" },
        app.packageId?.let { pkg ->
            PackageMentions.namedIn(facts.mentions, pkg).map { it.substringAfterLast('/') }.labelled("Named in")
        },
        impact.uses.labelled("Uses"),
        impact.overlays.labelled("Overlays"),
        impact.looksFor.labelled("Looks for"),
        impact.looksForMissing.labelled("Looks for (missing)"),
    ).takeIf { it.isNotEmpty() }
}

/** Who signed [app]: the platform key (the framework's), or which key by its digest (subjects repeat). */
private fun signer(app: AppFacts, impact: AppImpact): Pair<String, String>? = app.signerName?.let { name ->
    "Signed by" to if (impact.platformSigned) "$name, platform key" else "$name, key ${app.signerDigest}"
}

/** `label` to `a, b, c +2`, or null when empty. */
private fun List<String>.labelled(label: String): Pair<String, String>? = takeIf { it.isNotEmpty() }?.let {
    label to take(DETAIL_NAMES).joinToString() + if (size > DETAIL_NAMES) " +${size - DETAIL_NAMES}" else ""
}

/** The app's facts as `Label value` pairs, flowing across the row under the app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(facts: List<Pair<String, String>>) {
    FlowRow(
        // Aligned with the risk lines above it.
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.ExtraExtraLarge, top = Spacing.ExtraSmall),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
    ) {
        facts.forEach { (label, value) ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall)) {
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = FontSize.Micro,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = ideFontFamily(),
                )
                Text(
                    text = value,
                    color = if (value.endsWith("platform key")) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    fontSize = FontSize.Micro,
                    fontFamily = codeFontFamily(),
                )
            }
        }
    }
}

private const val DETAIL_NAMES = 3

/** Vector icons are drawn at this many pixels (twice the shown size, for sharp edges). */
private const val ICON_PX = 96

/** The app's name and icon file (as Windows reads it), when its APK has them. */
private data class ShownApp(val name: String?, val iconFile: String?)

private fun DebloatFacts.app(selector: String): ShownApp {
    val facts = apps[selector]
    val icon = facts?.icon?.let { name -> iconFolder?.let { "$it${File.separator}$name" } }
    return ShownApp(facts?.label, icon)
}

/** The app's own icon, read off the disk away from the UI thread; a plain file icon when it has none. */
@Composable
private fun AppIcon(file: String?) = key(file) {
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = file?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    if (it.endsWith(".vec")) {
                        drawVectorIcon(File(it), ICON_PX)
                    } else {
                        SkiaImage.makeFromEncoded(File(it).readBytes()).toComposeImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }
    val shown = bitmap
    if (shown != null) {
        Image(bitmap = shown, contentDescription = null, modifier = Modifier.size(IconSize.Large))
    } else {
        GlassIcon(icon = AppIcons.File, modifier = Modifier.size(IconSize.Large))
    }
}
