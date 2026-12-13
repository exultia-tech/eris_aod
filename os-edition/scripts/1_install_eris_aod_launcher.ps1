# ERIS_AOD -- Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Version 1 Deployment: Install Homescreen Launcher Edition onto Unihertz Titan Slim (LineageOS 20)
param(
    [string]$AdbPath = "Z:\Antigravity\dev\platform-tools\adb.exe"
)
$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$Apk  = Join-Path $Root "dist\ERIS_AOD-Launcher-REV1.apk"

if (-not (Test-Path $Apk)) {
    throw "APK not found at $Apk. Build first with build-tools/build_all.sh."
}

Write-Host "[1/4] Waiting for Unihertz Titan Slim over ADB..." -ForegroundColor Cyan
& $AdbPath wait-for-device
& $AdbPath devices

Write-Host "[2/4] Installing ERIS_AOD-Launcher-REV1.apk..." -ForegroundColor Cyan
& $AdbPath install -r $Apk

Write-Host "[3/4] Granting BLE, Location, and Notification permissions..." -ForegroundColor Cyan
$pkg = "com.erisaod.deck.launcher"
foreach ($perm in @(
    "android.permission.BLUETOOTH_SCAN",
    "android.permission.BLUETOOTH_CONNECT",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.POST_NOTIFICATIONS"
)) {
    & $AdbPath shell "pm grant $pkg $perm" 2>$null
}

Write-Host "[4/4] Setting Titan Cyberdeck Launcher as default HOME app & launching..." -ForegroundColor Cyan
& $AdbPath shell "cmd role add-role-holder --user 0 android.app.role.HOME $pkg" 2>$null
& $AdbPath shell "am start -a android.intent.action.MAIN -c android.intent.category.HOME -n $pkg/com.erisaod.deck.MainActivity"

Write-Host "`nDONE! Homescreen Launcher Edition is live on your Titan Slim." -ForegroundColor Green
Write-Host "TIP: Press [Fn] for Command Palette, [Red Side Key] for Flipper Zero, or [Alt+<Key>] for Speed-Dial." -ForegroundColor Yellow
