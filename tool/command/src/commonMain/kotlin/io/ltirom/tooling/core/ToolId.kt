/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package io.ltirom.tooling.core

enum class ToolId(val logicalName: String) {
    ADB("adb"),
    FASTBOOT("fastboot"),
    AAPT2("aapt2"),
    AVBTOOL("avbtool"),
    APKTOOL("apktool"),
    SIGNAPK("signapk"),
    ZIPALIGN("zipalign"),
    LPMAKE("lpmake"),
    LPDUMP("lpdump"),
    LPUNPACK("lpunpack"),
    LPADD("lpadd"),
    LPFLASH("lpflash"),
    MKFS_EROFS("mkfs.erofs"),
    DUMP_EROFS("dump.erofs"),
    FSCK_EROFS("fsck.erofs"),
    EROFSFUSE("erofsfuse"),
    IMG2SDAT("img2sdat"),
    PAYLOAD_DUMPER_GO("payload-dumper-go"),
    GH("gh"),
    MKBOOTIMG("mkbootimg"),
    MKDTBOIMG("mkdtboimg"),
    UNPACK_BOOTIMG("unpack_bootimg"),
    REPACK_BOOTIMG("repack_bootimg"),
    MKBOOTFS("mkbootfs"),
    FEC("fec"),
    IMG2SIMG("img2simg"),
    SIMG2IMG("simg2img"),
    APPEND2SIMG("append2simg"),
    EXT2SIMG("ext2simg"),
    MAKE_F2FS("make_f2fs"),
    SLOAD_F2FS("sload_f2fs"),
    MKUSERIMG_MKE2FS("mkuserimg_mke2fs"),
    MKF2FSUSERIMG("mkf2fsuserimg"),
    E2FSDROID("e2fsdroid"),
    MKE2FS("mke2fs"),
    ;

    companion object {
        fun fromLogicalNameOrNull(name: String): ToolId? = entries.firstOrNull { it.logicalName == name }
    }
}
