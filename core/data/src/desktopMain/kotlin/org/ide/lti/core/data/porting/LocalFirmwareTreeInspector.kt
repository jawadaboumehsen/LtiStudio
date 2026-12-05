/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.porting

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.ide.lti.core.domain.porting.FirmwareTreeInspectorPort
import org.ide.lti.core.model.profile.FirmwarePartitionInventory
import org.ide.lti.core.model.profile.FirmwareTreeMetadata
import org.ide.lti.core.model.profile.PortInputRole
import java.io.File
import java.util.Properties

/**
 * Read-only host filesystem inspector for extracted firmware trees and Odin/archive folders.
 * Supports local Windows paths, UNC `\\wsl.localhost\<distro>\...` paths, and Linux paths.
 * Never mutates either input directory.
 */
class LocalFirmwareTreeInspector(private val activeDistro: () -> String? = { null }) : FirmwareTreeInspectorPort {

    override suspend fun inspect(
        role: PortInputRole,
        archivePath: String?,
        extractedPath: String?,
        wslDistro: String?,
    ): FirmwareTreeMetadata = withContext(Dispatchers.IO) {
        val distro = wslDistro ?: activeDistro()
        val archiveFile = archivePath?.takeIf { it.isNotBlank() }?.let { portHostFile(it, distro) }
        val archivePresent = archiveFile?.isFile == true ||
            (
                role == PortInputRole.TARGET && archiveFile?.isDirectory == true &&
                    archiveFile.listFiles().orEmpty().any {
                        it.isFile && it.name.startsWith("AP_", ignoreCase = true) &&
                            (
                                it.name.endsWith(".tar.md5", ignoreCase = true) ||
                                    it.name.endsWith(".tar", ignoreCase = true)
                                )
                    }
                )

        val extractedDir = extractedPath?.takeIf { it.isNotBlank() }?.let { portHostFile(it, distro) }
        val extractedPresent = extractedDir?.isDirectory == true

        if (!extractedPresent) {
            return@withContext FirmwareTreeMetadata(
                role = role,
                archivePath = archivePath.orEmpty(),
                extractedPath = extractedPath.orEmpty(),
                archivePresent = archivePresent,
                extractedPresent = false,
            )
        }

        inspectExtractedDirectory(
            role = role,
            archivePath = archivePath.orEmpty(),
            archivePresent = archivePresent,
            extractedDir = extractedDir,
            extractedPath = extractedPath.orEmpty(),
        )
    }

    private fun firstProp(props: Map<String, String>, vararg keys: String): String =
        keys.firstNotNullOfOrNull { props[it] }.orEmpty()

    private fun inspectExtractedDirectory(
        role: PortInputRole,
        archivePath: String,
        archivePresent: Boolean,
        extractedDir: File,
        extractedPath: String,
    ): FirmwareTreeMetadata {
        val props = readMergedBuildProps(extractedDir)
        val osMeta = readKeyValueFile(File(extractedDir, "os_partitions_metadata.txt"))

        val model = firstProp(props, "ro.product.vendor.model", "ro.product.system.model", "ro.product.odm.model")
        val codename = firstProp(props, "ro.product.vendor.device", "ro.product.system.device")
        val buildId = firstProp(props, "ro.build.id", "ro.system.build.id")
        val buildDisplay = firstProp(props, "ro.build.display.id", "ro.system.build.display.id")
        val androidVersion = firstProp(props, "ro.build.version.release", "ro.system.build.version.release")
            .toIntOrNull() ?: 0
        val apiLevel = firstProp(props, "ro.build.version.sdk", "ro.system.build.version.sdk")
            .toIntOrNull() ?: 0
        val fingerprint = firstProp(
            props,
            "ro.system.build.fingerprint",
            "ro.vendor.build.fingerprint",
            "ro.bootimage.build.fingerprint",
        )
        val primaryAbi = firstProp(props, "ro.product.cpu.abi")
        val supportedAbis = (props["ro.product.cpu.abilist"] ?: primaryAbi)
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val socPlatform = firstProp(props, "ro.product.board", "ro.board.platform", "ro.soc.model")
        val regionOrCsc = firstProp(props, "ro.csc.countryiso_code", "ro.csc.sales_code", "ro.boot.sales_code")

        val superSize = osMeta["super_partition_size"]?.toLongOrNull() ?: 0L
        val superGroupName = osMeta["super_partition_group"].orEmpty()
        val superGroupSize = osMeta["super_${superGroupName}_group_size"]?.toLongOrNull() ?: 0L

        val partitionNames = listOf(
            "system",
            "system_ext",
            "product",
            "vendor",
            "odm",
            "vendor_dlkm",
            "odm_dlkm",
            "system_dlkm",
        )
        val inventories = partitionNames.map { pName -> inspectPartition(extractedDir, pName) }

        val hasSeparateSystemExt = File(extractedDir, "system_ext").isDirectory
        val hasFoldedSystemExt = File(extractedDir, "system/system/system_ext").isDirectory

        val vendorVintfFiles = listXmlFiles(File(extractedDir, "vendor/etc/vintf"))
        val odmVintfFiles = listXmlFiles(File(extractedDir, "odm/etc/vintf"))
        val vendorSkus = (
            detectSkus(vendorVintfFiles, props["ro.boot.hardware.sku"]) +
                listOfNotNull(props["ro.product.vendor.device"]?.takeIf { it.isNotBlank() })
            ).distinct()
        val odmSkus = (
            detectSkus(odmVintfFiles, props["ro.boot.product.hardware.sku"]) +
                listOfNotNull(
                    props["ro.csc.sales_code"]?.takeIf { it.isNotBlank() },
                    props["ro.product.odm.device"]?.takeIf { it.isNotBlank() },
                )
            ).distinct()

        val kernelImages = buildMap {
            listOf("boot", "dtbo", "recovery", "vendor_boot").forEach { img ->
                val f = File(extractedDir, "kernel/$img.img").takeIf { it.isFile }
                    ?: File(extractedDir, "$img.img").takeIf { it.isFile }
                if (f != null) put(img, f.length())
            }
        }

        return FirmwareTreeMetadata(
            role = role,
            archivePath = archivePath,
            extractedPath = extractedPath,
            archivePresent = archivePresent,
            extractedPresent = true,
            model = model,
            codename = codename,
            regionOrCsc = regionOrCsc,
            buildId = buildId,
            buildDisplay = buildDisplay,
            androidVersion = androidVersion,
            apiLevel = apiLevel,
            fingerprint = fingerprint,
            primaryAbi = primaryAbi,
            supportedAbis = supportedAbis,
            socPlatform = socPlatform,
            superPartitionBytes = superSize,
            superGroupName = superGroupName,
            superGroupSizeBytes = superGroupSize,
            hasSeparateSystemExt = hasSeparateSystemExt,
            hasFoldedSystemExt = hasFoldedSystemExt,
            detectedVendorSkus = vendorSkus,
            detectedOdmSkus = odmSkus,
            vendorVintfManifestFiles = vendorVintfFiles,
            odmVintfManifestFiles = odmVintfFiles,
            kernelImages = kernelImages,
            partitions = inventories,
        )
    }

    private fun readMergedBuildProps(extractedDir: File): Map<String, String> {
        val candidates = listOf(
            File(extractedDir, "system/system/build.prop"),
            File(extractedDir, "system/build.prop"),
            File(extractedDir, "vendor/build.prop"),
            File(extractedDir, "product/etc/build.prop"),
            File(extractedDir, "odm/etc/build.prop"),
        )
        val merged = linkedMapOf<String, String>()
        candidates.filter { it.isFile }.forEach { propFile ->
            propFile.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && '=' in trimmed) {
                    val idx = trimmed.indexOf('=')
                    val k = trimmed.substring(0, idx).trim()
                    val v = trimmed.substring(idx + 1).trim()
                    if (k.isNotEmpty()) merged.putIfAbsent(k, v)
                }
            }
        }
        return merged
    }

    private fun readKeyValueFile(file: File): Map<String, String> {
        if (!file.isFile) return emptyMap()
        val props = Properties()
        file.inputStream().use { props.load(it) }
        return props.entries.associate { it.key.toString().trim() to it.value.toString().trim() }
    }

    private fun inspectPartition(extractedDir: File, partition: String): FirmwarePartitionInventory {
        val dir = File(extractedDir, partition)
        if (!dir.isDirectory) {
            return FirmwarePartitionInventory(partition = partition, present = false)
        }
        val fsConfigExists = File(extractedDir, "fs_config-$partition").isFile ||
            File(dir, "etc/fs_config_$partition").isFile
        val fileContextsExists = File(extractedDir, "file_context-$partition").isFile ||
            File(dir, "etc/selinux/${partition}_file_contexts").isFile
        val buildPropExists = File(dir, "build.prop").isFile ||
            File(dir, "system/build.prop").isFile ||
            File(dir, "etc/build.prop").isFile
        return FirmwarePartitionInventory(
            partition = partition,
            present = true,
            directoryPath = dir.absolutePath,
            sizeBytes = dir.walkTopDown().maxDepth(2).filter { it.isFile }.sumOf { it.length() },
            hasFileContexts = fileContextsExists,
            hasFsConfig = fsConfigExists,
            hasBuildProp = buildPropExists,
        )
    }

    private fun listXmlFiles(dir: File): List<String> {
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.extension.equals("xml", ignoreCase = true) }
            .map { it.relativeTo(dir).path.replace('\\', '/') }
            .sorted()
            .toList()
    }

    private fun detectSkus(xmlFiles: List<String>, propSku: String?): List<String> {
        val fromXml = xmlFiles.mapNotNull { path ->
            val match = Regex("""manifest_([A-Za-z0-9_-]+)\.xml""").find(path)
            match?.groupValues?.getOrNull(1)
        }
        return (listOfNotNull(propSku?.takeIf { it.isNotBlank() }) + fromXml).distinct()
    }
}
