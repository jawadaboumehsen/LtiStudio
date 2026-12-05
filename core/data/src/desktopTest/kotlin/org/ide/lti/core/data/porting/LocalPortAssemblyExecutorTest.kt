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

import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.porting.PortAnalyzeRequest
import org.ide.lti.core.domain.porting.PortAnalyzer
import org.ide.lti.core.domain.porting.PortAssemblyRequest
import org.ide.lti.core.model.profile.DefaultProfileCatalog
import org.ide.lti.core.model.profile.MetadataOwnershipSource
import org.ide.lti.core.model.profile.PartitionOrigin
import org.ide.lti.core.model.profile.PartitionRule
import org.ide.lti.core.model.profile.PortInputRole
import org.ide.lti.core.model.profile.SystemExtLayoutRule
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalPortAssemblyExecutorTest {

    @Test
    fun newWslOutputsResolveToTheSelectedDistroWithoutLocalFallback() {
        val output = "/home/user/workspace/new-output"
        assertEquals(
            """\\wsl.localhost\Debian\home\user\workspace\new-output""",
            portHostPath(output, "Debian", windows = true),
        )
        assertEquals(null, portHostPath(output, null, windows = true))
        assertEquals(output, portHostPath(output, null, windows = false))
        val unc = """\\wsl.localhost\Ubuntu\home\user\stock.zip"""
        assertEquals(unc, portHostPath(unc, "Debian", windows = true))
    }

    private fun populateSampleTrees(root: File): Pair<File, File> {
        val target = File(root, "target_extracted").apply { mkdirs() }
        val donor = File(root, "donor_extracted").apply { mkdirs() }

        // Target vendor, odm, kernel & sidecars (S21 Ultra p3s)
        File(target, "vendor/etc/vintf").mkdirs()
        File(target, "vendor/etc/vintf/manifest.xml").writeText("<manifest version=\"2.0\"/>")
        File(target, "vendor/build.prop").writeText("ro.product.vendor.model=SM-G998B\n")
        File(target, "odm/etc").mkdirs()
        File(target, "odm/etc/build.prop").writeText("ro.product.odm.device=p3s\n")
        File(target, "kernel").mkdirs()
        File(target, "kernel/boot.img").writeBytes(ByteArray(32))
        File(target, "fs_config-vendor").writeText("vendor/build.prop 0 0 0644\n")
        File(target, "file_context-vendor").writeText("/vendor/build\\.prop u:object_r:vendor_file:s0\n")
        File(target, "fs_config-odm").writeText("odm/etc/build.prop 0 0 0644\n")
        File(target, "file_context-odm").writeText("/odm/etc/build\\.prop u:object_r:vendor_file:s0\n")

        // Donor system, standalone system_ext, product & sidecars (S22 essi)
        File(donor, "system/system").mkdirs()
        File(donor, "system/system/build.prop").writeText("ro.system.build.version.sdk=36\n")
        File(donor, "system_ext/priv-app/SystemExtApp").mkdirs()
        File(donor, "system_ext/priv-app/SystemExtApp/SystemExtApp.apk").writeText("apk-payload")
        File(donor, "product/app").mkdirs()
        File(donor, "product/app/KeepMe.apk").writeText("product-payload")
        File(donor, "vendor").mkdirs()
        File(donor, "vendor/build.prop").writeText("ro.vendor.audio.gain=4\nro.unrelated=ignored\n")
        File(donor, "fs_config-system").writeText("system/system/build.prop 0 0 0644\n")
        File(donor, "file_context-system").writeText("/system/system/build\\.prop u:object_r:system_file:s0\n")
        File(donor, "fs_config-system_ext")
            .writeText("system_ext/priv-app/SystemExtApp/SystemExtApp.apk 0 0 0644\n")
        File(donor, "file_context-system_ext")
            .writeText("/system_ext/priv-app/SystemExtApp(/.*)? u:object_r:system_file:s0\n")
        File(donor, "fs_config-product").writeText("product/app/KeepMe.apk 0 0 0644\n")
        File(donor, "file_context-product").writeText("/product/app/KeepMe\\.apk u:object_r:system_file:s0\n")
        return target to donor
    }

    @Test
    fun assemblesFoldedSystemExtPreservingInputsAndMetadataAndSidecars() = runTest {
        val tempRoot = createTempDirectory("port-fold-test").toFile()
        try {
            val (target, donor) = populateSampleTrees(tempRoot)
            val work = File(tempRoot, "work")
            val inspector = LocalFirmwareTreeInspector()
            val odin = File(tempRoot, "odin").apply { mkdirs() }
            File(odin, "AP_fixture.tar.md5").writeText("fixture")
            val archiveOnly = inspector.inspect(PortInputRole.TARGET, odin.absolutePath, null)
            assertTrue(archiveOnly.archivePresent)
            assertFalse(archiveOnly.extractedPresent)

            val targetMeta = inspector.inspect(PortInputRole.TARGET, null, target.absolutePath)
            val donorPath = donor.absolutePath.replace('\\', '/')
            val donorMeta = inspector.inspect(PortInputRole.DONOR, donor.absolutePath, donorPath)
            assertEquals(donorPath, donorMeta.extractedPath)
            assertFalse(donorMeta.archivePresent)

            val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
            val analysis = PortAnalyzer().analyze(
                PortAnalyzeRequest(
                    profile = profile,
                    target = targetMeta,
                    donor = donorMeta,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            )
            assertTrue(analysis.packagingAllowed)

            val donorBeforeCount = donor.walkTopDown().count()
            val targetBeforeCount = target.walkTopDown().count()

            val executor = LocalPortAssemblyExecutor()
            val request = PortAssemblyRequest(
                profile = profile,
                partitionPlan = analysis.partitionPlan,
                targetExtractedDir = target.absolutePath,
                donorExtractedDir = donor.absolutePath,
                workDir = work.absolutePath,
                selectedVendorSku = "p3s",
                selectedOdmSku = "AUT",
            )
            val receipt = executor.assembleAndAdapt(request).getOrThrow()
            val donorApk = File(donor, "product/app/KeepMe.apk")
            donorApk.writeText("PRODUCT-PAYLOAD")
            val changedReceipt = executor.assembleAndAdapt(request).getOrThrow()
            assertTrue(receipt.assembledTreeDigest != changedReceipt.assembledTreeDigest)
            assertEquals(
                changedReceipt.assembledTreeDigest,
                executor.assembleAndAdapt(request).getOrThrow().assembledTreeDigest,
            )

            // A stale plan cannot silently omit a partition or replace the last good output.
            val product = File(donor, "product")
            val movedProduct = File(tempRoot, "removed-product")
            assertTrue(product.renameTo(movedProduct))
            val missing = executor.assembleAndAdapt(request)
            assertTrue(missing.exceptionOrNull()?.message?.contains("Planned partition 'product' is missing") == true)
            assertEquals("PRODUCT-PAYLOAD", File(work, "product/app/KeepMe.apk").readText())
            assertTrue(movedProduct.renameTo(product))

            // Inputs remain untouched
            assertEquals(donorBeforeCount, donor.walkTopDown().count())
            assertEquals(targetBeforeCount, target.walkTopDown().count())

            // Folded system_ext landed inside work/system/system/system_ext + sidecars merged + symlink tracked
            assertTrue(receipt.foldedSystemExt)
            val foldedApk = File(work, "system/system/system_ext/priv-app/SystemExtApp/SystemExtApp.apk")
            assertTrue(foldedApk.isFile)
            assertFalse(File(work, "system_ext").exists())
            assertTrue(
                receipt.preservedSymlinks.any {
                    it.linkRelativePath == "system/system_ext" && it.target == "/system/system_ext"
                },
            )
            val fcText = File(work, "file_context-system").readText()
            val fsText = File(work, "fs_config-system").readText()
            assertTrue(fcText.contains("/system/system_ext/priv-app/SystemExtApp"))
            assertTrue(fsText.contains("system/system/system_ext/priv-app/SystemExtApp"))

            // Donor audio property merged cleanly into target vendor/build.prop
            val mergedVendorProp = File(work, "vendor/build.prop").readText()
            assertTrue(mergedVendorProp.contains("ro.vendor.audio.gain=4"))
            assertFalse(mergedVendorProp.contains("ro.unrelated=ignored"))

            // Adaptations executed in profile order
            assertEquals(6, receipt.appliedAdaptations.size)
            assertEquals("HARDWARE_FAMILY", receipt.appliedAdaptations.first().layer)
            assertTrue(receipt.appliedAdaptations.any { it.layer == "TARGET_DEVICE" })
            assertTrue(receipt.appliedAdaptations.any { it.layer == "DONOR_FRAMEWORK" })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun supportsKeepSeparateSystemExtAndRollsBackCleanlyOnFailure() = runTest {
        val tempRoot = createTempDirectory("port-sep-rollback").toFile()
        try {
            val (target, donor) = populateSampleTrees(tempRoot)
            val work = File(tempRoot, "work")
            // Seed a previous good output that MUST survive rollback
            work.mkdirs()
            val goodSentinel = File(work, "previous_good_marker.txt").apply { writeText("good-build-v1") }

            val separateProfile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING.copy(
                systemExtLayout = SystemExtLayoutRule.KEEP_SEPARATE,
                partitionRules = DefaultProfileCatalog.P3S_TO_ESSI_PORTING.partitionRules.map {
                    if (it.partition == "system_ext") {
                        PartitionRule(
                            partition = "system_ext",
                            origin = PartitionOrigin.DONOR,
                            mountPath = "/system_ext",
                            systemExtLayout = SystemExtLayoutRule.KEEP_SEPARATE,
                            metadataSource = MetadataOwnershipSource.DONOR_SIDECAR,
                        )
                    } else {
                        it.copy(systemExtLayout = SystemExtLayoutRule.KEEP_SEPARATE)
                    }
                },
            )
            val analysis = PortAnalyzer().analyze(
                PortAnalyzeRequest(
                    profile = separateProfile,
                    target = LocalFirmwareTreeInspector().inspect(PortInputRole.TARGET, null, target.absolutePath),
                    donor = LocalFirmwareTreeInspector().inspect(PortInputRole.DONOR, null, donor.absolutePath),
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            )

            // 1. Mid-adaptation failure rolls back cleanly and preserves previous good work/
            val failed = LocalPortAssemblyExecutor().assembleAndAdapt(
                PortAssemblyRequest(
                    profile = separateProfile,
                    partitionPlan = analysis.partitionPlan,
                    targetExtractedDir = target.absolutePath,
                    donorExtractedDir = donor.absolutePath,
                    workDir = work.absolutePath,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                    failAtAdaptationId = "p3s-target-patches",
                ),
            )
            assertTrue(failed.isFailure)
            assertTrue(goodSentinel.isFile)
            assertEquals("good-build-v1", goodSentinel.readText())
            assertEquals(emptyList(), tempRoot.listFiles { f -> f.name.contains(".staging.") }.orEmpty().toList())

            val unsafe = LocalPortAssemblyExecutor().assembleAndAdapt(
                PortAssemblyRequest(
                    profile = separateProfile,
                    partitionPlan = analysis.partitionPlan.map { it.copy(partition = "../outside") },
                    targetExtractedDir = target.absolutePath,
                    donorExtractedDir = donor.absolutePath,
                    workDir = work.absolutePath,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            )
            assertEquals("Invalid partition name", unsafe.exceptionOrNull()?.message)
            assertEquals("good-build-v1", goodSentinel.readText())

            // 2. Clean run with KEEP_SEPARATE promotes standalone system_ext
            val ok = LocalPortAssemblyExecutor().assembleAndAdapt(
                PortAssemblyRequest(
                    profile = separateProfile,
                    partitionPlan = analysis.partitionPlan,
                    targetExtractedDir = target.absolutePath,
                    donorExtractedDir = donor.absolutePath,
                    workDir = work.absolutePath,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            ).getOrThrow()
            assertFalse(ok.foldedSystemExt)
            assertTrue(File(work, "system_ext/priv-app/SystemExtApp/SystemExtApp.apk").isFile)
            assertTrue(
                ok.preservedSymlinks.any {
                    it.linkRelativePath == "system/system/system_ext" && it.target == "/system_ext"
                },
            )
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun unicaPortingAdaptationsRunDuringAssemblyAndPreserveSffOverridesAfterMerge() = runTest {
        val tempRoot = createTempDirectory("unica-port-adapt").toFile()
        try {
            val (target, donor) = populateSampleTrees(tempRoot)
            val work = File(tempRoot, "work")
            val profile = DefaultProfileCatalog.P3S_TO_ESSI_PORTING
            val inspector = LocalFirmwareTreeInspector()
            val analysis = PortAnalyzer().analyze(
                PortAnalyzeRequest(
                    profile = profile,
                    target = inspector.inspect(PortInputRole.TARGET, null, target.absolutePath),
                    donor = inspector.inspect(PortInputRole.DONOR, null, donor.absolutePath),
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            )
            val plan = analysis.partitionPlan

            // Additional target files (Exynos 2100 / p3s)
            File(target, "vendor/build.prop").writeText(
                "ro.product.vendor.model=SM-G998B\nro.vendor.nfc.feature.chipname=NXP_PN553\n",
            )
            File(target, "vendor/lib").mkdirs()
            File(target, "vendor/lib/libexynoscamera3.so")
                .writeBytes(byteArrayOf(0x01, 0xF0.toByte(), 0xB1.toByte(), 0x26, 0x49, 0x02))
            File(target, "vendor/etc/selinux").mkdirs()
            File(target, "vendor/etc/selinux/plat_sepolicy_vers.txt").writeText("31.0\n")
            File(target, "vendor/etc/selinux/plat_pub_versioned.cil").writeText("(type existing_type)\n")
            File(target, "system/system/priv-app/DevGPUDriver-EX2100").mkdirs()
            File(target, "system/system/priv-app/DevGPUDriver-EX2100/DevGPUDriver-EX2100.apk").writeText("gpu")
            File(target, "system/system/etc").mkdirs()
            File(target, "system/system/etc/floating_feature.xml").writeText(
                "<SecFloatingFeatureSet>\n" +
                    "    <SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM>" +
                    "old_aod</SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM>\n" +
                    "    <SEC_FLOATING_FEATURE_COMMON_SUPPORT_KNOX_DESKTOP>" +
                    "TRUE</SEC_FLOATING_FEATURE_COMMON_SUPPORT_KNOX_DESKTOP>\n" +
                    "</SecFloatingFeatureSet>\n",
            )

            // Additional donor files (essi API 36)
            File(donor, "system/system/etc/selinux").mkdirs()
            File(donor, "system/system/build.prop").writeText(
                "ro.system.build.version.sdk=36\nro.build.version.release=16\n",
            )
            File(donor, "system/system/lib64").mkdirs()
            File(donor, "system/system/lib64/libstagefright.so")
                .writeBytes("pref_ro.product.model\u0000mid_ro.product.model\u0000end".toByteArray())
            File(donor, "system/system/priv-app/DevGPUDriver-EX2200").mkdirs()
            File(donor, "system/system/priv-app/DevGPUDriver-EX2200/DevGPUDriver-EX2200.apk").writeText("old")
            File(donor, "system/system/etc/floating_feature.xml").writeText(
                "<SecFloatingFeatureSet>\n" +
                    "    <SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM>" +
                    "donor_aod</SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM>\n" +
                    "    <SEC_FLOATING_FEATURE_LCD_SUPPORT_EXTRA_BRIGHTNESS>" +
                    "FALSE</SEC_FLOATING_FEATURE_LCD_SUPPORT_EXTRA_BRIGHTNESS>\n" +
                    "</SecFloatingFeatureSet>\n",
            )
            File(donor, "system_ext/etc/selinux/mapping").mkdirs()
            File(donor, "system_ext/etc/selinux/mapping/31.0.cil").writeText(
                "(expandtypeattribute (heatmap_default) true)\n(typeattribute good_31_0)\n",
            )
            File(donor, "product/etc").mkdirs()
            File(donor, "product/etc/build.prop").writeText("ro.frp.pst=/dev/block/frp\nro.keep=1\n")

            LocalPortAssemblyExecutor().assembleAndAdapt(
                PortAssemblyRequest(
                    profile = profile,
                    partitionPlan = plan,
                    targetExtractedDir = target.absolutePath,
                    donorExtractedDir = donor.absolutePath,
                    workDir = work.absolutePath,
                    selectedVendorSku = "p3s",
                    selectedOdmSku = "AUT",
                ),
            ).getOrThrow()

            // Debloat + target EX2100 driver + props + hex patch
            assertFalse(File(work, "system/system/priv-app/DevGPUDriver-EX2200").exists())
            assertTrue(File(work, "system/system/priv-app/DevGPUDriver-EX2100/DevGPUDriver-EX2100.apk").isFile)
            val sysProp = File(work, "system/system/build.prop").readText()
            assertTrue("ro.factory.model=SM-G998B" in sysProp)
            assertTrue("ro.oem_unlock_supported=0" in sysProp)
            assertFalse("ro.frp.pst=" in File(work, "product/etc/build.prop").readText())
            assertEquals(
                listOf<Byte>(0x01, 0x00, 0xBF.toByte(), 0x26, 0x49, 0x02),
                File(work, "vendor/lib/libexynoscamera3.so").readBytes().toList(),
            )

            // libstagefright.so ro.product.model\0 -> ro.boot.em.model\0 (same byte length, replaceAll)
            val patchedSf = File(work, "system/system/lib64/libstagefright.so").readBytes().decodeToString()
            assertFalse("ro.product.model\u0000" in patchedSf)
            assertEquals(2, Regex("ro\\.boot\\.em\\.model\\u0000").findAll(patchedSf).count())

            // Floating feature: SFF overrides survive merge and deprecated keys stay stripped
            val floating = File(work, "system/system/etc/floating_feature.xml").readText()
            assertTrue("activeclock=7,aodversion=7,clocktransition,coverboldfont" in floating)
            assertTrue(
                "<SEC_FLOATING_FEATURE_LCD_SUPPORT_EXTRA_BRIGHTNESS>" +
                    "TRUE</SEC_FLOATING_FEATURE_LCD_SUPPORT_EXTRA_BRIGHTNESS>" in floating,
            )
            assertTrue(
                "<SEC_FLOATING_FEATURE_BATTERY_SUPPORT_PASS_THROUGH>" +
                    "TRUE</SEC_FLOATING_FEATURE_BATTERY_SUPPORT_PASS_THROUGH>" in floating,
            )
            assertFalse("SEC_FLOATING_FEATURE_COMMON_SUPPORT_KNOX_DESKTOP" in floating)

            // SELinux stripped unused heatmap_default
            val cil = File(work, "system/system/system_ext/etc/selinux/mapping/31.0.cil").readText()
            assertFalse("heatmap_default" in cil)
            assertTrue("good_31_0" in cil)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
