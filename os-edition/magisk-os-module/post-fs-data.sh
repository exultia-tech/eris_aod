#!/system/bin/sh
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Early boot (pid 1 global mount namespace, pre-Zygote) for Titan Slim Cyberdeck OS
MODDIR=${0%/*}

if command -v magiskpolicy >/dev/null 2>&1; then
    for dom in untrusted_app untrusted_app_25 untrusted_app_27 untrusted_app_29 untrusted_app_30 untrusted_app_32 system_app platform_app priv_app magisk su; do
        magiskpolicy --live "allow $dom device chr_file { read write open ioctl getattr }" 2>/dev/null
        magiskpolicy --live "allow $dom configfs dir { read write open search getattr add_name remove_name }" 2>/dev/null
        magiskpolicy --live "allow $dom configfs file { read write open create getattr unlink }" 2>/dev/null
        magiskpolicy --live "allow $dom configfs lnk_file { read write open create getattr unlink }" 2>/dev/null
        magiskpolicy --live "allow $dom unlabeled dir { read write open search getattr add_name remove_name create rmdir }" 2>/dev/null
        magiskpolicy --live "allow $dom unlabeled file { read write open create getattr unlink execute execute_no_trans ioctl lock map }" 2>/dev/null
        magiskpolicy --live "allow $dom unlabeled lnk_file { read write open create getattr unlink }" 2>/dev/null
    done
fi

# Mount dedicated compartmentalized `nethunter` partition if present on Titan Slim UFS
NH_DEV="/dev/block/platform/bootdevice/by-name/nethunter"
[ ! -b "$NH_DEV" ] && NH_DEV="/dev/block/by-name/nethunter"

if [ -b "$NH_DEV" ]; then
    mkdir -p /mnt/nethunter /data/local/nhsystem
    chmod 0755 /mnt/nethunter /data/local /data/local/nhsystem
    e2fsck -p "$NH_DEV" >/dev/null 2>&1 || true
    if mountpoint -q /mnt/nethunter || mount -t ext4 -o rw,noatime,suid,dev,exec "$NH_DEV" /mnt/nethunter 2>/dev/null; then
        mkdir -p /mnt/nethunter/nhsystem /mnt/nethunter/nh_files /mnt/nethunter/loot /mnt/nethunter/logs /mnt/nethunter/tmp
        chmod 0755 /mnt/nethunter /mnt/nethunter/nhsystem /mnt/nethunter/loot /mnt/nethunter/logs
        chmod 1777 /mnt/nethunter/tmp
        chown 1023:1023 /mnt/nethunter/nh_files 2>/dev/null || true
        chmod 2777 /mnt/nethunter/nh_files 2>/dev/null || true
        chcon u:object_r:system_data_file:s0 /mnt/nethunter /mnt/nethunter/nhsystem /mnt/nethunter/loot /mnt/nethunter/logs /mnt/nethunter/tmp 2>/dev/null || true
        chcon -R u:object_r:media_rw_data_file:s0 /mnt/nethunter/nh_files 2>/dev/null || true
        mountpoint -q /data/local/nhsystem || mount -o bind /mnt/nethunter/nhsystem /data/local/nhsystem 2>/dev/null || true
    fi
fi
