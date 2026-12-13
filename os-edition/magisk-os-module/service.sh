#!/system/bin/sh
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Late-start service for Unihertz Titan Slim Cyberdeck OS (Gargoyle LineageOS 20 + NetHunter + Flipper)
MODDIR=${0%/*}
if [ -d /mnt/nethunter/logs ]; then
    LOGFILE="/mnt/nethunter/logs/eris_aod_boot.log"
else
    LOGFILE="/data/local/tmp/eris_aod_boot.log"
fi

log_msg() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $1" >> "$LOGFILE"
}

echo "=== ERIS_AOD // REV 1 — Titan Slim OS Boot Init ===" > "$LOGFILE"

# 1. Load compiled 4.14.186 Titan Slim kernel modules (.ko) in dependency order (if present)
MODPATH="$MODDIR/modules"
for mod in \
    usbserial.ko \
    cdc-acm.ko \
    cp210x.ko \
    ch341.ko \
    ftdi_sio.ko \
    rfkill.ko \
    ecdh_generic.ko \
    bluetooth.ko \
    hci_vhci.ko \
    mac80211.ko \
    can.ko \
    can-dev.ko \
    can-raw.ko \
    can-bcm.ko \
    can-gw.ko \
    vcan.ko \
    rt2x00lib.ko \
    rt2x00usb.ko \
    rt2800lib.ko \
    rt2800usb.ko \
    mt7601u.ko \
    ath.ko \
    ath9k_hw.ko \
    ath9k_common.ko \
    ath9k_htc.ko \
    eeprom_93cx6.ko \
    rtl8187.ko
do
    if [ -f "$MODPATH/$mod" ]; then
        if insmod "$MODPATH/$mod" 2>>"$LOGFILE"; then
            log_msg "Loaded kernel module: $mod"
        else
            log_msg "WARN: Could not load $mod"
        fi
    fi
done

# 2. Pre-provision MediaTek MT6771 ConfigFS USB HID Keyboard (hid.gs0), Mouse (hid.gs1) & Mass Storage
#    (Verified CONFIG_USB_CONFIGFS_F_HID=y & CONFIG_USB_CONFIGFS_MASS_STORAGE=y in Titan Slim stock boot.img!)
GADGET="/config/usb_gadget/g1"
if [ -d "$GADGET" ]; then
    if [ ! -d "$GADGET/functions/hid.gs0" ]; then
        mkdir -p "$GADGET/functions/hid.gs0"
        echo 1 > "$GADGET/functions/hid.gs0/protocol"
        echo 1 > "$GADGET/functions/hid.gs0/subclass"
        echo 8 > "$GADGET/functions/hid.gs0/report_length"
        printf '\x05\x01\x09\x06\xa1\x01\x05\x07\x19\xe0\x29\xe7\x15\x00\x25\x01\x75\x01\x95\x08\x81\x02\x95\x01\x75\x08\x81\x03\x95\x05\x75\x01\x05\x08\x19\x01\x29\x05\x91\x02\x95\x01\x75\x03\x91\x03\x95\x06\x75\x08\x15\x00\x25\x65\x05\x07\x19\x00\x29\x65\x81\x00\xc0' > "$GADGET/functions/hid.gs0/report_desc"
        log_msg "Provisioned ConfigFS HID Keyboard hid.gs0"
    fi
    if [ ! -d "$GADGET/functions/hid.gs1" ]; then
        mkdir -p "$GADGET/functions/hid.gs1"
        echo 2 > "$GADGET/functions/hid.gs1/protocol"
        echo 1 > "$GADGET/functions/hid.gs1/subclass"
        echo 4 > "$GADGET/functions/hid.gs1/report_length"
        printf '\x05\x01\x09\x02\xa1\x01\x09\x01\xa1\x00\x05\x09\x19\x01\x29\x03\x15\x00\x25\x01\x75\x01\x81\x02\x95\x01\x75\x03\x81\x01\x05\x01\x09\x30\x09\x31\x09\x38\x15\x81\x25\x7f\x75\x08\x95\x03\x81\x06\xc0\xc0' > "$GADGET/functions/hid.gs1/report_desc"
        log_msg "Provisioned ConfigFS HID Mouse hid.gs1"
    fi
    if [ ! -d "$GADGET/functions/mass_storage.usb0" ]; then
        mkdir -p "$GADGET/functions/mass_storage.usb0/lun.0" 2>/dev/null
        log_msg "Provisioned ConfigFS Mass Storage mass_storage.usb0"
    fi
fi

# Wait for Android 13 boot completion
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 3

chmod 666 /dev/hidg0 /dev/hidg1 /dev/vhci /dev/ttyACM* 2>/dev/null || true

# 3. Disable Android 13 Phantom Process Killer so Kali tmux/KeX/Flipper bridge never get reaped
device_config set_sync_disabled_for_tests persistent 2>/dev/null
device_config put activity_manager max_phantom_processes 2147483647 2>/dev/null
settings put global settings_enable_monitor_phantom_procs false 2>/dev/null
log_msg "Disabled Android 13 Phantom Process Killer"

# 4. Run Gargoyle Titan Slim hardware/BT/VoLTE/320dpi setup
chmod 0755 "$MODDIR/system/bin/rumplestilzken_firstboot.sh" 2>/dev/null
/system/bin/sh "$MODDIR/system/bin/rumplestilzken_firstboot.sh"
log_msg "Applied Gargoyle Titan Slim hardware & 320 DPI settings"

# 5. Apply Titan Slim LTE/VoLTE TCPMSS & CarrierConfig fixes (from gargoyle-titan-slim-fixes)
iptables -t mangle -C POSTROUTING -o ccmni+ -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --set-mss 1350 2>/dev/null || \
    iptables -t mangle -I POSTROUTING 1 -o ccmni+ -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --set-mss 1350 2>/dev/null || true
ip6tables -t mangle -C POSTROUTING -o ccmni+ -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --set-mss 1330 2>/dev/null || \
    ip6tables -t mangle -I POSTROUTING 1 -o ccmni+ -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --set-mss 1330 2>/dev/null || true
cmd phone cc set-value -s 0 -p carrier_volte_available_bool true 2>/dev/null || true
cmd phone cc set-value -s 1 -p carrier_volte_available_bool true 2>/dev/null || true

# 6. Set Titan Cyberdeck OS as sole system HOME shell & neutralize stock Trebuchet
if pm list packages | grep -q "^package:com.erisaod.deck.os$"; then
    cmd role add-role-holder --user 0 android.app.role.HOME com.erisaod.deck.os 2>/dev/null || true
    pm disable-user --user 0 org.lineageos.trebuchet 2>/dev/null || true
    pm disable-user --user 0 com.android.launcher3 2>/dev/null || true
    for perm in \
        android.permission.BLUETOOTH_SCAN \
        android.permission.BLUETOOTH_CONNECT \
        android.permission.ACCESS_FINE_LOCATION \
        android.permission.ACCESS_COARSE_LOCATION \
        android.permission.POST_NOTIFICATIONS
    do
        pm grant com.erisaod.deck.os "$perm" 2>/dev/null || true
    done
    # Pre-grant Magisk root policy (policy=2) to CyberdeckOS Shell & NetHunter apps
    for pkg in com.erisaod.deck.os com.offsec.nethunter com.offsec.nhterm; do
        uid=$(dumpsys package "$pkg" 2>/dev/null | grep -m1 "userId=" | sed -E 's/.*userId=([0-9]+).*/\1/')
        if [ -n "$uid" ]; then
            magisk --sqlite "REPLACE INTO policies (uid, policy, until, logging, notification) VALUES ($uid, 2, 0, 1, 0);" 2>/dev/null || true
        fi
    done
    log_msg "Locked com.erisaod.deck.os as sole system HOME shell"
fi

# 7. Fix Gargoyle bgN Issue #50 (Google Calendar & Contacts sync permissions)
for pkg in com.google.android.syncadapters.calendar com.google.android.gms; do
    if pm list packages | grep -q "^package:$pkg$"; then
        pm grant "$pkg" android.permission.READ_CALENDAR 2>/dev/null
        pm grant "$pkg" android.permission.WRITE_CALENDAR 2>/dev/null
    fi
done
for pkg in com.google.android.syncadapters.contacts com.google.android.gms; do
    if pm list packages | grep -q "^package:$pkg$"; then
        pm grant "$pkg" android.permission.READ_CONTACTS 2>/dev/null
        pm grant "$pkg" android.permission.WRITE_CONTACTS 2>/dev/null
        pm grant "$pkg" android.permission.GET_ACCOUNTS 2>/dev/null
    fi
done

# 8. Bind-mount nh_files if compartmentalized partition is mounted
(
    while [ ! -d /data/media/0/Android ]; do
        sleep 3
    done
    mkdir -p /data/media/0/nh_files/flipper_loot /data/media/0/nh_files/loot
    if [ -d /data/media/0 ] && mountpoint -q /mnt/nethunter; then
        chown 1023:1023 /mnt/nethunter/nh_files /data/media/0/nh_files 2>/dev/null || true
        chmod 2777 /mnt/nethunter/nh_files /data/media/0/nh_files 2>/dev/null || true
        if ! mountpoint -q /data/media/0/nh_files; then
            mount -o bind /mnt/nethunter/nh_files /data/media/0/nh_files 2>>"$LOGFILE" && log_msg "Bound /mnt/nethunter/nh_files"
        fi
    fi
) &

log_msg "Titan Slim Cyberdeck OS Boot Init Complete"
