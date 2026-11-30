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

/** What an app's manifest says that matters when removing it. */
data class AppFacts(
    val packageId: String? = null,
    val sharedUserId: String? = null,
    /** `android:persistent`: Android keeps it running all the time. */
    val persistent: Boolean = false,
    /** An activity (or activity-alias) in the HOME category: a home screen (launcher, setup, fallback). */
    val home: Boolean = false,
    /** A service for `android.view.InputMethod`: a keyboard or other input method. */
    val inputMethod: Boolean = false,
    /** An activity that takes photos for other apps (`STILL_IMAGE_CAMERA` or `IMAGE_CAPTURE`): a camera. */
    val camera: Boolean = false,
    /** A receiver for `BOOT_COMPLETED`: it starts by itself after every boot. */
    val bootReceiver: Boolean = false,
    /** Libraries it cannot start without (`<uses-library>` that is not `required="false"`). */
    val requiredLibraries: Set<String> = emptySet(),
    /** Libraries it uses when they are there and starts without (`<uses-library required="false">`). */
    val optionalLibraries: Set<String> = emptySet(),
    /** Libraries it provides to other apps (`<library>`). */
    val providedLibraries: Set<String> = emptySet(),
    /** Permissions it declares (`<permission>`): other apps that ask for one lose it when this app goes. */
    val definedPermissions: Set<String> = emptySet(),
    /** Permissions it asks for (`<uses-permission>`). */
    val usedPermissions: Set<String> = emptySet(),
    /** Packages this app is a resource overlay for. */
    val overlayTargets: Set<String> = emptySet(),
    /** `versionName`, as the manifest gives it. */
    val version: String? = null,
    /** `targetSdkVersion`: the Android version the app was made for. */
    val targetSdk: Int? = null,
    /** Packages it asks to see by name (`<queries><package>`): it looks for them when it runs. */
    val queries: Set<String> = emptySet(),
    /** The name a user sees ("Game Space"), when the app has one. */
    val label: String? = null,
    /** Its icon's file name in the icon folder `Apk.labels` wrote (bitmap icons only). */
    val icon: String? = null,
    /** The first signer's certificate subject (RFC 2253), as `Apk.signers` read it. */
    val signer: String? = null,
    /** The first 16 hex digits of that certificate's SHA-256: equal digests are the same signing key. */
    val signerDigest: String? = null,
    /** aapt2 could not read its manifest: every fact above is unknown, not absent. */
    val unreadable: Boolean = false,
) {
    /** The signer's common name (`CN=`), else its organization, else the whole subject. */
    val signerName: String?
        get() = signer?.let { s ->
            listOf("CN", "O").firstNotNullOfOrNull { key ->
                Regex("""(?:^|,)$key=((?:\\,|[^,])*)""").find(s)?.groupValues?.get(1)?.replace("\\,", ",")
            } ?: s
        }

    /** Two APKs of one app (splits) as one app. */
    operator fun plus(other: AppFacts): AppFacts = AppFacts(
        packageId = packageId ?: other.packageId,
        sharedUserId = sharedUserId ?: other.sharedUserId,
        persistent = persistent || other.persistent,
        home = home || other.home,
        inputMethod = inputMethod || other.inputMethod,
        camera = camera || other.camera,
        bootReceiver = bootReceiver || other.bootReceiver,
        requiredLibraries = requiredLibraries + other.requiredLibraries,
        optionalLibraries = optionalLibraries + other.optionalLibraries,
        providedLibraries = providedLibraries + other.providedLibraries,
        definedPermissions = definedPermissions + other.definedPermissions,
        usedPermissions = usedPermissions + other.usedPermissions,
        overlayTargets = overlayTargets + other.overlayTargets,
        version = version ?: other.version,
        targetSdk = targetSdk ?: other.targetSdk,
        queries = queries + other.queries,
        label = label ?: other.label,
        icon = icon ?: other.icon,
        signer = signer ?: other.signer,
        signerDigest = signerDigest ?: other.signerDigest,
        unreadable = unreadable || other.unreadable,
    )
}

/**
 * Reads every APK manifest of the work tree with aapt2 (the one apktool ships, cached by the jar's hash), eight at a
 * time, and keeps only the [AppFacts] lines: the whole xmltree of a ROM is about 15 MB, the facts under 100 KB.
 */
object AppManifests {
    private const val HEX = 16

    /** `Apk.manifests`'s, `Apk.labels`'s or `Apk.signers`'s output as facts per APK path (relative to `work/`). */
    fun parse(output: String): Map<String, AppFacts> {
        val blocks = linkedMapOf<String, MutableList<String>>()
        var current: MutableList<String>? = null
        output.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            if (line.startsWith("@ ")) {
                current = blocks.getOrPut(line.removePrefix("@ ")) { mutableListOf() }
            } else {
                current?.add(line)
            }
        }
        return blocks.mapValues { (_, lines) -> facts(lines) }
    }

    /** One APK's lines (`pkg x`, `persistent`, `uses lib`, ...) as facts. */
    private fun facts(lines: List<String>): AppFacts {
        fun values(key: String) = lines.filter { it.startsWith("$key ") }.map { it.substringAfter(' ') }.toSet()
        return AppFacts(
            packageId = values("pkg").firstOrNull(),
            sharedUserId = values("uid").firstOrNull(),
            persistent = "persistent" in lines,
            home = "home" in lines,
            inputMethod = "ime" in lines,
            camera = "camera" in lines,
            bootReceiver = "boot" in lines,
            requiredLibraries = values("uses") - values("optional"),
            optionalLibraries = values("optional"),
            providedLibraries = values("lib"),
            definedPermissions = values("perm"),
            usedPermissions = values("needs"),
            overlayTargets = values("overlay"),
            version = values("ver").firstOrNull(),
            // What follows the attribute's `)`: `=31` from aapt2 2.19, a typed `0x22` (hex) from older ones.
            targetSdk = values("sdk").firstOrNull()?.removePrefix("=")?.let { v ->
                if (v.startsWith("0x")) v.removePrefix("0x").toIntOrNull(HEX) else v.toIntOrNull()
            },
            queries = values("asks"),
            label = lines.firstOrNull { it.startsWith("label ") }?.substringAfter(' '),
            icon = values("icon").firstOrNull(),
            signer = lines.firstOrNull { it.startsWith("signer ") }?.substringAfter(' ')?.substringAfter(' '),
            signerDigest = lines.firstOrNull { it.startsWith("signer ") }?.split(' ')?.getOrNull(1),
            unreadable = "unreadable" in lines,
        )
    }
}
