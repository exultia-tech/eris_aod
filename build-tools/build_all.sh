#!/usr/bin/env bash
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Master Reproducible Build Script for Unihertz Titan Slim Cyberdeck (Both Editions)
# Builds:
#   1. dist/ERIS_AOD-Launcher-REV1.apk   (Version 1: Homescreen Launcher Edition)
#   2. dist/ERIS_AOD-OS-Shell-REV1.apk    (Version 2: Privileged Full OS Shell APK)
#   3. dist/ERIS_AOD-OS-REV1.zip          (Version 2: Complete Magisk OS-Conversion Package)
# Runs all JVM unit tests (FlipperProtoCodecTest, HidMacroEngineTest, FlipperIrBlasterTest, UhppoteProtocolTest)
# and Python unit/syntax tests (test_flipperctl.py, uhppote_bridge.py).
set -euo pipefail

export JAVA_HOME="$HOME/toolchains/jdk17"
export ANDROID_HOME="$HOME/toolchains/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$HOME/toolchains/gradle-home"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

PROJ="/mnt/z/Antigravity/scratch/ERIS_AOD"
DIST="$PROJ/dist"
BUILD_DIR="$HOME/builds/ERIS_AOD/launcher-app"
mkdir -p "$BUILD_DIR" "$DIST" "$GRADLE_USER_HOME"

echo "[1/4] Syncing launcher-app to native WSL ext4 build workspace..."
rm -rf "$BUILD_DIR/app/src" "$BUILD_DIR/gradle"
cp -a "$PROJ/launcher-app"/. "$BUILD_DIR/"
sed -i 's/\r$//' "$BUILD_DIR/gradlew"
chmod +x "$BUILD_DIR/gradlew"
printf "sdk.dir=%s\n" "$ANDROID_HOME" > "$BUILD_DIR/local.properties"

echo "[2/4] Running JVM unit tests & compiling BOTH Android flavors..."
cd "$BUILD_DIR"
./gradlew --no-daemon \
    testLauncherDebugUnitTest \
    testCyberdeckOsDebugUnitTest \
    assembleLauncherRelease \
    assembleCyberdeckOsRelease

cp -f "$BUILD_DIR/app/build/outputs/apk/launcher/release/app-launcher-release.apk" \
      "$DIST/ERIS_AOD-Launcher-REV1.apk"
cp -f "$BUILD_DIR/app/build/outputs/apk/cyberdeckOs/release/app-cyberdeckOs-release.apk" \
      "$DIST/ERIS_AOD-OS-Shell-REV1.apk"

echo "[3/4] Running Python Flipper & ERIS_RFID bridge tests..."
python3 -W error "$PROJ/flipper-bridge/test_flipperctl.py"
python3 -m py_compile "$PROJ/flipper-bridge/uhppote_bridge.py"

echo "[4/4] Packaging Version 2 Full OS Replacement Magisk ZIP..."
STAGE="$HOME/builds/ERIS_AOD/magisk-os-stage"
rm -rf "$STAGE"
cp -a "$PROJ/os-edition/magisk-os-module" "$STAGE"
mkdir -p "$STAGE/system/priv-app/ErisAodOS"
cp -f "$DIST/ERIS_AOD-OS-Shell-REV1.apk" \
      "$STAGE/system/priv-app/ErisAodOS/ErisAodOS.apk"
cp -f "$DIST/ERIS_AOD-OS-Shell-REV1.apk" \
      "$PROJ/os-edition/device-overlay/prebuilt/ErisAodOS/ErisAodOS.apk"
cp -f "$PROJ/flipper-bridge/flipperctl.py" "$STAGE/system/bin/flipperctl.py"
cp -f "$PROJ/flipper-bridge/uhppote_bridge.py" "$STAGE/system/bin/uhppote_bridge.py"

# Enforce Unix LF line endings on all shell, prop, rc, xml, py, and kl files
find "$STAGE" -type f \( -name "*.sh" -o -name "*.prop" -o -name "*.rc" -o -name "*.kl*" -o -name "*.xml" -o -name "*.py" \) -exec sed -i 's/\r$//' {} +
rm -f "$DIST/ERIS_AOD-OS-REV1.zip"
(cd "$STAGE" && zip -r9 "$DIST/ERIS_AOD-OS-REV1.zip" .)

echo "=== BUILD COMPLETE ==="
ls -lh "$DIST"
