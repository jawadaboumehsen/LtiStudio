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
import org.ide.lti.core.model.plugin.ModScope
import org.ide.lti.core.model.plugin.TargetSpec
import org.ide.lti.core.model.target.DefaultTargetCatalog
import org.ide.lti.core.model.target.TargetDevice

data class PluginCompatibilityGroup(val brand: String, val device: String, val android: String) {
    val label: String get() = "$brand › $device › $android"
}

fun InstalledRecord.compatibilitySummary(): String = formatTargetSummary(targetSpecs, compatibility)

fun formatTargetSummary(targetSpecs: List<TargetSpec>, compatibility: List<Compatibility>?): String {
    if (targetSpecs.isNotEmpty()) {
        return targetSpecs.joinToString("\n") { spec ->
            val brand = displayBrand(spec.brand)
            val android = spec.androidVersion.takeIf { it.isNotBlank() }?.let { "Android $it" }.orEmpty()
            val scopeText = when (spec.scope) {
                ModScope.GENERAL -> if (spec.ssi.isNotBlank()) "General (${spec.ssi})" else "General (All devices)"
                ModScope.PLATFORM -> "Platform (${spec.platform})"
                ModScope.DEVICE -> buildString {
                    append(spec.device)
                    if (spec.firmwares.isNotEmpty()) append(": ${spec.firmwares.joinToString()}")
                }
            }
            listOf(brand, scopeText, android).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }
    return when {
        compatibility == null -> "Compatibility data unavailable"
        compatibility.isEmpty() -> "Any device and firmware"
        else -> compatibility.joinToString("\n") { rule ->
            "${rule.device}: ${rule.firmwares.joinToString().ifBlank { "Any firmware" }}"
        }
    }
}

private fun displayBrand(raw: String): String = when (raw.lowercase()) {
    "samsung" -> "Samsung"
    "redmagic" -> "REDMAGIC"
    "" -> "Unknown brand"
    else -> raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

/**
 * Display groups only. Installation and enablement still use each plan's exact compatibility rules.
 */
class PluginCompatibilityGroups(targets: List<TargetDevice> = emptyList()) {
    private val devices = (targets + DefaultTargetCatalog.PQ84P01_DEFAULT).groupBy { it.codename }

    fun <T> group(
        packages: List<T>,
        targetSpecs: (T) -> List<TargetSpec> = { emptyList() },
        compatibility: (T) -> List<Compatibility>?,
    ): Map<PluginCompatibilityGroup, List<T>> = packages.flatMap { pkg ->
        val specs = targetSpecs(pkg)
        val dest = if (specs.isNotEmpty()) groupsForSpecs(specs) else groupsFor(compatibility(pkg))
        dest.map { it to pkg }
    }.groupBy({ it.first }, { it.second }).entries
        .sortedWith(compareBy({ it.key.brand }, { it.key.device }, { it.key.android }))
        .associate { it.toPair() }

    private fun groupsForSpecs(specs: List<TargetSpec>): List<PluginCompatibilityGroup> = specs.map { spec ->
        val brand = displayBrand(spec.brand)
        val android = spec.androidVersion.takeIf { it.isNotBlank() }?.let { "Android $it" } ?: "Any firmware"
        val device = when (spec.scope) {
            ModScope.GENERAL -> if (spec.ssi.isNotBlank()) "General (${spec.ssi})" else "General (All devices)"
            ModScope.PLATFORM -> "Platform (${spec.platform})"
            ModScope.DEVICE -> groupFor(spec.device, spec.firmwares.firstOrNull()).device
        }
        PluginCompatibilityGroup(brand, device, android)
    }.distinct()

    fun firmwareVersions(group: PluginCompatibilityGroup, rules: List<Compatibility>?): List<String> =
        rules.orEmpty().flatMap { rule ->
            rule.firmwares.filter { groupFor(rule.device, it) == group }
        }.distinct()

    private fun groupsFor(rules: List<Compatibility>?): List<PluginCompatibilityGroup> = when {
        rules == null -> listOf(PluginCompatibilityGroup("Unknown brand", "Unknown device", "Android version unknown"))
        rules.isEmpty() -> listOf(PluginCompatibilityGroup("Global", "Any device", "Any firmware"))
        else -> rules.flatMap { rule ->
            if (rule.firmwares.isEmpty()) {
                listOf(groupFor(rule.device, null))
            } else {
                rule.firmwares.map { groupFor(rule.device, it) }
            }
        }.distinct()
    }

    private fun groupFor(codename: String, firmware: String?): PluginCompatibilityGroup {
        val profiles = devices[codename].orEmpty()
        val brand = DEVICE_BRANDS[codename] ?: "Unknown brand"
        val profileName = profiles.firstOrNull()?.name?.takeIf { it.isNotBlank() && it != codename }
        val name = DEVICE_NAMES[codename] ?: profileName
        val android = when {
            firmware == null -> "Any firmware"
            else -> androidVersion(codename, firmware, profiles)?.let { "Android $it" } ?: "Android version unknown"
        }
        return PluginCompatibilityGroup(brand, name?.let { "$it ($codename)" } ?: codename, android)
    }

    private fun androidVersion(codename: String, firmware: String, profiles: List<TargetDevice>): String? {
        val versions = profiles.flatMap { it.availableFirmwares.values.flatten() }
            .filter { it.version == firmware }
            .map { it.androidVersion }
            .filter { it.isNotBlank() }
            .toSet()
        // Verified stock Samsung firmwares; other builds need a matching profile.
        val knownVersion = KNOWN_FIRMWARE_VERSIONS[codename to firmware]
        return (versions + listOfNotNull(knownVersion)).singleOrNull()
    }

    private companion object {
        val DEVICE_BRANDS = mapOf(
            "PQ84P01" to "REDMAGIC",
            "p3s" to "Samsung",
            "r9s" to "Samsung",
            "o1s" to "Samsung",
            "t2s" to "Samsung",
            "r0s" to "Samsung",
            "g0s" to "Samsung",
            "b0s" to "Samsung",
        )
        val DEVICE_NAMES = mapOf(
            "PQ84P01" to "Astra",
            "p3s" to "Galaxy S21 Ultra 5G",
            "r9s" to "Galaxy S21 FE 5G",
            "o1s" to "Galaxy S21 5G",
            "t2s" to "Galaxy S21+ 5G",
        )
        val KNOWN_FIRMWARE_VERSIONS = mapOf(
            ("p3s" to "G998BXXSJHZC2") to "15",
            ("r9s" to "G990EXXSOHZH4") to "16",
        )
    }
}
