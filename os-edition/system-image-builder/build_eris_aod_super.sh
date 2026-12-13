#!/usr/bin/env bash
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Offline Full OS Replacement Builder for Unihertz Titan Slim (Gargoyle LineageOS 20)
#
# Injects ErisAodOS directly into `gargoyle_slim_bgN.img` (removing Trebuchet,
# baking ErisAodOS.apk into /system/priv-app, privapp-permissions, fixed Titan Slim
# keylayouts, init.eris_aod.rc, rumplestilzken_firstboot.sh, and flipperctl.py),
# then repacks a standalone flashable `ERIS_AOD-super-REV1.img` with mksuper.py!
#
# Run inside WSL Ubuntu 24.04 as root:
#   wsl -d Ubuntu-24.04 -u root -- bash /mnt/z/Antigravity/scratch/ERIS_AOD/os-edition/system-image-builder/build_eris_aod_super.sh
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
    echo "ERROR: Must run as root to loop-mount ext4 system.img (use: wsl -d Ubuntu-24.04 -u root -- bash $0)"
    exit 1
fi

PROJ="/mnt/z/Antigravity/scratch/ERIS_AOD"
SLIM_UPGRADE="/mnt/z/Antigravity/scratch/titan-slim-upgrade"
MKSUPER_DIR="$SLIM_UPGRADE/mksuper"
OS_APK="$PROJ/dist/ERIS_AOD-OS-Shell-REV1.apk"
MAGISK_SRC="$PROJ/os-edition/magisk-os-module"
INIT_RC="$PROJ/os-edition/device-overlay/init/init.eris_aod.rc"
OUT_IMG="$PROJ/dist/ERIS_AOD-super-REV1.img"

WORK="$HOME/cyberdeck-super-build"
MNT="$WORK/sys_mnt"

for req in "$OS_APK" "$MKSUPER_DIR/mksuper.py" "$MKSUPER_DIR/gargoyle_slim_bgN.img.xz"; do
    if [ ! -f "$req" ]; then
        echo "ERROR: Missing required input: $req"
        exit 1
    fi
done

echo "[1/6] Preparing workspace in $WORK (ext4 on D:)..."
umount "$MNT" 2>/dev/null || true
rm -rf "$WORK"
mkdir -p "$WORK" "$MNT" "$PROJ/dist"

echo "[2/6] Decompressing Gargoyle LineageOS 20 Titan Slim base image (gargoyle_slim_bgN.img.xz)..."
xz -dc "$MKSUPER_DIR/gargoyle_slim_bgN.img.xz" > "$WORK/system.img"

# Unshare shared_blocks (if ext4 dedup enabled) and add 128 MB headroom for CyberdeckOS + tools
echo "[3/6] Expanding ext4 system.img for read-write injection..."
e2fsck -fy "$WORK/system.img" || true
resize2fs -f "$WORK/system.img" 3200M || true
e2fsck -E unshare_blocks -fy "$WORK/system.img" || true
resize2fs -f "$WORK/system.img" 3200M

echo "[4/6] Mounting system.img and converting Gargoyle LineageOS 20 -> Titan Slim Cyberdeck OS..."
mount -o loop,rw "$WORK/system.img" "$MNT"
trap 'umount "$MNT" 2>/dev/null || true' EXIT

SYSROOT="$MNT"
[ -d "$MNT/system/priv-app" ] && SYSROOT="$MNT/system"

# Remove stock LineageOS Trebuchet launcher completely
rm -rf "$SYSROOT/system_ext/priv-app/TrebuchetQuickstep" \
       "$SYSROOT/priv-app/TrebuchetQuickstep" \
       "$SYSROOT/priv-app/Launcher3QuickStep" \
       "$SYSROOT/product/priv-app/TrebuchetQuickstep"

# Bake ErisAodOS privileged system shell
mkdir -p "$SYSROOT/priv-app/ErisAodOS"
cp -f "$OS_APK" "$SYSROOT/priv-app/ErisAodOS/ErisAodOS.apk"
chmod 0755 "$SYSROOT/priv-app/ErisAodOS"
chmod 0644 "$SYSROOT/priv-app/ErisAodOS/ErisAodOS.apk"

# Bake privapp-permissions, init.eris_aod.rc, firstboot fixes, keylayouts, and flipperctl
mkdir -p "$SYSROOT/etc/permissions" "$SYSROOT/etc/init" "$SYSROOT/bin" "$SYSROOT/usr/keylayout"
cp -f "$MAGISK_SRC/system/etc/permissions/privapp-permissions-com.erisaod.deck.os.xml" \
      "$SYSROOT/etc/permissions/privapp-permissions-com.erisaod.deck.os.xml"
cp -f "$INIT_RC" "$SYSROOT/etc/init/init.eris_aod.rc"
cp -f "$MAGISK_SRC/system/etc/init/rumplestilzken_firstboot.rc" "$SYSROOT/etc/init/rumplestilzken_firstboot.rc"
cp -f "$MAGISK_SRC/system/bin/rumplestilzken_firstboot.sh" "$SYSROOT/bin/rumplestilzken_firstboot.sh"
cp -f "$PROJ/flipper-bridge/flipperctl.py" "$SYSROOT/bin/flipperctl.py"
cp -f "$PROJ/flipper-bridge/uhppote_bridge.py" "$SYSROOT/bin/uhppote_bridge.py"
cp -f "$MAGISK_SRC/system/usr/keylayout/aw9523-key.kl" "$SYSROOT/usr/keylayout/aw9523-key.kl"
cp -f "$MAGISK_SRC/system/usr/keylayout/mtk-kpd.kl" "$SYSROOT/usr/keylayout/mtk-kpd.kl"

chmod 0644 "$SYSROOT/etc/permissions/privapp-permissions-com.erisaod.deck.os.xml" \
           "$SYSROOT/etc/init/init.eris_aod.rc" \
           "$SYSROOT/etc/init/rumplestilzken_firstboot.rc" \
           "$SYSROOT/usr/keylayout/aw9523-key.kl" \
           "$SYSROOT/usr/keylayout/mtk-kpd.kl"
chmod 0755 "$SYSROOT/bin/rumplestilzken_firstboot.sh" "$SYSROOT/bin/flipperctl.py" "$SYSROOT/bin/uhppote_bridge.py"

# Strip CRLF in shell/rc/kl/py files
sed -i 's/\r$//' \
    "$SYSROOT/etc/init/init.eris_aod.rc" \
    "$SYSROOT/etc/init/rumplestilzken_firstboot.rc" \
    "$SYSROOT/bin/rumplestilzken_firstboot.sh" \
    "$SYSROOT/bin/flipperctl.py" \
    "$SYSROOT/bin/uhppote_bridge.py" \
    "$SYSROOT/usr/keylayout/aw9523-key.kl" \
    "$SYSROOT/usr/keylayout/mtk-kpd.kl"

sync
umount "$MNT"
trap - EXIT

echo "[5/6] Shrinking system.img to minimum size for Titan Slim dynamic super partition..."
e2fsck -fy "$WORK/system.img" || true
resize2fs -M "$WORK/system.img"

echo "[6/6] Repacking dynamic ERIS_AOD-super-REV1.img with mksuper..."
cp -a "$MKSUPER_DIR" "$WORK/mksuper"
mv -f "$WORK/system.img" "$WORK/mksuper/gargoyle_slim_bgN.img"
rm -f "$WORK/mksuper/gargoyle_slim_bgN.img.xz"
cd "$WORK/mksuper"
python3 mksuper.py -no-product
mv -f super/super.new.img "$OUT_IMG"
rm -rf "$WORK"

ls -lh "$OUT_IMG"
echo "SUCCESS: Flashable Full Cyberdeck OS super image built at $OUT_IMG"
