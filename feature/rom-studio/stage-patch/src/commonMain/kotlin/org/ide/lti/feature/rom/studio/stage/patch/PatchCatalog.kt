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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.IdeHintText
import org.ide.lti.core.designsystem.component.display.IdeSectionCard
import org.ide.lti.core.designsystem.component.inputs.GlassToggle
import org.ide.lti.core.designsystem.component.progress.GlassLoadingPlaceholder
import org.ide.lti.core.designsystem.component.progress.GlassProgressBar
import org.ide.lti.core.designsystem.theme.FontSize
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.ideFontFamily
import org.ide.lti.core.domain.plugin.InstalledRecord
import org.ide.lti.core.domain.plugin.PluginCompatibilityGroups
import org.ide.lti.core.domain.plugin.compatibilitySummary
import org.ide.lti.core.domain.plugin.key
import org.ide.lti.core.model.workspace.CustomizationSettings
import org.ide.lti.core.model.workspace.PluginLockfileEntry

@Composable
internal fun PatchCatalog(
    settings: CustomizationSettings,
    facts: PatchFacts,
    onToggle: (String) -> Unit,
    onOpenPlugins: () -> Unit,
    onRefresh: () -> Unit,
) {
    val activePins = remember(settings.enabledPackages, settings.lockfile) {
        settings.enabledPackages.mapNotNull(settings::lockedEntry).associateBy { it.packageKey }
    }
    val records = remember(facts.installed, facts.installedVersions, activePins) {
        facts.installed.associateWith { newest ->
            val pin = activePins[newest.key]
            if (pin == null) newest else facts.installedVersions.firstOrNull { it.matches(pin) }
        }
    }
    val groups = remember(records, facts.compatibilityTargets) {
        PluginCompatibilityGroups(facts.compatibilityTargets).group(records.keys.toList()) {
            records[it]?.compatibility
        }
    }
    IdeSectionCard(
        modifier = Modifier.testTag("PatchCatalog"),
        title = "Installed plugins",
        titleFontSize = FontSize.BodySmall,
    ) {
        GlassButton(onClick = onOpenPlugins, variant = GlassButtonVariant.Standard) {
            Text("Install plugins…", fontSize = FontSize.BodySmall)
        }
        if (facts.installed.isEmpty() && (facts.loading || (!facts.loaded && facts.loadError == null))) {
            GlassLoadingPlaceholder("Loading installed plugins…")
        } else if (facts.loading) {
            GlassProgressBar(
                progress = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.ExtraSmall),
            )
        }
        facts.loadError?.let { message ->
            PatchProblem("Could not load installed plugins. $message")
            GlassButton(onClick = onRefresh, variant = GlassButtonVariant.Standard) {
                Text("Try again", fontSize = FontSize.BodySmall)
            }
        }
        if (facts.loaded && !facts.loading && facts.loadError == null && facts.installed.isEmpty()) {
            IdeHintText(
                "No plugins installed. Install .lti-mod.zip packages on the Plugins page.",
                fontSize = FontSize.Micro,
            )
        }
        groups.forEach { (group, packages) ->
            Text(
                text = group.label,
                fontSize = FontSize.BodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.Small).semantics { heading() },
            )
            packages.forEach { newest ->
                CatalogPluginRow(newest, records[newest], activePins[newest.key], settings, facts, onToggle)
            }
        }
    }
}

@Composable
private fun CatalogPluginRow(
    newest: InstalledRecord,
    record: InstalledRecord?,
    pin: PluginLockfileEntry?,
    settings: CustomizationSettings,
    facts: PatchFacts,
    onToggle: (String) -> Unit,
) {
    val enabled = pin != null || newest.key in settings.enabledPackages
    val incompatibility = facts.incompatible[newest.key]
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record?.displayName?.takeIf { it.isNotBlank() } ?: newest.identity.id,
                fontSize = FontSize.BodySmall,
                fontWeight = FontWeight.SemiBold,
                fontFamily = ideFontFamily(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (record != null) {
                record.summary.takeIf { it.isNotBlank() }?.let { IdeHintText(it, fontSize = FontSize.Micro) }
                if (record.compatibility.orEmpty().any { it.firmwares.isNotEmpty() }) {
                    IdeHintText(record.compatibilitySummary(), fontSize = FontSize.Micro)
                }
                incompatibility?.let { PatchProblem("This plugin $it") }
                IdeHintText(
                    "v${record.identity.version} by ${record.identity.publisher}" +
                        record.dependencies.takeIf { it.isNotEmpty() }
                            ?.joinToString(prefix = " · needs ") { it.id }.orEmpty(),
                    fontSize = FontSize.Micro,
                )
            } else if (pin != null) {
                PatchProblem("Locked version ${pin.version} is unavailable.")
            }
        }
        GlassToggle(
            checked = enabled,
            enabled = facts.canChangePlugins && (enabled || incompatibility == null),
            onCheckedChange = { onToggle(newest.key) },
            activeColor = MaterialTheme.colorScheme.primary,
        )
    }
}
