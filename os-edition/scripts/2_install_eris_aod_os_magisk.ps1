# ERIS_AOD -- Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Version 2 Deployment (Path A -- Magisk OS Conversion):
# Converts an existing Gargoyle LineageOS 20 Unihertz Titan Slim into Full Cyberdeck OS!
# Replaces Trebuchet with privileged ErisAodOS Shell, installs fixed keylayouts,
# ConfigFS USB HID, Gargoyle LTE/IMS/BT fixes, flipperctl, and optionally provisions Kali NetHunter!
param(
    [string]$AdbPath = "Z:\Antigravity\dev\platform-tools\adb.exe",
    [switch]$ProvisionKaliChroot
)
$ErrorActionPreference = "Stop"

$Root       = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$OsZip      = Join-Path $Root "dist\ERIS_AOD-OS-REV1.zip"
$NhOrigDir  = "Z:\Antigravity\scratch\titan-nethunter-cyberdeck\downloads"
$ChrootSh   = Join-Path $PSScriptRoot "chroot_eris_aod_setup.sh"

if (-not (Test-Path $OsZip)) {
    throw "CyberdeckOS Magisk module not found at $OsZip. Build first with build-tools/build_all.sh."
}

Write-Host "[1/5] Verifying ADB & Magisk root access on Titan Slim..." -ForegroundColor Cyan
& $AdbPath wait-for-device
$idOut = (& $AdbPath shell "su -c id" | Out-String).Trim()
if ($idOut -notmatch "uid=0") {
    throw "Root shell required! Open Magisk and grant Superuser to Shell (com.android.shell)."
}
Write-Host "      Root OK: $idOut" -ForegroundColor Green

Write-Host "[2/5] Pushing and installing ERIS_AOD-OS-REV1.zip via Magisk CLI..." -ForegroundColor Cyan
& $AdbPath push $OsZip /sdcard/Download/ERIS_AOD-OS-REV1.zip
& $AdbPath shell "su -c 'magisk --install-module /sdcard/Download/ERIS_AOD-OS-REV1.zip && rm -f /sdcard/Download/ERIS_AOD-OS-REV1.zip'"

if ($ProvisionKaliChroot) {
    Write-Host "[3/5] Installing Kali NetHunter Base Module & Prebuilt ARM64 Chroot..." -ForegroundColor Cyan
    $nhBase = Join-Path $NhOrigDir "kali-nethunter-2026.3-nochroot-module.zip"
    $kaliTar = Join-Path $NhOrigDir "kali-cyberdeck-prebuilt.tar.gz"
    if (Test-Path $nhBase) {
        & $AdbPath push $nhBase /sdcard/Download/nh-base.zip
        & $AdbPath shell "su -c 'magisk --install-module /sdcard/Download/nh-base.zip && rm -f /sdcard/Download/nh-base.zip'"
    }
    if (Test-Path $kaliTar) {
        Write-Host "      Pushing kali-cyberdeck-prebuilt.tar.gz (~3.4 GB) to /data/local/nhsystem..." -ForegroundColor Yellow
        & $AdbPath push $kaliTar /sdcard/Download/kali-temp.tar.gz
        & $AdbPath push $ChrootSh /sdcard/Download/chroot_eris_aod_setup.sh
        $unpack = @'
set -e
mkdir -p /data/local/nhsystem /sdcard/nh_files/flipper_loot /sdcard/nh_files/loot
tar -xzpf /sdcard/Download/kali-temp.tar.gz -C /data/local/nhsystem
rm -f /sdcard/Download/kali-temp.tar.gz
ln -sfn /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kalifs
cp -f /sdcard/Download/chroot_eris_aod_setup.sh /data/local/nhsystem/kali-arm64/root/chroot_eris_aod_setup.sh
chmod +x /data/local/nhsystem/kali-arm64/root/chroot_eris_aod_setup.sh
sync
echo "KALI_SLIM_READY"
'@ -replace "`r",""
        $unpack | & $AdbPath shell "su --mount-master"
    }
} else {
    Write-Host "[3/5] Skipping Kali chroot stream (re-run with -ProvisionKaliChroot to deploy full 3.4GB rootfs)." -ForegroundColor DarkGray
}

Write-Host "[4/5] Installing Unexpected Keyboard (if cached in titan-nethunter-cyberdeck)..." -ForegroundColor Cyan
$kbdApk = Join-Path $NhOrigDir "Unexpected-Keyboard-release.apk"
if (Test-Path $kbdApk) {
    & $AdbPath install -r $kbdApk
}

Write-Host "[5/5] Rebooting Titan Slim into Full Cyberdeck OS..." -ForegroundColor Green
& $AdbPath shell "su -c reboot"
Write-Host "Reboot triggered! On boot, ErisAodOS will launch as the sole system shell." -ForegroundColor Green
