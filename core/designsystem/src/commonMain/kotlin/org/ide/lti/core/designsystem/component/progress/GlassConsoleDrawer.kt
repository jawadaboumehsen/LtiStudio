/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.designsystem.component.progress

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import org.ide.lti.core.designsystem.component.actions.GlassIconButton
import org.ide.lti.core.designsystem.component.display.GlassCard
import org.ide.lti.core.designsystem.component.display.GlassChip
import org.ide.lti.core.designsystem.component.display.rememberCopyToClipboard
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuAction
import org.ide.lti.core.designsystem.component.navigation.GlassContextMenuArea
import org.ide.lti.core.designsystem.component.primitives.glassOutlineBorder
import org.ide.lti.core.designsystem.component.scroll.GlassDualScrollBox
import org.ide.lti.core.designsystem.component.tooltip.GlassTooltipArea
import org.ide.lti.core.designsystem.icon.AppIcons
import org.ide.lti.core.designsystem.theme.ComponentSize
import org.ide.lti.core.designsystem.theme.DiagnosticColors
import org.ide.lti.core.designsystem.theme.GlassShapes
import org.ide.lti.core.designsystem.theme.GlassTheme
import org.ide.lti.core.designsystem.theme.IconSize
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.designsystem.theme.StrokeWidth
import org.ide.lti.core.designsystem.theme.codeFontFamily
import kotlin.time.Duration.Companion.seconds

/**
 * Minimalist, dark glass terminal console drawer displaying real-time execution logs.
 *
 * Implements Progressive Disclosure:
 * - Hidden by default during idle inspection.
 * - Auto-expands and streams auto-scrolling terminal output when builds or remediation execute.
 * - Monospaced code typography with syntax highlighting for error and stage prefixes.
 *
 * Adheres strictly to:
 * - Single Responsibility: Execution log visualization and clipboard export.
 * - Design System Guardrails: 100% token usage (zero raw dp or alpha float literals).
 */
@Composable
fun GlassConsoleDrawer(
    logs: List<String>,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
    logMaxHeight: Dp = ComponentSize.DialogDefaultHeight,
) {
    val copyToClipboard = rememberCopyToClipboard()
    var isExpanded by remember { mutableStateOf(false) }
    var isCopied by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2.seconds)
            isCopied = false
        }
    }

    // Automatically expand and scroll to bottom while running
    LaunchedEffect(isRunning) {
        if (isRunning) {
            isExpanded = true
        }
    }

    // Follow the newest line: when lines arrive, and when the drawer opens on a long log.
    LaunchedEffect(logs.size, isExpanded) {
        if (logs.isNotEmpty() && isExpanded) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = Spacing.CardPadding,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.SmallMedium)) {
            ConsoleDrawerHeader(
                logsCount = logs.size,
                isRunning = isRunning,
                isExpanded = isExpanded,
                isCopied = isCopied,
                onToggleExpand = { isExpanded = !isExpanded },
                onCopyLogs = {
                    copyToClipboard(logs.joinToString("\n"))
                    isCopied = true
                },
            )

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                ConsoleDrawerLogs(
                    logs = logs,
                    listState = listState,
                    maxHeight = logMaxHeight,
                )
            }
        }
    }
}

/**
 * Header row for [GlassConsoleDrawer] with log counts, progress indicator, copy button, and expand toggle.
 */
@Composable
private fun ConsoleDrawerHeader(
    logsCount: Int,
    isRunning: Boolean,
    isExpanded: Boolean,
    isCopied: Boolean,
    onToggleExpand: () -> Unit,
    onCopyLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val diagnostics = GlassTheme.diagnosticColors

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .clip(GlassShapes.Small)
            .clickable(onClick = onToggleExpand)
            .padding(vertical = Spacing.ExtraSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Spacing.ExtraSmall),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.SmallMedium),
        ) {
            Icon(
                painter = if (isExpanded) {
                    AppIcons.ChevronDownPainterResource()
                } else {
                    AppIcons.ChevronRightPainterResource()
                },
                contentDescription = "Toggle Terminal Logs",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.Small),
            )

            Text(
                text = "Execution Terminal Logs",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )

            GlassChip(
                label = "$logsCount lines",
                selected = false,
            )

            if (isRunning) {
                GlassSpinner(
                    modifier = Modifier.size(IconSize.Small),
                    strokeWidth = StrokeWidth.Hairline,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            if (logsCount > 0) {
                GlassTooltipArea(tooltipText = if (isCopied) "Copied all logs!" else "Copy all logs") {
                    GlassIconButton(
                        onClick = onCopyLogs,
                        size = ComponentSize.PanelHeaderAction,
                    ) {
                        Icon(
                            painter = if (isCopied) {
                                AppIcons.CheckPainterResource()
                            } else {
                                AppIcons.CopyPainterResource()
                            },
                            contentDescription = "Copy all",
                            tint = if (isCopied) {
                                diagnostics.success
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(IconSize.Small),
                        )
                    }
                }
            }

            Text(
                text = if (isExpanded) "Hide Terminal" else "View Output",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Expandable monospaced log output container for [GlassConsoleDrawer].
 */
@Composable
private fun ConsoleDrawerLogs(
    logs: List<String>,
    listState: LazyListState,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val diagnostics = GlassTheme.diagnosticColors
    val horizontalScrollState = rememberScrollState()
    val copyToClipboard = rememberCopyToClipboard()
    val cleanLogsText = remember(logs) {
        logs.joinToString("\n") { it.replace(TERMINAL_CODES, "") }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .clip(GlassShapes.Small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .glassOutlineBorder(
                width = StrokeWidth.Hairline,
                color = MaterialTheme.colorScheme.outline,
                shape = GlassShapes.Small,
            )
            .padding(Spacing.SmallMedium),
    ) {
        if (logs.isEmpty()) {
            Text(
                text = "No output yet.",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = codeFontFamily()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val colorScheme = MaterialTheme.colorScheme
            val logTextStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = codeFontFamily())
            GlassDualScrollBox(
                verticalListState = listState,
                horizontalScrollState = horizontalScrollState,
                modifier = Modifier.fillMaxWidth(),
            ) {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(Spacing.ExtraExtraSmall),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(horizontalScrollState),
                ) {
                    items(
                        items = logs,
                        contentType = { "log_line" },
                    ) { raw ->
                        // Tools draw progress bars with terminal control codes; a log shows only their text.
                        val line = remember(raw) { raw.replace(TERMINAL_CODES, "") }
                        val lineTint = resolveLogLineTint(line, diagnostics, colorScheme)
                        GlassContextMenuArea(
                            enabled = line.isNotBlank() || cleanLogsText.isNotBlank(),
                            items = {
                                buildList {
                                    if (line.isNotBlank()) {
                                        add(
                                            GlassContextMenuAction(label = "Copy Line") {
                                                copyToClipboard(line)
                                            },
                                        )
                                    }
                                    if (cleanLogsText.isNotBlank()) {
                                        add(
                                            GlassContextMenuAction(
                                                label = "Copy All Logs",
                                                isDividerBefore = line.isNotBlank(),
                                            ) {
                                                copyToClipboard(cleanLogsText)
                                            },
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = line,
                                style = logTextStyle,
                                color = lineTint,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Resolves the syntax highlighting color for a console log line.
 */
private fun resolveLogLineTint(line: String, diagnostics: DiagnosticColors, colors: ColorScheme): Color = when {
    line.contains("ERROR", ignoreCase = true) || line.contains("FAILED", ignoreCase = true) -> diagnostics.error
    line.contains("WARNING", ignoreCase = true) -> diagnostics.warning
    line.contains("Step", ignoreCase = true) || line.contains("Complete", ignoreCase = true) -> colors.primary
    else -> colors.onSurfaceVariant
}

/** ANSI escape sequences (cursor moves, colours, line clears) and stray carriage returns. */
private val TERMINAL_CODES = Regex("\u001B\\[[0-9;?]*[A-Za-z]|\u001B[()][A-Za-z0-9]|\r")
