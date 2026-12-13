/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.nethunter

import com.erisaod.deck.data.AppDiscoveryRepository
import com.erisaod.deck.data.RootShell
import com.erisaod.deck.model.NetHunterState
import com.erisaod.deck.model.NetHunterToolPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NetHunterManager(private val apps: AppDiscoveryRepository) {

    companion object {
        val CHROOT_CANDIDATES = listOf(
            "/data/local/nhsystem/kali-arm64",
            "/mnt/nethunter/nhsystem/kali-arm64",
            "/data/local/nhsystem/kalifs"
        )

        val TOOL_PRESETS: List<NetHunterToolPreset> = listOf(
            NetHunterToolPreset(
                id = "kali_shell",
                name = "Kali tmux Shell",
                category = "SHELL",
                summary = "Interactive Kali chroot tmux session",
                kaliCommand = "tmux new-session -A -s deck",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "net_diag",
                name = "Network Interfaces",
                category = "NET",
                summary = "Show all interfaces, routes, and Wi-Fi state",
                kaliCommand = "ip -br a && echo '--- ROUTES ---' && ip route && (iw dev 2>/dev/null || true)",
                openInTerminal = false
            ),
            NetHunterToolPreset(
                id = "local_nmap",
                name = "LAN Host Discovery",
                category = "NET",
                summary = "Ping sweep on local subnet via nmap",
                kaliCommand = "SUBNET=\$(ip -o -4 addr show wlan0 2>/dev/null | awk '{print \$4}'); echo \"Scanning \$SUBNET\"; nmap -sn \"\${SUBNET:-192.168.1.0/24}\"",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "tcpdump_live",
                name = "Packet Capture (tcpdump)",
                category = "NET",
                summary = "Live capture on wlan0 saved to /sdcard/nh_files/loot/",
                kaliCommand = "mkdir -p /sdcard/nh_files/loot && tcpdump -i wlan0 -w /sdcard/nh_files/loot/cap_\$(date +%H%M%S).pcap -v",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "bt_scan",
                name = "Bluetooth HCI Scan",
                category = "BT",
                summary = "Inspect bridged hci0 adapter & nearby BT devices",
                kaliCommand = "hciconfig -a && hcitool scan",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "flipper_cli_bridge",
                name = "flipperctl (Bridge)",
                category = "FLIPPER",
                summary = "Query connected Flipper Zero via Cyberdeck TCP bridge",
                kaliCommand = "python3 /usr/local/bin/flipperctl.py --tcp 127.0.0.1:4242 info",
                openInTerminal = false
            ),
            NetHunterToolPreset(
                id = "uhppote_sim_cli",
                name = "ERIS_RFID Simulator",
                category = "RFID",
                summary = "Run headless UT0311-L04 virtual controller on UDP/60000",
                kaliCommand = "python3 /usr/local/bin/uhppote-bridge --standalone-sim --port-udp 60000",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "htop_sys",
                name = "System Monitor (htop)",
                category = "SYS",
                summary = "Live CPU, memory, and process viewer",
                kaliCommand = "htop || top",
                openInTerminal = true
            ),
            NetHunterToolPreset(
                id = "usb_devices",
                name = "USB OTG Devices",
                category = "HW",
                summary = "List attached USB-OTG peripherals (Flipper, Wi-Fi, UART)",
                kaliCommand = "lsusb 2>/dev/null || cat /sys/kernel/debug/usb/devices 2>/dev/null | grep -E 'Vendor|Product|Manufacturer'",
                openInTerminal = false
            )
        )
    }

    suspend fun probeState(previousConsole: List<String> = emptyList()): NetHunterState =
        withContext(Dispatchers.IO) {
            val hasNh = apps.isPackageInstalled(AppDiscoveryRepository.PKG_NETHUNTER)
            val hasTerm = apps.isPackageInstalled(AppDiscoveryRepository.PKG_NHTERM)
            val hasKex = apps.isPackageInstalled(AppDiscoveryRepository.PKG_KEX)
            val rooted = RootShell.isRootAvailable()

            if (!rooted) {
                return@withContext NetHunterState(
                    nethunterAppInstalled = hasNh,
                    nhtermInstalled = hasTerm,
                    kexInstalled = hasKex,
                    consoleOutput = previousConsole
                )
            }

            val probeScript = """
                CHROOT=""
                for p in /data/local/nhsystem/kali-arm64 /mnt/nethunter/nhsystem/kali-arm64 /data/local/nhsystem/kalifs; do
                    if [ -d "${'$'}p/bin" ]; then CHROOT="${'$'}p"; break; fi
                done
                echo "CHROOT=${'$'}CHROOT"
                if [ -n "${'$'}CHROOT" ] && mountpoint -q "${'$'}CHROOT/proc" 2>/dev/null; then
                    echo "MOUNTED=1"
                else
                    echo "MOUNTED=0"
                fi
                (pidof Xtigervnc >/dev/null 2>&1 || ss -tln 2>/dev/null | grep -q ':5901') && echo "KEX=1" || echo "KEX=0"
                pidof bluebinder >/dev/null 2>&1 && echo "BLUEBINDER=1" || echo "BLUEBINDER=0"
                [ -c /dev/hidg0 ] && echo "HID=1" || echo "HID=0"
                echo "WIFI=$(ls /sys/class/net 2>/dev/null | grep -E '^wl' | tr '\n' ',')"
                echo "LOOT=$(ls -1 /mnt/nethunter/loot /sdcard/nh_files/loot /sdcard/nh_files/flipper_loot 2>/dev/null | head -n 25 | tr '\n' '|')"
            """.trimIndent()

            val res = RootShell.execRootGlobalNs(probeScript, timeoutSeconds = 8)
            val kv = res.stdout.lineSequence()
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
                }
                .toMap()

            val chroot = kv["CHROOT"]?.ifBlank { null }
            val wifiList = kv["WIFI"].orEmpty().split(',').filter { it.isNotBlank() }
            val lootList = kv["LOOT"].orEmpty().split('|').filter { it.isNotBlank() }

            NetHunterState(
                chrootPath = chroot,
                chrootMounted = kv["MOUNTED"] == "1",
                nethunterAppInstalled = hasNh,
                nhtermInstalled = hasTerm,
                kexInstalled = hasKex,
                kexRunning = kv["KEX"] == "1",
                bluebinderRunning = kv["BLUEBINDER"] == "1",
                hci0Up = kv["BLUEBINDER"] == "1",
                hidDeviceReady = kv["HID"] == "1",
                wirelessIfaces = wifiList,
                workspaceFiles = lootList,
                consoleOutput = previousConsole
            )
        }

    suspend fun mountChroot(chrootPath: String): String {
        val cmd = """
            if command -v bootkali_init >/dev/null 2>&1; then
                bootkali_init
            else
                mkdir -p "$chrootPath/dev" "$chrootPath/dev/pts" "$chrootPath/proc" "$chrootPath/sys" "$chrootPath/sdcard"
                mountpoint -q "$chrootPath/proc" || mount -t proc proc "$chrootPath/proc"
                mountpoint -q "$chrootPath/sys" || mount -t sysfs sysfs "$chrootPath/sys"
                mountpoint -q "$chrootPath/dev" || mount -o bind /dev "$chrootPath/dev"
                mountpoint -q "$chrootPath/dev/pts" || mount -t devpts devpts "$chrootPath/dev/pts"
                mountpoint -q "$chrootPath/sdcard" || mount -o bind /sdcard "$chrootPath/sdcard"
            fi
            echo "Kali chroot mounted at $chrootPath"
        """.trimIndent()
        val res = RootShell.execRootGlobalNs(cmd, timeoutSeconds = 20)
        return res.combined.ifBlank { if (res.isSuccess) "Chroot mount OK" else "Chroot mount failed (${res.exitCode})" }
    }

    suspend fun toggleKexDesktop(start: Boolean, chrootPath: String): String {
        // Portrait 384x640 (2x crisp scaling on Titan Slim's 768x1280 display)
        val kaliCmd = if (start) {
            """
                if [ -x /usr/local/bin/deck-gui ]; then
                    /usr/local/bin/deck-gui
                else
                    vncserver -kill :1 >/dev/null 2>&1 || true
                    vncserver :1 -geometry 384x640 -depth 24 -localhost no -SecurityTypes None --I-KNOW-THIS-IS-INSECURE
                fi
                echo "KeX VNC active on :1 (port 5901, 384x640 portrait)"
            """.trimIndent()
        } else {
            "vncserver -kill :1 >/dev/null 2>&1 || pkill -f Xtigervnc || true; echo 'KeX VNC stopped'"
        }
        val res = RootShell.execKali(kaliCmd, chrootPath, timeoutSeconds = 20)
        return res.combined.ifBlank { if (start) "Started KeX :1" else "Stopped KeX :1" }
    }

    suspend fun toggleBluebinder(start: Boolean, chrootPath: String): String {
        if (start) {
            RootShell.execRoot("svc bluetooth disable 2>/dev/null || true", 5)
            val res = RootShell.execKali(
                "if [ -x /usr/local/bin/deck-bt ]; then /usr/local/bin/deck-bt; else pkill -x bluebinder 2>/dev/null || true; service dbus start 2>/dev/null || true; service bluetooth start 2>/dev/null || true; nohup /usr/sbin/bluebinder >/var/log/bluebinder.log 2>&1 </dev/null & sleep 2; hciconfig -a; fi",
                chrootPath,
                timeoutSeconds = 20
            )
            return res.combined.ifBlank { "bluebinder started (Android BT disabled while hci0 active)" }
        } else {
            val res = RootShell.execKali("pkill -x bluebinder 2>/dev/null || true; echo 'bluebinder stopped'", chrootPath, 10)
            RootShell.execRoot("svc bluetooth enable 2>/dev/null || true", 5)
            return res.combined.ifBlank { "bluebinder stopped, Android BT re-enabled" }
        }
    }

    suspend fun toggleMonitorMode(iface: String, enable: Boolean, chrootPath: String): String {
        val cmd = if (enable) {
            "ip link set $iface down && iw dev $iface set type monitor && ip link set $iface up && iw dev $iface info"
        } else {
            "ip link set $iface down && iw dev $iface set type managed && ip link set $iface up && iw dev $iface info"
        }
        val res = RootShell.execKali(cmd, chrootPath, timeoutSeconds = 15)
        return res.combined.ifBlank { "Updated $iface mode" }
    }

    suspend fun runInlineCommand(command: String, chrootPath: String?): String {
        val res = if (chrootPath != null) {
            RootShell.execKali(command, chrootPath, timeoutSeconds = 30)
        } else if (RootShell.isRootAvailable()) {
            RootShell.execRoot(command, timeoutSeconds = 20)
        } else {
            RootShell.exec(command, timeoutSeconds = 15)
        }
        return RootShell.stripAnsi(res.combined.ifBlank { "[exit ${res.exitCode}]" })
    }
}
