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

import org.ide.lti.core.data.porting.PortTreeOps.appendUniqueLines
import org.ide.lti.core.data.porting.PortTreeOps.copyDirectoryFromTargetIfPresent
import org.ide.lti.core.data.porting.PortTreeOps.copyFromTargetIfPresent
import org.ide.lti.core.data.porting.PortTreeOps.deleteIfExists
import org.ide.lti.core.data.porting.PortTreeOps.deleteProp
import org.ide.lti.core.data.porting.PortTreeOps.findTreeDir
import org.ide.lti.core.data.porting.PortTreeOps.findTreeFile
import org.ide.lti.core.data.porting.PortTreeOps.hexPatchIfPresent
import org.ide.lti.core.data.porting.PortTreeOps.readProp
import org.ide.lti.core.data.porting.PortTreeOps.setProp
import org.ide.lti.core.model.profile.AdaptationStep
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Deterministic native (file, property, XML, SELinux CIL, and ELF binary) implementations of the UN1CA
 * porting adaptation steps declared in [org.ide.lti.core.model.profile.DefaultProfileCatalog.P3S_TO_ESSI_PORTING].
 *
 * Each step mutates only the staged work tree ([workDir]) while reading stock target or donor assets read-only,
 * and skips optional sub-rules cleanly when an input file is absent (e.g. minimal fixtures or single-SKU trees).
 */
internal object UnicaPortingAdaptations {

    private val LEGACY_FLOATING_DEPRECATED = setOf(
        "SEC_FLOATING_FEATURE_AUDIO_CONFIG_FMRADIO_EXTERNAL_DEVICE",
        "SEC_FLOATING_FEATURE_AUDIO_CONFIG_VOLUMEMONITOR_PHASE",
        "SEC_FLOATING_FEATURE_BATTERY_SUPPORT_WIRELESS_TX_5V_TA",
        "SEC_FLOATING_FEATURE_BIXBY_SUPPORT_USERKWD_WAKEUP",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_DEX_MODE",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_DUAL_IMS",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_CONVENTIONAL_MODE",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_D2D_NUMBER_TRANSFER_SEND_ONLY",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_DEX_ON_PC",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_EMBEDDED_SIM",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_EPDG_CROSS_SIM",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_KNOX_DESKTOP",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_SAFETYCARE",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_SPEN_ALERT",
        "SEC_FLOATING_FEATURE_FMRADIO_CONFIG_COMMON_SUPPORT_HYBRIDSEARCH",
        "SEC_FLOATING_FEATURE_FMRADIO_REMOVE_AF_MENU",
        "SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_EDGE_QUICKTOOLS_SCREEN_HEIGHT",
        "SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_SCREEN_RECORDER_ITEM",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_AUTO_ROTATION_OF_SMARTWIDGET",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_EAGLE_EYE",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_COLOR_ENGINE_VERSION",
        "SEC_FLOATING_FEATURE_GALLERY_SUPPORT_LOCATION_POI",
        "SEC_FLOATING_FEATURE_LOCKSCREEN_SUPPORT_VIDEO_PLAY_RANDOM_POSITION",
        "SEC_FLOATING_FEATURE_MMFW_CONFIG_SMART_MIRRORING_PACKAGE_NAME",
        "SEC_FLOATING_FEATURE_MMFW_SUPPORT_AI_UPSCALER",
        "SEC_FLOATING_FEATURE_MMFW_SUPPORT_MTK_SSM_SM_VIDEO",
        "SEC_FLOATING_FEATURE_MMFW_SUPPORT_MUSIC_AUTO_RECOMMENDATION",
        "SEC_FLOATING_FEATURE_SAIV_CONFIG_BEAUTY_FACE",
        "SEC_FLOATING_FEATURE_SETTINGS_SUPPORT_S_PEN_HOVERING_N_DETACHMENT",
        "SEC_FLOATING_FEATURE_SIP_CONFIG_STICKER_CONTENTS",
        "SEC_FLOATING_FEATURE_SIP_SUPPORT_DIRECT_WRITING_ENABLE",
        "SEC_FLOATING_FEATURE_WEATHER_SUPPORT_DETAIL_CITY_VIEW",
        "SEC_FLOATING_FEATURE_WIFI_SUPPORT_ADPS",
        "SEC_FLOATING_FEATURE_WLAN_SUPPORT_SECURE_WIFI",
    )

    private val FLOATING_BLACKLIST = setOf(
        "SEC_FLOATING_FEATURE_AUDIO_CONFIG_ASSISTANT_SPEAKER_MAX_VOLUME",
        "SEC_FLOATING_FEATURE_BIXBY_CONFIG_BARGEIN_PARAM_MODE",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_ACTION_CLASSIFIER",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_AI_DEFLICKER",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_MOIRE_REMOVAL",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_MOTIONPHOTO_DEFAULT_SOUND_TIMING",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_MOTIONPHOTO_DEFAULT_SOUND_TYPE",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_MYFILTER",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_STRIDE_OCR_VERSION",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_SUPERSTEADY_POPUP",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_VERSION_FILTER_PROVIDER",
        "SEC_FLOATING_FEATURE_CAMERA_DOCUMENTSCAN_SOLUTIONS",
        "SEC_FLOATING_FEATURE_CAMERA_SUPPORT_AI_HIGH_RESOLUTION_DRAFT_DOWNSCALE",
        "SEC_FLOATING_FEATURE_CAMERA_SUPPORT_CONTROLLING_WATCH",
        "SEC_FLOATING_FEATURE_CAMERA_SUPPORT_PRIVACY_TOGGLE",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_AI_VERSION",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_AWESOME_INTELLIGENCE",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_EDGE",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_MULTIMEDIA_EDITOR_PLUGIN_PACKAGES",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_SEP_CATEGORY",
        "SEC_FLOATING_FEATURE_COMMON_CONFIG_SMARTTUTOR_PACKAGES_PATH",
        "SEC_FLOATING_FEATURE_COMMON_DISABLE_NATIVE_AI",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_AI_AGENT",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_DESKTOP_WINDOWING",
        "SEC_FLOATING_FEATURE_COMMON_SUPPORT_LTW_REMOTE_APP",
        "SEC_FLOATING_FEATURE_CONTEXTSERVICE_ENABLE_SURVEY_MODE",
        "SEC_FLOATING_FEATURE_DWB_CONFIG_UNSUSPENDABLE_PACKAGE_NAME",
        "SEC_FLOATING_FEATURE_FACTORY_CONFIG_PART_REPLACEMENT_HISTORY",
        "SEC_FLOATING_FEATURE_FMRADIO_CONFIG_AVOID_REGION",
        "SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_PERSONALIZED_DATA_CORE",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_SCREEN_RECORDER",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_SMART_SUGGESTIONS_WIDGET",
        "SEC_FLOATING_FEATURE_FRAMEWORK_SUPPORT_STACK_WIDGET_AUTO_ROTATION",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_FACE_CLUSTER_VERSION",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_IMAGE_TAGGER_VERSION",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_PBE",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_PET_CLUSTER_VERSION",
        "SEC_FLOATING_FEATURE_GALLERY_SUPPORT_SPC_LOCATION_POI",
        "SEC_FLOATING_FEATURE_GALLERY_SUPPORT_STORYEDITOR",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_C2PA",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_IMAGE_CLIPPER",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_OBJECT_ERASER",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_REFLECTION_ERASER",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_SHADOW_ERASER",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_SMART_LASSO",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_SPOT_FIXER",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_STYLE_TRANSFER",
        "SEC_FLOATING_FEATURE_GPS_CONFIG_SUPL_VENDOR",
        "SEC_FLOATING_FEATURE_GRAPHICS_CONFIG_GAMEBOOSTER_SUICIDE_INTERVAL_MS",
        "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_3D_SURFACE_TRANSITION_FLAG",
        "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_GAMEBOOSTER_MANUAL_ROUTINE",
        "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_GAME_SERVER_POLICY_QUERIES",
        "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_RELUMINO_EFFECT_FLAG",
        "SEC_FLOATING_FEATURE_HWR_CONFIG_RECOGNITION_SUPPORT",
        "SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ANIMATION_TYPE",
        "SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ZERO_PAGE_PACKAGE_NAMES",
        "SEC_FLOATING_FEATURE_MSCH_SUPPORT_NLSEARCH",
        "SEC_FLOATING_FEATURE_RIL_CONFIG_DM_OPERATOR",
        "SEC_FLOATING_FEATURE_SAIV_CONFIG_AI_REVITAL_VERSION",
        "SEC_FLOATING_FEATURE_SAIV_CONFIG_ARDOODLE_LIB",
        "SEC_FLOATING_FEATURE_SAIV_CONFIG_MIDAS",
        "SEC_FLOATING_FEATURE_SAIV_SUPPORT_3DPHOTO",
        "SEC_FLOATING_FEATURE_SMART_VIEW_APP_CAST_SUPPORTED",
        "SEC_FLOATING_FEATURE_SYSTEMUI_CONFIG_EDGELIGHTING_FRAME_EFFECT",
        "SEC_FLOATING_FEATURE_SYSTEM_SUPPORT_SCREEN_CURTAIN",
        "SEC_FLOATING_FEATURE_VISION_CONFIG_IMAGE_TRANSLATION_OVERLAY_VERSION",
        "SEC_FLOATING_FEATURE_VISION_SUPPORT_AI_MY_FAVORITE_CONTENTS",
    )

    private val FLOATING_FALLBACK = mapOf(
        "SEC_FLOATING_FEATURE_AUDIO_CONFIG_INTERPRETER" to "0",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_MOTIONPHOTO_CAPTURE_MODE" to "[[3,1]]",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_QRCODE_INTERVAL" to "500",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_UW_DISTORTION_CORRECTION" to "0,0,0,0,0,0,0,0,0,0",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_WIDE_DISTORTION_CORRECTION" to "0,0,0,0,0,0,0,0,0,0",
        "SEC_FLOATING_FEATURE_CAMERA_CONFIG_WINE_DETECTOR" to "OFF",
        "SEC_FLOATING_FEATURE_CAMERA_GRAW_CONFIG_MFP_PIPELINE_MODE" to "V1",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_AI_EXPANSION" to "AI_Timelapse",
        "SEC_FLOATING_FEATURE_GENAI_SUPPORT_TIME_WEATHER_WALLPAPER" to "None",
        "SEC_FLOATING_FEATURE_GRAPHICS_CONFIG_GAME_DEFAULT_FRAMERATE" to "120",
        "SEC_FLOATING_FEATURE_GRAPHICS_CONFIG_GAMEBOOSTER_MORE_HEAT" to "30",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_BRIGHTNESS_ANIMATION" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_FULLSCREEN" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_HW_MDNIE" to "DDI",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_LOCAL_HBM" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_NATURAL_MODE_TYPE" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_PRIVACY_DISPLAY" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_VIVIDNESS" to "0",
        "SEC_FLOATING_FEATURE_LCD_CONFIG_VIVIDPLUS" to "0",
    )

    private val SELINUX_UNUSED_TYPES = listOf(
        "heatmap_default",
        "heatmap_default_exec",
        "attiqi_app",
        "attiqi_app_data_file",
        "ker_app",
        "kpp_app",
        "kpp_data_file",
        "hal_dsms_default",
        "hal_dsms_default_exec",
        "proc_compaction_proactiveness",
        "sbauth",
        "sbauth_exec",
        "audiomirroring",
        "audiomirroring_exec",
        "audiomirroring_service",
        "fabriccrypto",
        "fabriccrypto_exec",
        "fabriccrypto_data_file",
        "hal_dsms_service",
        "uwb_regulation_skip_prop",
    )

    private val EXYNOS2100_CAMERA_LIBS = listOf(
        "libAEBHDR_wrapper.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libAIQSolution_MPI.camera.samsung.so" to null,
        "libAIQSolution_MPISingleRGB40.camera.samsung.so" to null,
        "libBestPhoto.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libDeepDocRectify.camera.samsung.so" to null,
        "libDocShadowRemoval.arcsoft.so" to null,
        "libDualCamBokehCapture.camera.samsung.so" to null,
        "libFaceRecognition.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libFoodDetector.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libHREnhancementAPI.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libLocalTM_pcc.camera.samsung.so" to null,
        "libMPISingleRGB40.camera.samsung.so" to null,
        "libMPISingleRGB40Tuning.camera.samsung.so" to null,
        "libMultiFrameProcessing30.camera.samsung.so" to null,
        "libMultiFrameProcessing30.snapwrapper.camera.samsung.so" to null,
        "libMultiFrameProcessing30Tuning.camera.samsung.so" to null,
        "libObjectDetector_v1.camera.samsung.so" to null,
        "libRelighting_API.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libSceneDetector_v1.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libSmartScan.camera.samsung.so" to null,
        "libSwIsp_core.camera.samsung.so" to null,
        "libSwIsp_wrapper_v1.camera.samsung.so" to null,
        "libae_bracket_hdr.arcsoft.so" to null,
        "libarcsoft_dualcam_portraitlighting.so" to null,
        "libarcsoft_single_cam_glasses_seg.so" to null,
        "libdualcam_refocus_image.so" to null,
        "libfacialrestoration.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libfrtracking_engine.arcsoft.so" to null,
        "libhigh_dynamic_range.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libhigh_dynamic_range_bokeh.so" to null,
        "libhigh_res.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libhighres_enhancement.arcsoft.so" to null,
        "libhumantracking.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libhumantracking_util.camera.samsung.so" to null,
        "libhybridHDR_wrapper.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libhybrid_high_dynamic_range.arcsoft.so" to null,
        "libimage_enhancement.arcsoft.so" to "public.libraries-arcsoft.txt",
        "liblow_light_hdr.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libstartrail.camera.samsung.so" to null,
        "libsuperresolution.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libsuperresolution_wrapper_v2.camera.samsung.so" to "public.libraries-camera.samsung.txt",
        "libveengine.arcsoft.so" to null,
        "lib_pet_detection.arcsoft.so" to null,
    )

    private val P3S_CAMERA_LIBS = listOf(
        "libsame_source_hdr.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libsuperresolution_raw.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libsuperresolutionraw_wrapper_v2.camera.samsung.so" to null,
        "libuwsuperresolution.arcsoft.so" to "public.libraries-arcsoft.txt",
        "libuwsuperresolution_wrapper_v1.camera.samsung.so" to "public.libraries-camera.samsung.txt",
    )

    fun applyStep(step: AdaptationStep, workDir: File, targetDir: File, donorDir: File, selectedVendorSku: String) {
        when (step.id) {
            "exynos2100-platform-patches" -> applyExynos2100PlatformPatches(workDir, targetDir, selectedVendorSku)
            "exynos2100-platform-debloat-sff" -> applyExynos2100DebloatAndSff(workDir)
            "p3s-target-patches" -> applyP3sTargetPatches(workDir, targetDir)
            "p3s-target-overlay-vintf" -> applyP3sOverlayVintf(workDir, targetDir)
            "essi-framework-adaptations" -> applyEssiFrameworkAdaptations(workDir, targetDir, donorDir)
            else -> Unit
        }
    }

    private fun applyExynos2100PlatformPatches(workDir: File, targetDir: File, selectedVendorSku: String) {
        // Hotword enrollment EX4 -> target EX3
        deleteIfExists(File(workDir, "product/priv-app/HotwordEnrollmentOKGoogleEx4CORTEXM55"))
        deleteIfExists(File(workDir, "product/priv-app/HotwordEnrollmentXGoogleEx4CORTEXM55"))
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "product/priv-app/HotwordEnrollmentOKGoogleEx3CORTEXM4/HotwordEnrollmentOKGoogleEx3CORTEXM4.apk",
        )
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "product/priv-app/HotwordEnrollmentXGoogleEx3CORTEXM4/HotwordEnrollmentXGoogleEx3CORTEXM4.apk",
        )

        // Target EX2100 GPU/Game drivers & sensor/LED permissions
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "system/system/priv-app/DevGPUDriver-EX2100/DevGPUDriver-EX2100.apk",
        )
        copyFromTargetIfPresent(targetDir, workDir, "system/system/priv-app/GameDriver-EX2100/GameDriver-EX2100.apk")
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "system/system/etc/permissions/android.hardware.sensor.hifi_sensors.xml",
        )
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "system/system/etc/permissions/privapp-permissions-com.samsung.android.app.ledbackcover.xml",
        )
        copyFromTargetIfPresent(
            targetDir,
            workDir,
            "system/system/priv-app/LedBackCoverAppUnbound/LedBackCoverAppUnbound.apk",
        )

        // Exynos2100 edge_lighting: ro.factory.model = ro.product.vendor.model
        val vendorModel = readProp(File(workDir, "vendor/build.prop"), "ro.product.vendor.model")
        val sysProp = File(workDir, "system/system/build.prop")
        if (vendorModel.isNotEmpty() && sysProp.isFile) {
            setProp(sysProp, "ro.factory.model", vendorModel)
        }

        // Exynos2100 stock_props: dedupe lines, add spatializer + codec2 prop, delete ro.frp.pst in product
        if (sysProp.isFile) {
            val distinct = sysProp.readText().replace("\r\n", "\n").lines().distinct()
            sysProp.writeText(distinct.joinToString("\n").trimEnd('\n') + "\n")
            setProp(sysProp, "ro.audio.spatializer_enabled", "true")
            setProp(sysProp, "debug.codec2.stop_hal_before_surface", "1")
        }
        val prodProp = File(workDir, "product/etc/build.prop")
        if (prodProp.isFile) {
            deleteProp(prodProp, "ro.frp.pst")
        }

        // Exynos2100 camera libraries + public.libraries entries
        installCameraLibs(targetDir, workDir, EXYNOS2100_CAMERA_LIBS)

        // Optional single-SIM patch when explicitly requested for single-SIM SKU
        if (selectedVendorSku.contains("single", ignoreCase = true)) {
            val secRil = File(workDir, "vendor/bin/secril_config_svc")
            if (secRil.isFile) {
                hexPatchIfPresent(secRil, "40008052", "20008052")
            }
        }
    }

    private fun applyExynos2100DebloatAndSff(workDir: File) {
        val debloatPaths = listOf(
            "system/system/app/WifiRROverlayAppLls",
            "system/system/priv-app/DevGPUDriver-EX2200",
            "system/system/priv-app/GameDriver-EX2200",
            "product/overlay/SoftapOverlayQC",
            "system/dpolicy_system",
            "vendor/etc/dpolicy",
            "system/system/etc/proca.db",
            "vendor/recovery-from-boot.p",
            "vendor/bin/install-recovery.sh",
            "vendor/etc/init/vendor_flash_recovery.rc",
            "system/system/preload",
            "system/system/app/MAPSAgent",
            "system/system/etc/permissions/privapp-permissions-com.samsung.android.game.gamehome.xml",
            "system/system/priv-app/GameHome",
            "system/system/etc/permissions/privapp-permissions-com.samsung.android.app.updatecenter.xml",
            "system/system/priv-app/AppUpdateCenter",
            "system/system/etc/permissions/privapp-permissions-com.sec.bcservice.xml",
            "system/system/priv-app/BCService",
            "product/app/BardShell",
            "product/app/Gmail2",
            "product/app/AssistantShell",
            "product/app/Chrome",
            "product/app/DuoStub",
            "product/app/Maps",
            "system/system/app/PlayAutoInstallConfig",
            "system/system/app/LiveTranscribe",
            "system/system/etc/sysconfig/feature-a11y-preload.xml",
        )
        debloatPaths.forEach { deleteIfExists(File(workDir, it)) }

        val vplList = File(workDir, "system/system/etc/vpl_apks_count_list.txt")
        if (vplList.isFile) vplList.writeText("")

        // Remove dexpreopt oat folders in product/system/system_ext
        listOf("product", "system", "system_ext").forEach { part ->
            val partDir = File(workDir, part)
            if (partDir.isDirectory) {
                partDir.walkTopDown()
                    .filter { it.isDirectory && it.name == "oat" }
                    .toList()
                    .forEach { it.deleteRecursively() }
            }
        }

        // Exynos2100 sff.sh entries
        val floating = File(workDir, "system/system/etc/floating_feature.xml")
        if (floating.isFile) {
            setFloatingFeatures(floating, EXYNOS2100_SFF_OVERRIDES)
        }
    }

    private fun applyP3sTargetPatches(workDir: File, targetDir: File) {
        // target/p3s/patches/camera
        installCameraLibs(targetDir, workDir, P3S_CAMERA_LIBS)

        // target/p3s/patches/raw_camera (hex patches enabling RAW support on libexynoscamera3.so)
        val cam32 = File(workDir, "vendor/lib/libexynoscamera3.so")
        if (cam32.isFile) hexPatchIfPresent(cam32, "f0b12649", "00bf2649")
        val cam64 = File(workDir, "vendor/lib64/libexynoscamera3.so")
        if (cam64.isFile) hexPatchIfPresent(cam64, "88020036c10d00b0", "1f2003d5c10d00b0")

        // target/p3s/patches/variants SELinux rules (when unifying SM-G998B / SM-G998N vendor)
        val vendorSepolicy = File(workDir, "vendor/etc/selinux/vendor_sepolicy.cil")
        val hasG998nVariant = File(workDir, "vendor/firmware/SM-G998N").isDirectory ||
            File(workDir, "vendor/tee_SM-G998N").isDirectory
        if (vendorSepolicy.isFile && hasG998nVariant) {
            val rules = listOf(
                "(allow init_30_0 tee_file (dir (mounton)))",
                "(allow priv_app_30_0 tee_file (dir (getattr)))",
                "(allow init_30_0 vendor_firmware_file (file (mounton)))",
                "(allow priv_app_30_0 vendor_firmware_file (file (getattr)))",
                "(allow init_30_0 vendor_npu_firmware_file (file (mounton)))",
                "(allow priv_app_30_0 vendor_npu_firmware_file (file (getattr)))",
            )
            appendUniqueLines(vendorSepolicy, rules)
        }
    }

    private fun applyP3sOverlayVintf(workDir: File, targetDir: File) {
        // p3s VINTF & camera XMLs from target firmware
        copyFromTargetIfPresent(targetDir, workDir, "system/system/etc/vintf/compatibility_matrix.device.xml")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/etc/vintf/manifest.xml")
        copyDirectoryFromTargetIfPresent(targetDir, workDir, "system/system/cameradata/portrait_data")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/cameradata/singletake/service-feature.xml")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/cameradata/aremoji-feature.xml")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/cameradata/camera-feature.xml")

        val cameraFeature = File(workDir, "system/system/cameradata/camera-feature.xml")
        if (cameraFeature.isFile) {
            val filtered = cameraFeature.readLines().filterNot { "DURING_SMARTVIEW" in it }
            cameraFeature.writeText(filtered.joinToString("\n") + "\n")
        }

        // target/p3s/sff.sh
        val floating = File(workDir, "system/system/etc/floating_feature.xml")
        if (floating.isFile) {
            setFloatingFeatures(floating, P3S_SFF_OVERRIDES)
        }
    }

    private fun applyEssiFrameworkAdaptations(workDir: File, targetDir: File, donorDir: File) {
        // 1. __floating_feature merge (UN1CA DEPRECATED / BLACKLIST / FALLBACK)
        val workFloating = File(workDir, "system/system/etc/floating_feature.xml")
        val targetFloating = findTreeFile(targetDir, "system/system/etc/floating_feature.xml")
        if (workFloating.isFile && targetFloating != null) {
            mergeFloatingFeatures(workFloating, targetFloating)
            if (File(workDir, ".lti_adaptations/exynos2100-platform-debloat-sff.applied").isFile) {
                setFloatingFeatures(workFloating, EXYNOS2100_SFF_OVERRIDES)
            }
            if (File(workDir, ".lti_adaptations/p3s-target-overlay-vintf.applied").isFile) {
                setFloatingFeatures(workFloating, P3S_SFF_OVERRIDES)
            }
        }

        // 2. unica/patches/selinux CIL stripper & duplicate vendor_property_contexts comment-out
        stripUnsupportedSelinuxEntries(workDir)

        // 3. unica/patches/miscs OEM unlock prop + __props plat_property_contexts
        val vendorProp = File(workDir, "vendor/build.prop")
        val sysProp = File(workDir, "system/system/build.prop")
        if (vendorProp.isFile) setProp(vendorProp, "ro.oem_unlock_supported", "0")
        if (sysProp.isFile) setProp(sysProp, "ro.oem_unlock_supported", "0")
        val propCtx = File(workDir, "system/system/etc/selinux/plat_property_contexts")
        if (propCtx.isFile) {
            appendUniqueLines(
                propCtx,
                listOf(
                    "ro.unica.version u:object_r:build_prop:s0 exact string",
                    "ro.unica.timestamp u:object_r:build_prop:s0 exact string",
                    "ro.unica.device u:object_r:build_prop:s0 exact string",
                    "ro.unica.camera u:object_r:build_prop:s0 exact string",
                ),
            )
        }

        // 4. unica/patches/nfc prop & conf alignment
        if (vendorProp.isFile && readProp(vendorProp, "ro.vendor.nfc.feature.chipname") == "NXP_PN553") {
            setProp(vendorProp, "ro.vendor.nfc.feature.chipname", "NXP_SN100U")
        }
        reconcileTargetFile(targetDir, workDir, "system/system/etc/libnfc-nci.conf")
        reconcileTargetFile(targetDir, workDir, "system/system/etc/libnfc-nci_temp.conf")

        // 5. unica/patches/stock_blobs target feature XMLs, ALSA, bootanim, SAIV
        reconcilePermissionsFeatures(targetDir, workDir)
        reconcileTargetFile(targetDir, workDir, "system/system/usr/share/alsa/alsa.conf")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/media/bootsamsung.qmg")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/media/bootsamsungloop.qmg")
        copyFromTargetIfPresent(targetDir, workDir, "system/system/media/shutdown.qmg")
        copyDirectoryFromTargetIfPresent(targetDir, workDir, "system/system/saiv")

        // Ensure donor textrecognition/cluster_pb/aig/midas remain available if present on donor
        copyDirectoryFromTargetIfPresent(donorDir, workDir, "system/system/saiv/textrecognition")

        // 6. unica/patches/camera libstagefright model prop fix ("ro.product.model\0" -> "ro.boot.em.model\0")
        listOf(
            "system/system/lib/libstagefright.so",
            "system/system/lib64/libstagefright.so",
        ).forEach { rel ->
            val so = File(workDir, rel)
            if (so.isFile) {
                hexPatchIfPresent(
                    so,
                    "726f2e70726f647563742e6d6f64656c00",
                    "726f2e626f6f742e656d2e6d6f64656c00",
                    replaceAll = true,
                )
            }
        }
    }

    private fun mergeFloatingFeatures(workFile: File, targetFile: File) {
        val workFeatures = parseFloatingFeatures(workFile)
        val targetFeatures = parseFloatingFeatures(targetFile)
        val merged = workFeatures.toMutableMap()

        for (key in workFeatures.keys) {
            if (key in FLOATING_BLACKLIST) continue
            val replacement = targetFeatures[key] ?: FLOATING_FALLBACK[key]
            if (replacement == null) {
                merged.remove(key)
            } else {
                merged[key] = replacement
            }
        }
        for ((key, value) in targetFeatures) {
            if (key in FLOATING_BLACKLIST || key in LEGACY_FLOATING_DEPRECATED) continue
            if (key !in workFeatures) {
                merged[key] = value
            }
        }
        writeFloatingFeatures(workFile, merged)
    }

    private fun parseFloatingFeatures(file: File): LinkedHashMap<String, String> {
        val out = linkedMapOf<String, String>()
        val tagRegex = Regex("""^\s*<(SEC_FLOATING_FEATURE_[A-Z0-9_]+)>(.*)</\1>\s*$""")
        for (line in file.readLines()) {
            val match = tagRegex.find(line) ?: continue
            out[match.groupValues[1]] = match.groupValues[2]
        }
        return out
    }

    private fun writeFloatingFeatures(file: File, features: Map<String, String>) {
        val sb = StringBuilder()
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<SecFloatingFeatureSet>")
        for ((key, value) in features.entries.sortedBy { it.key }) {
            sb.appendLine("    <$key>$value</$key>")
        }
        sb.appendLine("</SecFloatingFeatureSet>")
        file.writeText(sb.toString())
    }

    private val EXYNOS2100_SFF_OVERRIDES = mapOf(
        "SEC_FLOATING_FEATURE_BATTERY_SUPPORT_PASS_THROUGH" to "TRUE",
        "SEC_FLOATING_FEATURE_GALLERY_CONFIG_LIVEFOCUS_EFFECT_DUAL_BOKEH" to
            "BLUR,EFFECT,BIGBOKEH,PORTRAIT,RELIGHT,REFOCUS,LIGHT360,PL_LITE_360",
    )

    private val P3S_SFF_OVERRIDES = mapOf(
        "SEC_FLOATING_FEATURE_FRAMEWORK_CONFIG_AOD_ITEM" to
            "activeclock=7,aodversion=7,clocktransition,coverboldfont",
        "SEC_FLOATING_FEATURE_LCD_SUPPORT_EXTRA_BRIGHTNESS" to "TRUE",
    )

    private fun setFloatingFeatures(file: File, entries: Map<String, String>) {
        val map = parseFloatingFeatures(file)
        map.putAll(entries)
        writeFloatingFeatures(file, map)
    }

    private fun stripUnsupportedSelinuxEntries(workDir: File) {
        val versFile = File(workDir, "vendor/etc/selinux/plat_sepolicy_vers.txt")
        val pubFile = File(workDir, "vendor/etc/selinux/plat_pub_versioned.cil")
        val vers = versFile.takeIf { it.isFile }?.readLines()?.firstOrNull()?.trim().orEmpty()
        val sysExtBase = if (File(workDir, "system_ext/etc/selinux").isDirectory) {
            File(workDir, "system_ext")
        } else {
            File(workDir, "system/system/system_ext")
        }
        val mappingCil = File(sysExtBase, "etc/selinux/mapping/$vers.cil")
        if (!pubFile.isFile || vers.isEmpty() || !mappingCil.isFile) return
        val pubText = pubFile.readText()
        val apiVersSuffixes = File(sysExtBase, "etc/selinux/mapping").listFiles()
            ?.mapNotNull { file ->
                file.name
                    .takeIf { name -> name.endsWith(".cil") && ".compat." !in name }
                    ?.removeSuffix(".cil")
                    ?.replace('.', '_')
            }
            .orEmpty()

        val unsupported = SELINUX_UNUSED_TYPES.filter { "(type $it)" !in pubText }
        if (unsupported.isEmpty()) return

        var cilLines = mappingCil.readLines()
        val sysExtSepolicy = File(sysExtBase, "etc/selinux/system_ext_sepolicy.cil")
        val platSepolicy = File(workDir, "system/system/etc/selinux/plat_sepolicy.cil")

        for (typeName in unsupported) {
            val verToken = "${typeName}_${vers.replace('.', '_')}"
            cilLines = cilLines.filterNot { line ->
                "($typeName)" in line || verToken in line || apiVersSuffixes.any { "${typeName}_$it" in line }
            }
            stripGenfscon(sysExtSepolicy, typeName)
            stripGenfscon(platSepolicy, typeName)
        }
        mappingCil.writeText(cilLines.joinToString("\n") + "\n")

        val sysExtProps = File(sysExtBase, "etc/selinux/system_ext_property_contexts")
        val vendorProps = File(workDir, "vendor/etc/selinux/vendor_property_contexts")
        if (sysExtProps.isFile && vendorProps.isFile) {
            val sysExtText = sysExtProps.readLines()
            if (sysExtText.any { it.startsWith("init.svc.vendor.wvkprov_server_hal") }) {
                val updated = vendorProps.readLines().map { line ->
                    if (line.startsWith("init.svc.vendor.wvkprov_server_hal")) "#SEC_DUPLICATE: $line" else line
                }
                vendorProps.writeText(updated.joinToString("\n") + "\n")
            }
        }
    }

    private fun stripGenfscon(file: File, typeName: String) {
        if (!file.isFile) return
        val updated = file.readLines().filterNot { "genfscon" in it && typeName in it }
        file.writeText(updated.joinToString("\n") + "\n")
    }

    private fun installCameraLibs(targetDir: File, workDir: File, entries: List<Pair<String, String?>>) {
        for ((lib, listName) in entries) {
            val copied = copyFromTargetIfPresent(targetDir, workDir, "system/system/lib64/$lib")
            if (copied && listName != null) {
                val pubList = File(workDir, "system/system/etc/$listName")
                if (pubList.isFile) appendUniqueLines(pubList, listOf(lib))
            }
        }
    }

    private fun reconcilePermissionsFeatures(targetDir: File, workDir: File) {
        val workPerm = File(workDir, "system/system/etc/permissions")
        val targetPerm = findTreeDir(targetDir, "system/system/etc/permissions") ?: return
        if (!workPerm.isDirectory) return
        val targetNames = targetPerm.listFiles()
            ?.map { file -> file.name }
            ?.filter { name -> name.startsWith("com.sec.feature.") }
            ?.toSet()
            .orEmpty()
        workPerm.listFiles()?.filter { it.name.startsWith("com.sec.feature.") && it.name !in targetNames }
            ?.forEach { it.delete() }
        for (name in targetNames) {
            copyFromTargetIfPresent(targetDir, workDir, "system/system/etc/permissions/$name")
        }
    }

    private fun reconcileTargetFile(targetDir: File, workDir: File, relPath: String) {
        val dest = File(workDir, relPath)
        val src = findTreeFile(targetDir, relPath)
        if (src != null) {
            dest.parentFile?.mkdirs()
            Files.copy(src.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } else if (dest.isFile) {
            dest.delete()
        }
    }
}
