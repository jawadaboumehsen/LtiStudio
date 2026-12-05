/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.plugin

import org.ide.lti.core.model.plugin.Compatibility
import org.ide.lti.core.model.target.DefaultTargetCatalog
import org.ide.lti.core.model.target.TargetFirmware
import org.ide.lti.core.model.target.TargetRegion
import kotlin.test.Test
import kotlin.test.assertEquals

class PluginCompatibilityGroupsTest {
    @Test
    fun groupsByExplicitFirmwareAndDeduplicatesTheSameAndroidVersion() {
        val rules = listOf(
            Compatibility("PQ84P01", listOf("REDMAGICOS10.5.15_NP05J_GB", "REDMAGICOS10.5.12_NP05J_GB")),
            Compatibility("p3s", listOf("G998BXXSJHZC2")),
        )
        val groups = PluginCompatibilityGroups().group(listOf("multi-target")) { rules }
        assertEquals(
            mapOf(
                PluginCompatibilityGroup("REDMAGIC", "Astra (PQ84P01)", "Android 15") to listOf("multi-target"),
                PluginCompatibilityGroup(
                    "Samsung",
                    "Galaxy S21 Ultra 5G (p3s)",
                    "Android 15",
                ) to listOf("multi-target"),
            ),
            groups,
        )
    }

    @Test
    fun distinguishesUnrestrictedUnreadableAndUnresolvedCompatibility() {
        val rules = listOf(
            emptyList(),
            null,
            listOf(Compatibility("p3s")),
            listOf(Compatibility("PQ84P01", listOf("unknown-build"))),
        )
        val groups = PluginCompatibilityGroups().group(rules) { it }.keys
        assertEquals(
            setOf(
                PluginCompatibilityGroup("Global", "Any device", "Any firmware"),
                PluginCompatibilityGroup("Unknown brand", "Unknown device", "Android version unknown"),
                PluginCompatibilityGroup("Samsung", "Galaxy S21 Ultra 5G (p3s)", "Any firmware"),
                PluginCompatibilityGroup("REDMAGIC", "Astra (PQ84P01)", "Android version unknown"),
            ),
            groups,
        )
    }

    @Test
    fun resolvesExactAndroidVersionFromConfiguredTarget() {
        val target = DefaultTargetCatalog.PQ84P01_DEFAULT.copy(
            id = "custom",
            codename = "custom",
            name = "Custom device",
            availableFirmwares = mapOf(
                TargetRegion.GLOBAL to listOf(TargetFirmware("stock-14", "build", androidVersion = "14")),
            ),
        )
        val groups = PluginCompatibilityGroups(listOf(target)).group(listOf("plugin")) {
            listOf(Compatibility("custom", listOf("stock-14")))
        }
        assertEquals("Unknown brand › Custom device (custom) › Android 14", groups.keys.single().label)
    }

    @Test
    fun groupsTargetSpecsAndRecognizesR9sAndroid16() {
        val specs = listOf(
            org.ide.lti.core.model.plugin.TargetSpec(
                brand = "samsung",
                androidVersion = "16",
                scope = org.ide.lti.core.model.plugin.ModScope.GENERAL,
                ssi = "essi",
            ),
            org.ide.lti.core.model.plugin.TargetSpec(
                brand = "samsung",
                androidVersion = "16",
                scope = org.ide.lti.core.model.plugin.ModScope.PLATFORM,
                platform = "exynos2100",
            ),
            org.ide.lti.core.model.plugin.TargetSpec(
                brand = "samsung",
                androidVersion = "16",
                scope = org.ide.lti.core.model.plugin.ModScope.DEVICE,
                device = "p3s",
            ),
        )
        val grouped = PluginCompatibilityGroups().group(
            packages = listOf("mod"),
            targetSpecs = { specs },
            compatibility = { null },
        ).keys.map { it.label }
        assertEquals(
            listOf(
                "Samsung › Galaxy S21 Ultra 5G (p3s) › Android 16",
                "Samsung › General (essi) › Android 16",
                "Samsung › Platform (exynos2100) › Android 16",
            ),
            grouped,
        )

        val r9s = PluginCompatibilityGroups().group(listOf("r9s-mod")) {
            listOf(Compatibility("r9s", listOf("G990EXXSOHZH4")))
        }.keys.single()
        assertEquals("Samsung › Galaxy S21 FE 5G (r9s) › Android 16", r9s.label)
    }
}
