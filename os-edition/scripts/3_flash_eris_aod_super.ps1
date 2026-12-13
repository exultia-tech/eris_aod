# ERIS_AOD -- Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Version 2 Deployment (Path B -- Standalone Flashable Super Image):
# Flashes `dist\ERIS_AOD-super-REV1.img` (built by `os-edition/system-image-builder/build_eris_aod_super.sh`)
# plus disabled vbmeta & Magisk-patched boot.img directly to the Unihertz Titan Slim via fastboot!
param(
    [string]$FastbootPath = "Z:\Antigravity\dev\platform-tools\fastboot.exe",
    [switch]$WipeUserdata
)
$ErrorActionPreference = "Stop"

$Root      = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$SuperImg  = Join-Path $Root "dist\ERIS_AOD-super-REV1.img"
$SlimReady = "Z:\Antigravity\scratch\titan-slim-upgrade\ready-to-flash"

foreach ($f in @($SuperImg, "$SlimReady\vbmeta.img", "$SlimReady\vbmeta_system.img", "$SlimReady\vbmeta_vendor.img", "$SlimReady\magisk-boot.img")) {
    if (-not (Test-Path $f)) {
        throw "Missing flashable image: $f"
    }
}

Write-Host "[1/4] Checking fastboot device connection..." -ForegroundColor Cyan
& $FastbootPath devices

Write-Host "[2/4] Flashing disabled vbmeta partitions..." -ForegroundColor Cyan
& $FastbootPath --disable-verity --disable-verification flash vbmeta "$SlimReady\vbmeta.img"
& $FastbootPath --disable-verity --disable-verification flash vbmeta_system "$SlimReady\vbmeta_system.img"
& $FastbootPath --disable-verity --disable-verification flash vbmeta_vendor "$SlimReady\vbmeta_vendor.img"

Write-Host "[3/4] Flashing standalone ERIS_AOD-super-REV1.img & Magisk boot.img..." -ForegroundColor Cyan
& $FastbootPath flash super $SuperImg
& $FastbootPath flash boot "$SlimReady\magisk-boot.img"

if ($WipeUserdata) {
    Write-Host "      Formatting userdata as requested (-WipeUserdata)..." -ForegroundColor Yellow
    & $FastbootPath -w
}

Write-Host "[4/4] Rebooting into standalone Titan Slim Cyberdeck OS..." -ForegroundColor Green
& $FastbootPath reboot
