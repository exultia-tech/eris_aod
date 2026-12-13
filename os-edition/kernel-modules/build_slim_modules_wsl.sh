#!/usr/bin/env bash
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Build Kali NetHunter + Flipper Zero USB Serial (.ko) Loadable Kernel Modules for Unihertz Titan Slim
# Target: Unihertz Titan Slim (`titan_slim_20220812` / MT6771)
# Kernel: Linux 4.14.186-gd5b54dace-dirty (Android Clang 11.0.1 r383902 + aarch64-linux-android-4.9)
#
# Adds:
#   - Flipper Zero & UART USB Serial: cdc-acm.ko, usbserial.ko, cp210x.ko, ch341.ko, ftdi_sio.ko
#   - NetHunter Bluetooth Arsenal:    rfkill.ko, ecdh_generic.ko, bluetooth.ko, hci_vhci.ko
#   - NetHunter External Wi-Fi:       mac80211.ko, ath9k_htc.ko, rt2800usb.ko, mt7601u.ko, rtl8187.ko
#   - Automotive CAN Bus:             can.ko, can-dev.ko, can-raw.ko, can-bcm.ko, can-gw.ko, vcan.ko
set -euo pipefail

PROJ="/mnt/z/Antigravity/scratch/ERIS_AOD"
STOCK_CONFIG="$PROJ/os-edition/kernel-modules/stock_config_slim"
MOD_OUT="$PROJ/os-edition/magisk-os-module/modules"
BUILD_ROOT="$HOME/builds/titan-slim-kernel-mods"
mkdir -p "$BUILD_ROOT" "$MOD_OUT"
cd "$BUILD_ROOT"

if [ ! -f "$STOCK_CONFIG" ]; then
    python3 "$PROJ/os-edition/kernel-modules/extract_slim_boot_info.py" \
        /mnt/z/Antigravity/scratch/titan-slim-upgrade/ready-to-flash/boot.img
fi

echo "[1/5] Fetching MediaTek MT6771 4.14.186 kernel source & Android Clang r383902..."
# Provide your Titan Slim 4.14.186 kernel repo via TITAN_SLIM_KERNEL_REPO if overriding default
KERNEL_REPO="${TITAN_SLIM_KERNEL_REPO:-https://github.com/rumplestilzken/android_kernel_unihertz_titan_slim.git}"
if [ ! -d "$BUILD_ROOT/kernel" ]; then
    git clone --depth=1 "$KERNEL_REPO" "$BUILD_ROOT/kernel"
fi

if [ ! -d "$BUILD_ROOT/gcc64/bin" ]; then
    git clone --depth=1 -b android11-release \
        https://android.googlesource.com/platform/prebuilts/gcc/linux-x86/aarch64/aarch64-linux-android-4.9 \
        "$BUILD_ROOT/gcc64"
fi

if [ ! -d "$BUILD_ROOT/clang-r383902/bin" ]; then
    mkdir -p "$BUILD_ROOT/clang-r383902"
    curl -fSL "https://android.googlesource.com/platform/prebuilts/clang/host/linux-x86/+archive/refs/heads/android11-release/clang-r383902.tar.gz" \
        | tar -xz -C "$BUILD_ROOT/clang-r383902"
fi

echo "[2/5] Seeding Titan Slim stock .config + Flipper USB Serial & NetHunter module fragment..."
cd "$BUILD_ROOT/kernel"
mkdir -p out
tr -d '\r' < "$STOCK_CONFIG" > out/.config

cat << 'EOF' >> out/.config
# === Flipper Zero USB-OTG Serial + UART Bridges ===
CONFIG_USB_ACM=m
CONFIG_USB_SERIAL=m
CONFIG_USB_SERIAL_GENERIC=y
CONFIG_USB_SERIAL_CP210X=m
CONFIG_USB_SERIAL_CH341=m
CONFIG_USB_SERIAL_FTDI_SIO=m

# === Kali NetHunter Loadable Module Stack ===
CONFIG_RFKILL=m
CONFIG_BT=m
CONFIG_BT_BREDR=y
CONFIG_BT_RFCOMM=y
CONFIG_BT_RFCOMM_TTY=y
CONFIG_BT_BNEP=y
CONFIG_BT_HIDP=y
CONFIG_BT_HS=y
CONFIG_BT_LE=y
CONFIG_BT_HCIVHCI=m
CONFIG_MAC80211=m
CONFIG_MAC80211_MESH=y
CONFIG_CAN=m
CONFIG_CAN_RAW=m
CONFIG_CAN_BCM=m
CONFIG_CAN_VCAN=m
CONFIG_WLAN_VENDOR_ATH=y
CONFIG_ATH_COMMON=m
CONFIG_ATH9K_HW=m
CONFIG_ATH9K_COMMON=m
CONFIG_ATH9K_HTC=m
CONFIG_WLAN_VENDOR_RALINK=y
CONFIG_RT2X00=m
CONFIG_RT2800USB=m
CONFIG_WLAN_VENDOR_MEDIATEK=y
CONFIG_MT7601U=m
CONFIG_WLAN_VENDOR_REALTEK=y
CONFIG_RTL8187=m
EOF

export ARCH=arm64
export SUBARCH=arm64
export PATH="$BUILD_ROOT/clang-r383902/bin:$BUILD_ROOT/gcc64/bin:$PATH"

MAKE_ARGS=(
    O=out
    ARCH=arm64
    CC=clang
    CLANG_TRIPLE=aarch64-linux-gnu-
    CROSS_COMPILE=aarch64-linux-android-
    LOCALVERSION="-gd5b54dace-dirty"
)

echo "[3/5] Preparing kernel tree & Module.symvers..."
touch .scmversion
make "${MAKE_ARGS[@]}" olddefconfig
make "${MAKE_ARGS[@]}" modules_prepare
if [ -f "$PROJ/os-edition/kernel-modules/Module.symvers.slim" ]; then
    cp -f "$PROJ/os-edition/kernel-modules/Module.symvers.slim" out/Module.symvers
else
    make "${MAKE_ARGS[@]}" -j"$(nproc)" vmlinux
fi

echo "[4/5] Building .ko modules..."
make "${MAKE_ARGS[@]}" -j"$(nproc)" modules
rm -rf out/nh_staging
make "${MAKE_ARGS[@]}" INSTALL_MOD_PATH=nh_staging INSTALL_MOD_STRIP=1 modules_install

echo "[5/5] Copying .ko modules into os-edition/magisk-os-module/modules/..."
find out/nh_staging -name "*.ko" -exec cp -v {} "$MOD_OUT/" \;
echo "DONE! Re-run build-tools/package_os_module.sh to bundle the compiled .ko modules into ERIS_AOD-OS-REV1.zip."
