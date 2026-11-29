/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.rom.studio.stage.build

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.ide.lti.core.designsystem.component.scroll.GlassVerticalScrollBox
import org.ide.lti.core.designsystem.theme.GlassDimens
import org.ide.lti.core.designsystem.theme.Spacing
import org.ide.lti.core.model.target.TargetDevice
import org.ide.lti.core.model.workspace.BuildSettings

/** Build & Sign: every pane edits a setting the stage uses, or shows what the last build produced. */
@Suppress("LongParameterList")
@Composable
fun BuildEditor(
    settings: BuildSettings,
    target: TargetDevice,
    facts: BuildFacts,
    onChange: (BuildSettings) -> Unit,
    onRefresh: () -> Unit = {},
    selectedObjectId: String = "compression",
    coverage: CoverageState = CoverageState(),
    onCheckCoverage: () -> Unit = {},
    onFixCoverage: () -> Unit = {},
    modifier: Modifier = Modifier,
    onCoverageRules: (String) -> Unit = {},
    /** The size advisor (`SizeAdvisorCard`), under Partition layout. */
    advisor: (@Composable () -> Unit)? = null,
) {
    // Every visit: a build since the last one changed the images, sizes and package.
    LaunchedEffect(Unit) { onRefresh() }
    val scrollState = rememberScrollState()
    GlassVerticalScrollBox(
        scrollState = scrollState,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().testTag("BuildEditor"), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = GlassDimens.OverviewMaxContentWidth)
                    .verticalScroll(scrollState)
                    .padding(horizontal = Spacing.ExtraLarge, vertical = Spacing.Medium),
            ) {
                when (selectedObjectId.lowercase().replace('_', '-').replace(' ', '-')) {
                    "images" -> ImagesPane(target, settings, facts)

                    "partition-layout" -> {
                        PartitionLayoutPane(target, settings, facts)
                        advisor?.invoke()
                    }

                    "flashable-members" -> FlashableMembersPane(target, facts, settings, onChange)

                    "avb-keys" -> AvbKeysPane(settings, facts, onChange)

                    "package-signing" -> PackageSigningPane(settings, facts, onChange)

                    "output-naming" -> OutputNamingPane(settings, target, facts, onChange)

                    "extra-packages" -> ExtraPackagesPane(settings, target, onChange)

                    "coverage" -> {
                        CoveragePane(coverage, onCheckCoverage, onFixCoverage)
                        CoverageRulesPane(coverage.rules, onCoverageRules)
                        LinkCheckPane(settings, onChange)
                        ApkSignaturePane(settings, onChange)
                        VintfPane(settings, onChange)
                    }

                    else -> {
                        CompressionPane(settings, onChange)
                        PartitionsPane(settings, target, facts, onChange)
                    }
                }
            }
        }
    }
}
