/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.GlassHorizontalDivider
import org.ide.lti.core.designsystem.component.feedback.GlassDialog
import org.ide.lti.core.designsystem.component.inputs.GlassTextField
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.theme.AlphaTokens
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.PluginThemeColors
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.domain.plugin.DefaultMarketplaceSources
import org.ide.lti.core.domain.plugin.IndexSource

@Composable
internal fun MarketplaceRepositoriesDialog(
    activeSource: IndexSource?,
    savedSources: List<IndexSource>,
    showAllSources: Boolean,
    initialUrl: String,
    onUrlChange: (String) -> Unit,
    onSelectSource: (IndexSource?) -> Unit,
    onAddOrUpdateSource: (String, String) -> Unit,
    onRemoveSource: (String) -> Unit,
    onRestoreOfficialSource: () -> Unit,
    onDismiss: () -> Unit,
) {
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf(initialUrl) }
    val hasOfficial = savedSources.any {
        canonicalRepoUrl(it.url) == DefaultMarketplaceSources.LTI_ROM_MODS_URL
    }

    GlassDialog(
        title = "Mod & Patch Repositories",
        onDismissRequest = onDismiss,
        confirmButton = {
            GlassButton(
                onClick = {
                    if (urlInput.isNotBlank()) {
                        onAddOrUpdateSource(nameInput.trim(), urlInput.trim())
                        onDismiss()
                    }
                },
                enabled = urlInput.isNotBlank(),
                variant = GlassButtonVariant.Primary,
            ) {
                Text("Add & Fetch")
            }
        },
        dismissButton = {
            GlassButton(onClick = onDismiss, variant = GlassButtonVariant.Standard) {
                Text("Close")
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            SavedRepositoriesList(
                activeSource = activeSource,
                savedSources = savedSources,
                showAllSources = showAllSources,
                onSelectSource = { selected ->
                    onSelectSource(selected)
                    onDismiss()
                },
                onRemoveSource = onRemoveSource,
            )

            if (!hasOfficial) {
                GlassButton(
                    onClick = {
                        onRestoreOfficialSource()
                        onDismiss()
                    },
                    variant = GlassButtonVariant.Standard,
                    minHeight = ComponentSize.PluginActionBtnCompactHeight,
                ) {
                    Text("Add official LtiRomMods repo")
                }
            }

            GlassHorizontalDivider(specular = true)

            Text(
                text = "Add any GitHub repository (release assets or marketplace-index.json) or HTTPS index URL.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GlassTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = "Repository label (optional)",
                modifier = Modifier.fillMaxWidth(),
            )
            GlassTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    onUrlChange(it)
                },
                placeholder = DefaultMarketplaceSources.LTI_ROM_MODS_URL,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SavedRepositoriesList(
    activeSource: IndexSource?,
    savedSources: List<IndexSource>,
    showAllSources: Boolean,
    onSelectSource: (IndexSource?) -> Unit,
    onRemoveSource: (String) -> Unit,
) {
    if (savedSources.isEmpty()) return
    Text(
        text = "Saved repositories",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = GlassDimens.BrowserControlsMaxHeight),
        verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
    ) {
        if (savedSources.size > 1) {
            item(key = "all-sources") {
                RepositoryRow(
                    label = "All saved repositories (${savedSources.size})",
                    subtitle = "Merge packages across every configured repository",
                    isSelected = showAllSources,
                    onClick = { onSelectSource(null) },
                    onRemove = null,
                )
            }
        }
        items(items = savedSources, key = { it.url }) { item ->
            val selected = !showAllSources && activeSource != null &&
                canonicalRepoUrl(activeSource.url) == canonicalRepoUrl(item.url)
            RepositoryRow(
                label = item.label,
                subtitle = item.url,
                isSelected = selected,
                onClick = { onSelectSource(item) },
                onRemove = { onRemoveSource(item.url) },
            )
        }
    }
}

@Composable
private fun RepositoryRow(
    label: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val bg = if (isSelected) {
        PluginThemeColors.SelectedRowBackground.copy(alpha = AlphaTokens.Hover)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GlassShapes.Small)
            .background(bg)
            .glassOutlineBorder(
                width = StrokeWidth.Hairline,
                color = MaterialTheme.colorScheme.outline.copy(alpha = AlphaTokens.Faint),
                shape = GlassShapes.Small,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.SmallMedium, vertical = Spacing.ExtraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
        ) {
            if (isSelected) {
                GlassChip(label = "Active")
            }
            if (onRemove != null) {
                GlassButton(
                    onClick = onRemove,
                    variant = GlassButtonVariant.Text,
                    minHeight = ComponentSize.PluginActionBtnCompactHeight,
                    contentPadding = PaddingValues(horizontal = Spacing.Small, vertical = Spacing.ExtraExtraSmall),
                ) {
                    Text("Remove")
                }
            }
        }
    }
}
