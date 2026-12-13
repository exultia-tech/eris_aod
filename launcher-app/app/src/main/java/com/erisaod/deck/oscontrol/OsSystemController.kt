/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.oscontrol

import com.erisaod.deck.data.RootShell
import com.erisaod.deck.model.KernelModuleInfo
import com.erisaod.deck.model.KeyboardProfile
import com.erisaod.deck.model.OsControlState
import com.erisaod.deck.model.UsbGadgetProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full OS Replacement system & hardware controller for the Unihertz Titan Slim
 * running Gargoyle LineageOS 20 (Android 13, MediaTek MT6771 / kernel 4.14.186).
 */
class OsSystemController {

    companion object {
        const val MODULE_DIR = "/data/adb/modules/eris_aod_os/modules"
        const val KEYLAYOUT_DIR = "/data/adb/modules/eris_aod_os/system/usr/keylayout"

        private val KNOWN_MODULES = listOf(
            Triple("cdc_acm", "cdc-acm.ko", "Flipper Zero USB CDC-ACM (/dev/ttyACM0)"),
            Triple("usbserial", "usbserial.ko", "USB-to-Serial core driver"),
            Triple("cp210x", "cp210x.ko", "CP210x UART bridge (ESP32 / serial)"),
            Triple("ch341", "ch341.ko", "CH340/CH341 USB UART bridge"),
            Triple("ftdi_sio", "ftdi_sio.ko", "FTDI USB serial adapter"),
            Triple("rfkill", "rfkill.ko", "RF switch subsystem"),
            Triple("bluetooth", "bluetooth.ko", "Linux BlueZ stack"),
            Triple("hci_vhci", "hci_vhci.ko", "Virtual HCI (/dev/vhci for bluebinder)"),
            Triple("mac80211", "mac80211.ko", "802.11 softmac wireless stack"),
            Triple("ath9k_htc", "ath9k_htc.ko", "Atheros AR9271 USB Wi-Fi"),
            Triple("rt2800usb", "rt2800usb.ko", "Ralink RT3070/RT5370 USB Wi-Fi"),
            Triple("mt7601u", "mt7601u.ko", "MediaTek MT7601U USB Wi-Fi"),
            Triple("rtl8187", "rtl8187.ko", "Realtek RTL8187 USB Wi-Fi"),
            Triple("can", "can.ko", "SocketCAN automotive bus"),
            Triple("vcan", "vcan.ko", "Virtual CAN interface")
        )
    }

    suspend fun probeOsState(): OsControlState = withContext(Dispatchers.IO) {
        if (!RootShell.isRootAvailable()) {
            return@withContext OsControlState(
                statusBanner = "Root/Magisk required for direct OS hardware control",
                kernelModules = KNOWN_MODULES.map { (n, f, d) -> KernelModuleInfo(n, f, d) }
            )
        }

        val script = """
            echo "USB_CFG=$(getprop sys.usb.config 2>/dev/null)"
            echo "DPI=$(wm density 2>/dev/null | tail -n1 | grep -oE '[0-9]+' | tail -n1)"
            echo "PHANTOM=$(device_config get activity_manager max_phantom_processes 2>/dev/null)"
            echo "TREB=$(pm list packages -d 2>/dev/null | grep -c 'trebuchet' || true)"
            echo "WIFI=$(settings get global wifi_on 2>/dev/null)"
            echo "BT=$(settings get global bluetooth_on 2>/dev/null)"
            echo "AIR=$(settings get global airplane_mode_on 2>/dev/null)"
            echo "KBD=$(getprop persist.eris_aod.keymap 2>/dev/null)"
            echo "LSMOD=$(lsmod 2>/dev/null | awk '{print $1}' | tr '\n' ',')"
            echo "MODFILES=$(ls -1 $MODULE_DIR 2>/dev/null | tr '\n' ',')"
        """.trimIndent()

        val res = RootShell.execRoot(script, 8)
        val kv = res.stdout.lineSequence().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i) to line.substring(i + 1) else null
        }.toMap()

        val usbCfg = kv["USB_CFG"].orEmpty()
        val activeUsb = when {
            usbCfg.contains("hid") && usbCfg.contains("adb") -> UsbGadgetProfile.HID_ADB
            usbCfg.contains("hid") -> UsbGadgetProfile.HID_ONLY
            usbCfg.contains("mass_storage") -> UsbGadgetProfile.MASS_STORAGE
            usbCfg.contains("rndis") -> UsbGadgetProfile.RNDIS
            usbCfg.contains("mtp") -> UsbGadgetProfile.MTP_ADB
            else -> UsbGadgetProfile.ADB
        }

        val loadedSet = kv["LSMOD"].orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        val diskSet = kv["MODFILES"].orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        val modules = KNOWN_MODULES.map { (name, file, desc) ->
            KernelModuleInfo(
                name = name,
                fileName = file,
                description = desc,
                loaded = name in loadedSet || name.replace('_', '-') in loadedSet,
                availableOnDisk = file in diskSet
            )
        }

        val logRes = RootShell.execRoot(
            "tail -n 30 /mnt/nethunter/logs/eris_aod_boot.log /data/local/tmp/eris_aod_boot.log 2>/dev/null | tail -n 25",
            4
        )

        OsControlState(
            activeUsbProfile = activeUsb,
            currentDpi = kv["DPI"]?.toIntOrNull() ?: 320,
            keyboardProfile = if (kv["KBD"] == "terminal") KeyboardProfile.TERMINAL else KeyboardProfile.DAILY,
            phantomKillerDisabled = (kv["PHANTOM"]?.toLongOrNull() ?: 0L) > 1000L,
            trebuchetDisabled = (kv["TREB"]?.toIntOrNull() ?: 0) > 0,
            wifiEnabled = kv["WIFI"] != "0",
            bluetoothEnabled = kv["BT"] == "1",
            airplaneMode = kv["AIR"] == "1",
            kernelModules = modules,
            bootLogTail = logRes.stdout.lines().filter { it.isNotBlank() },
            statusBanner = "USB: ${activeUsb.label} | DPI: ${kv["DPI"]?.ifBlank { "320" } ?: "320"}"
        )
    }

    suspend fun switchUsbGadgetProfile(profile: UsbGadgetProfile): String {
        val cmd = when (profile) {
            UsbGadgetProfile.ADB -> """
                setprop sys.usb.config adb
                echo "Switched USB gadget -> ADB"
            """
            UsbGadgetProfile.HID_ADB -> """
                G="/config/usb_gadget/g1"
                C="${'$'}G/configs/b.1"
                UDC=$(getprop sys.usb.controller)
                echo "" > "${'$'}G/UDC" 2>/dev/null || true
                rm -f "${'$'}C"/f* "${'$'}C"/hid* "${'$'}C"/mass_storage* "${'$'}C"/rndis* "${'$'}C"/mtp* 2>/dev/null || true
                ln -sf "${'$'}G/functions/hid.gs0" "${'$'}C/f1"
                ln -sf "${'$'}G/functions/hid.gs1" "${'$'}C/f2"
                ln -sf "${'$'}G/functions/ffs.adb" "${'$'}C/f3"
                echo "${'$'}UDC" > "${'$'}G/UDC"
                chmod 666 /dev/hidg0 /dev/hidg1 2>/dev/null || true
                setprop sys.usb.config hid,adb
                echo "Switched USB gadget -> HID Keyboard/Mouse + ADB"
            """
            UsbGadgetProfile.HID_ONLY -> """
                G="/config/usb_gadget/g1"
                C="${'$'}G/configs/b.1"
                UDC=$(getprop sys.usb.controller)
                echo "" > "${'$'}G/UDC" 2>/dev/null || true
                rm -f "${'$'}C"/f* "${'$'}C"/hid* "${'$'}C"/mass_storage* "${'$'}C"/rndis* "${'$'}C"/mtp* 2>/dev/null || true
                ln -sf "${'$'}G/functions/hid.gs0" "${'$'}C/f1"
                ln -sf "${'$'}G/functions/hid.gs1" "${'$'}C/f2"
                echo "${'$'}UDC" > "${'$'}G/UDC"
                chmod 666 /dev/hidg0 /dev/hidg1 2>/dev/null || true
                setprop sys.usb.config hid
                echo "Switched USB gadget -> Stealth HID Only"
            """
            UsbGadgetProfile.MASS_STORAGE -> """
                setprop sys.usb.config mass_storage,adb
                echo "Switched USB gadget -> Mass Storage + ADB"
            """
            UsbGadgetProfile.RNDIS -> """
                setprop sys.usb.config rndis,adb
                echo "Switched USB gadget -> RNDIS USB Ethernet + ADB"
            """
            UsbGadgetProfile.MTP_ADB -> """
                setprop sys.usb.config mtp,adb
                echo "Switched USB gadget -> MTP + ADB"
            """
        }.trimIndent()
        return RootShell.execRoot(cmd, 10).combined.ifBlank { "Applied ${profile.label}" }
    }

    suspend fun toggleKernelModule(mod: KernelModuleInfo, load: Boolean): String {
        val cmd = if (load) {
            "insmod '$MODULE_DIR/${mod.fileName}' && echo 'Loaded ${mod.fileName}'"
        } else {
            "rmmod '${mod.name}' && echo 'Unloaded ${mod.name}'"
        }
        return RootShell.execRoot(cmd, 8).combined.ifBlank { "${if (load) "Loaded" else "Unloaded"} ${mod.name}" }
    }

    suspend fun setDisplayDpi(dpi: Int): String {
        val safeDpi = dpi.coerceIn(240, 440)
        val res = RootShell.execRoot("wm density $safeDpi && settings put system display_density_forced $safeDpi && echo 'DPI set to $safeDpi'", 5)
        return res.combined.ifBlank { "DPI -> $safeDpi" }
    }

    suspend fun setKeyboardProfile(profile: KeyboardProfile): String {
        val script = if (profile == KeyboardProfile.TERMINAL) {
            """
                setprop persist.eris_aod.keymap terminal
                if [ -f "$KEYLAYOUT_DIR/aw9523-key.kl.terminal" ]; then
                    cp -f "$KEYLAYOUT_DIR/aw9523-key.kl.terminal" "$KEYLAYOUT_DIR/aw9523-key.kl"
                    cp -f "$KEYLAYOUT_DIR/mtk-kpd.kl.terminal" "$KEYLAYOUT_DIR/mtk-kpd.kl"
                    echo "Linux Deck keymap armed (Sym=Ctrl, Red=Esc). Reboot to apply kernel input binding."
                else
                    echo "Keymap prop set to terminal (install CyberdeckOS Magisk module for systemless .kl swap)."
                fi
            """.trimIndent()
        } else {
            """
                setprop persist.eris_aod.keymap daily
                if [ -f "$KEYLAYOUT_DIR/aw9523-key.kl.daily" ]; then
                    cp -f "$KEYLAYOUT_DIR/aw9523-key.kl.daily" "$KEYLAYOUT_DIR/aw9523-key.kl"
                    cp -f "$KEYLAYOUT_DIR/mtk-kpd.kl.daily" "$KEYLAYOUT_DIR/mtk-kpd.kl"
                    echo "Daily QWERTY keymap armed (Sym=SYM, Red=PROG_GREEN). Reboot to apply."
                else
                    echo "Keymap prop set to daily."
                fi
            """.trimIndent()
        }
        return RootShell.execRoot(script, 8).combined
    }

    suspend fun setRadioState(radio: String, enabled: Boolean): String {
        val cmd = when (radio) {
            "wifi" -> "svc wifi ${if (enabled) "enable" else "disable"}"
            "bt" -> "svc bluetooth ${if (enabled) "enable" else "disable"}"
            "data" -> "svc data ${if (enabled) "enable" else "disable"}"
            "nfc" -> "svc nfc ${if (enabled) "enable" else "disable"}"
            "airplane" -> "cmd connectivity airplane-mode ${if (enabled) "enable" else "disable"}"
            else -> return "Unknown radio: $radio"
        }
        val res = RootShell.execRoot(cmd, 6)
        return res.combined.ifBlank { "$radio -> ${if (enabled) "ON" else "OFF"}" }
    }

    suspend fun enforceCyberdeckAsSoleHome(packageName: String): String {
        val cmd = """
            cmd role add-role-holder --user 0 android.app.role.HOME $packageName 2>/dev/null || true
            pm disable-user --user 0 com.android.launcher3 2>/dev/null || true
            pm disable-user --user 0 org.lineageos.trebuchet 2>/dev/null || true
            device_config set_sync_disabled_for_tests persistent 2>/dev/null || true
            device_config put activity_manager max_phantom_processes 2147483647 2>/dev/null || true
            settings put global settings_enable_monitor_phantom_procs false 2>/dev/null || true
            echo "CyberdeckOS set as sole system HOME & Phantom Process Killer disabled"
        """.trimIndent()
        return RootShell.execRoot(cmd, 10).combined
    }

    suspend fun powerAction(target: String): String {
        val cmd = when (target) {
            "reboot" -> "svc power reboot"
            "recovery" -> "svc power reboot recovery"
            "bootloader" -> "svc power reboot bootloader"
            "fastbootd" -> "svc power reboot fastboot"
            "soft_reboot" -> "setprop ctl.restart zygote"
            "shutdown" -> "svc power shutdown"
            else -> return "Unknown power action: $target"
        }
        return RootShell.execRoot(cmd, 5).combined.ifBlank { "Executed $target" }
    }
}
