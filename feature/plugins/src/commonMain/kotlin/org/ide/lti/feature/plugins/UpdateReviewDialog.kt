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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import org.ide.lti.core.designsystem.component.actions.GlassButton
import org.ide.lti.core.designsystem.component.actions.GlassButtonVariant
import org.ide.lti.core.designsystem.component.feedback.GlassDialog
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.domain.plugin.ModUpdateReview
import org.ide.lti.core.domain.plugin.PluginWorkspaceUsage
import org.ide.lti.core.domain.workspace.PendingUpdate

/**
 * Before the workspaces move onto a newer mod version: what changes from each version they use (options, files it
 * edits, devices, dependencies), and per workspace the mod lab on the new versions. Moving is a separate choice.
 */
@Composable
internal fun UpdateReviewDialog(
    update: PendingUpdate,
    checks: Map<String, String>,
    onCheck: (PluginWorkspaceUsage.PendingMove) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    applying: Boolean = false,
    error: String? = null,
) {
    GlassDialog(
        title = "Review workspace mod updates",
        onDismissRequest = onDismiss,
        confirmButton = {
            GlassButton(
                onClick = onApply,
                enabled = !applying && update.moves.all { checks[it.workspaceId] !in listOf(null, CHECKING) },
                loading = applying,
                modifier = Modifier.testTag("UpdateApply"),
            ) {
                Text("Update ${update.moves.size} workspace(s)")
            }
        },
        dismissButton = {
            GlassButton(onClick = onDismiss, variant = GlassButtonVariant.Text) { Text("Keep current versions") }
        },
    ) {
        val listState = rememberLazyListState()
        GlassVerticalScrollBox(
            listState = listState,
            modifier = Modifier.fillMaxWidth().height(ComponentSize.ActionCardHeight * 3),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("UpdateReview"),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                items(
                    items = update.reviews,
                    key = { "review:${it.key}" },
                    contentType = { "mod_update_review" },
                ) { review -> ReviewSections(review) }
                error?.let { item(key = "update_error", contentType = "error") { Line(it) } }
                item(
                    key = "workspace_heading",
                    contentType = "heading",
                ) { Heading("Check current and proposed versions") }
                items(
                    items = update.moves,
                    key = { "move:${it.workspaceId}" },
                    contentType = { "pending_workspace_move" },
                ) { move ->
                    WorkspaceCheck(move, checks[move.workspaceId], onCheck)
                    val diffLines = remember(move) {
                        val after = move.snapshot.customization.lockfile.entries.associate {
                            "${it.publisher}:${it.id}" to it.version
                        }
                        (move.using.keys + after.keys).filter { move.using[it] != after[it] }.map { key ->
                            "$key · ${move.using[key] ?: "not enabled"} → ${after[key] ?: "removed"}"
                        }
                    }
                    diffLines.forEach { Line(it) }
                    val oldOrder = move.before.customization.enabledPackages
                    val newOrder = move.snapshot.customization.enabledPackages
                    if (oldOrder != newOrder) {
                        val orderText = remember(newOrder) { "New application order: ${newOrder.joinToString(" → ")}" }
                        Line(orderText)
                    }
                    checks[move.workspaceId]?.takeUnless { it == CHECKING }?.let { Line(it) }
                }
            }
        }
    }
}

@Composable
private fun ReviewSections(review: ModUpdateReview) {
    Heading("${review.key} · ${review.from} → ${review.to}")
    if (review.unchanged) Line("No changes to options, patch contents, packaged files, devices or dependencies.")
    review.sections.filterValues { it.isNotEmpty() }.forEach { (title, lines) ->
        Line(title, bold = true)
        lines.forEach { Line("• $it") }
    }
}

@Composable
private fun WorkspaceCheck(
    move: PluginWorkspaceUsage.PendingMove,
    answer: String?,
    onCheck: (PluginWorkspaceUsage.PendingMove) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
        Line(move.name, modifier = Modifier.weight(1f))
        GlassButton(
            onClick = { onCheck(move) },
            loading = answer == CHECKING,
            variant = GlassButtonVariant.Standard,
            modifier = Modifier.testTag("UpdateCheck_${move.workspaceId}"),
        ) { Text(if (answer == null) "Check it" else "Check again") }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun Line(text: String, modifier: Modifier = Modifier, bold: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (bold) FontWeight.SemiBold else null,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** What [UpdateReviewDialog] shows while a workspace's check runs. */
internal const val CHECKING = "Checking…"
