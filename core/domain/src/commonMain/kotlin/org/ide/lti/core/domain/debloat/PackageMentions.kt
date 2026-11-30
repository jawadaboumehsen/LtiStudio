/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.debloat

/**
 * The config files that name apps by package: `etc/permissions`, `etc/sysconfig` and
 * `etc/default-permissions` XMLs, with the `package="…"` values each holds. A file that only names apps the debloat
 * removes is removed with them; one that also declares a library, feature or permission is always kept.
 */
object PackageMentions {
    /** A file's named packages, and whether it declares anything of its own (then it is never removed). */
    data class Mentions(val packages: Set<String>, val declares: Boolean)

    /** `Package.mentions` output by file (relative to work/). */
    fun parse(output: String): Map<String, Mentions> = output.lines()
        .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() } }
        .groupBy({ it[0] }, { it[1] })
        .mapValues { (_, values) -> Mentions(values.filter { it != "!" }.toSet(), "!" in values) }

    /** The files that name [pkg]. */
    fun namedIn(mentions: Map<String, Mentions>, pkg: String): List<String> =
        mentions.filterValues { pkg in it.packages }.keys.sorted()

    /** The files that name only apps of [removed] and declare nothing: removed with those apps. */
    fun orphaned(mentions: Map<String, Mentions>, removed: Set<String>): List<String> =
        mentions.filterValues { !it.declares && it.packages.isNotEmpty() && removed.containsAll(it.packages) }
            .keys.sorted()
}
