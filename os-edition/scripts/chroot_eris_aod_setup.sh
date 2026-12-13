#!/usr/bin/env bash
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
# Kali NetHunter Chroot Provisioning for Unihertz Titan Slim (768x1280 Portrait @ 320 DPI)
# Configures:
#   1. Portrait 384x640 i3wm KeX VNC desktop (exact 2x crisp integer scaling on 768x1280 LCD!)
#   2. Internal MediaTek MT6631 Bluetooth HAL bridge (`deck-bt` via bluebinder + /dev/vhci)
#   3. Shared `flipperctl` CLI wired to Titan Slim Cyberdeck's local TCP bridge (127.0.0.1:4242)
#   4. Cyberdeck tmux config tailored for narrow portrait QWERTY screens
set -euo pipefail

export DEBIAN_FRONTEND=noninteractive
echo 'APT::Sandbox::User "root";' > /etc/apt/apt.conf.d/01-android-nosandbox

echo "[1/4] Installing portrait i3wm VNC, Bluetooth utilities, and Python tools..."
apt-get update -q
apt-get install -y -q \
    python3 tmux screen dbus htop ranger iproute2 iw nmap tcpdump \
    i3-wm i3status dmenu xterm \
    tigervnc-standalone-server tigervnc-common x11-xserver-utils \
    bluetooth bluez bluez-tools

echo "[2/4] Configuring 384x640 Portrait KeX Desktop (2x crisp scaling on Titan Slim 768x1280)..."
mkdir -p /root/.vnc /root/.config/i3
cat << 'EOF' > /root/.vnc/xstartup
#!/bin/sh
unset SESSION_MANAGER
unset DBUS_SESSION_BUS_ADDRESS
xsetroot -solid "#070a0e" 2>/dev/null || true
exec i3
EOF
chmod +x /root/.vnc/xstartup

cat << 'EOF' > /usr/local/bin/deck-gui
#!/bin/sh
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export USER=root
export HOME=/root
vncserver -kill :1 >/dev/null 2>&1 || true
exec vncserver :1 -geometry 384x640 -depth 24 -localhost no -SecurityTypes None --I-KNOW-THIS-IS-INSECURE
EOF
chmod +x /usr/local/bin/deck-gui

echo "[3/4] Installing deck-bt & flipperctl wrapper..."
cat << 'EOF' > /usr/local/bin/deck-bt
#!/bin/sh
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
echo "[*] Bridging Titan Slim MT6631 Bluetooth HAL -> hci0 via bluebinder..."
pkill -x bluebinder 2>/dev/null || true
service dbus start >/dev/null 2>&1 || true
service bluetooth start >/dev/null 2>&1 || true
if [ -x /usr/sbin/bluebinder ]; then
    nohup /usr/sbin/bluebinder >/var/log/bluebinder.log 2>&1 </dev/null &
    sleep 3
    hciconfig -a
else
    echo "WARN: /usr/sbin/bluebinder not installed yet."
fi
EOF
chmod +x /usr/local/bin/deck-bt

if [ -f /system/bin/flipperctl.py ]; then
    cp -f /system/bin/flipperctl.py /usr/local/bin/flipperctl.py
    chmod +x /usr/local/bin/flipperctl.py
    ln -sf /usr/local/bin/flipperctl.py /usr/local/bin/flipperctl
fi

if [ -f /system/bin/uhppote_bridge.py ]; then
    cp -f /system/bin/uhppote_bridge.py /usr/local/bin/uhppote_bridge.py
    chmod +x /usr/local/bin/uhppote_bridge.py
    ln -sf /usr/local/bin/uhppote_bridge.py /usr/local/bin/uhppote-bridge
fi

echo "[4/4] Writing Titan Slim Cyberdeck tmux.conf..."
cat << 'EOF' > /root/.tmux.conf
set -g mouse on
set -g history-limit 50000
set -g base-index 1
setw -g pane-base-index 1
set -g status-bg colour232
set -g status-fg colour46
set -g status-left "[ERIS_AOD // REV 1] "
set -g status-right "#H %H:%M"
EOF

echo "=== TITAN SLIM KALI CHROOT PROVISIONING COMPLETE ==="
