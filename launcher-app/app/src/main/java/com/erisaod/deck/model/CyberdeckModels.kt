/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.model

import android.graphics.drawable.Drawable

enum class DeckTab(val keyHint: String, val label: String) {
    DECK("1", "DECK"),
    KALI("2", "KALI"),
    FLIPPER("3", "FZ"),
    RFID("4", "RFID"),
    BRIDGE("5", "BRDG"),
    APPS("6", "APPS"),
    OS("7", "OS")
}

data class NetInterfaceInfo(
    val name: String,
    val ipv4: String,
    val isUp: Boolean,
    val isWireless: Boolean = false,
    val isMonitorMode: Boolean = false
)

data class TelemetryState(
    val clockText: String = "00:00",
    val dateText: String = "",
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val memUsedMb: Long = 0,
    val memTotalMb: Long = 0,
    val cpuLoadText: String = "0.00",
    val hasRoot: Boolean = false,
    val magiskVersion: String = "NONE",
    val selinuxMode: String = "Unknown",
    val hasHidGadget: Boolean = false,
    val hasVhciNode: Boolean = false,
    val hasCdcAcmNode: Boolean = false,
    val hasOnboardIr: Boolean = false,
    val interfaces: List<NetInterfaceInfo> = emptyList(),
    val primaryIp: String = "127.0.0.1",
    val isDefaultHome: Boolean = false
)

data class AppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable? = null,
    val category: AppCategory = AppCategory.GENERAL,
    val speedDialKey: Char? = null
)

enum class AppCategory(val label: String) {
    CYBERDECK("TOOLS"),
    SYSTEM("SYSTEM"),
    COMMS("COMMS"),
    GENERAL("APPS")
}

data class NetHunterToolPreset(
    val id: String,
    val name: String,
    val category: String,
    val summary: String,
    val kaliCommand: String,
    val openInTerminal: Boolean = true
)

data class HidMacroScript(
    val id: String,
    val name: String,
    val description: String,
    val script: String
)

data class NetHunterState(
    val chrootPath: String? = null,
    val chrootMounted: Boolean = false,
    val nethunterAppInstalled: Boolean = false,
    val nhtermInstalled: Boolean = false,
    val kexInstalled: Boolean = false,
    val kexRunning: Boolean = false,
    val bluebinderRunning: Boolean = false,
    val hci0Up: Boolean = false,
    val hidDeviceReady: Boolean = false,
    val wirelessIfaces: List<String> = emptyList(),
    val workspaceFiles: List<String> = emptyList(),
    val isBusy: Boolean = false,
    val consoleOutput: List<String> = emptyList()
)

enum class FlipperTransportMode {
    DISCONNECTED,
    CONNECTING,
    BLE_RPC,
    USB_RPC,
    USB_CLI
}

data class FlipperDiscoveredDevice(
    val name: String,
    val address: String,
    val transport: FlipperTransportMode,
    val rssi: Int = 0
)

data class FlipperStorageItem(
    val name: String,
    val fullPath: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L
)

data class FlipperGpioPinState(
    val pinIndex: Int,
    val label: String,
    val isOutput: Boolean = false,
    val high: Boolean = false
)

data class FlipperState(
    val mode: FlipperTransportMode = FlipperTransportMode.DISCONNECTED,
    val deviceName: String = "Not Connected",
    val firmwareVersion: String = "",
    val hardwareModel: String = "",
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val isScanning: Boolean = false,
    val discoveredDevices: List<FlipperDiscoveredDevice> = emptyList(),
    val isStreamingScreen: Boolean = false,
    val screenBitmapBytes: ByteArray? = null,
    val screenOrientation: Int = 0,
    val currentPath: String = "/ext",
    val storageEntries: List<FlipperStorageItem> = emptyList(),
    val sdFreeMb: Long? = null,
    val sdTotalMb: Long? = null,
    val otg5vEnabled: Boolean = false,
    val gpioPins: List<FlipperGpioPinState> = defaultGpioPins(),
    val bridgeRunning: Boolean = false,
    val bridgePort: Int = 4242,
    val bridgeClients: Int = 0,
    val statusLine: String = "Ready — scan BLE or attach Flipper via USB-C OTG",
    val cliLog: List<String> = emptyList()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FlipperState) return false
        return mode == other.mode &&
            deviceName == other.deviceName &&
            firmwareVersion == other.firmwareVersion &&
            hardwareModel == other.hardwareModel &&
            batteryPercent == other.batteryPercent &&
            isCharging == other.isCharging &&
            isScanning == other.isScanning &&
            discoveredDevices == other.discoveredDevices &&
            isStreamingScreen == other.isStreamingScreen &&
            screenBitmapBytes.contentEquals(other.screenBitmapBytes) &&
            screenOrientation == other.screenOrientation &&
            currentPath == other.currentPath &&
            storageEntries == other.storageEntries &&
            sdFreeMb == other.sdFreeMb &&
            sdTotalMb == other.sdTotalMb &&
            otg5vEnabled == other.otg5vEnabled &&
            gpioPins == other.gpioPins &&
            bridgeRunning == other.bridgeRunning &&
            bridgePort == other.bridgePort &&
            bridgeClients == other.bridgeClients &&
            statusLine == other.statusLine &&
            cliLog == other.cliLog
    }

    override fun hashCode(): Int =
        listOf(
            mode, deviceName, firmwareVersion, batteryPercent, isScanning,
            isStreamingScreen, screenBitmapBytes?.contentHashCode(), currentPath,
            storageEntries, otg5vEnabled, gpioPins, bridgeRunning, bridgeClients, statusLine, cliLog
        ).hashCode()
}

fun defaultGpioPins(): List<FlipperGpioPinState> = listOf(
    FlipperGpioPinState(0, "PC0 (Pin 16)"),
    FlipperGpioPinState(1, "PC1 (Pin 15)"),
    FlipperGpioPinState(2, "PC3 (Pin 7)"),
    FlipperGpioPinState(3, "PB2 (Pin 6)"),
    FlipperGpioPinState(4, "PB3 (Pin 5)"),
    FlipperGpioPinState(5, "PA4 (Pin 4)"),
    FlipperGpioPinState(6, "PA6 (Pin 3)"),
    FlipperGpioPinState(7, "PA7 (Pin 2)")
)

data class IrSignalEntry(
    val name: String,
    val type: String,
    val protocol: String = "",
    val address: String = "",
    val command: String = "",
    val frequencyHz: Int = 38000,
    val rawPatternUs: IntArray = intArrayOf()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IrSignalEntry) return false
        return name == other.name && type == other.type && protocol == other.protocol &&
            address == other.address && command == other.command &&
            frequencyHz == other.frequencyHz && rawPatternUs.contentEquals(other.rawPatternUs)
    }

    override fun hashCode(): Int =
        listOf(name, type, protocol, address, command, frequencyHz, rawPatternUs.contentHashCode()).hashCode()
}

data class KernelModuleInfo(
    val name: String,
    val fileName: String,
    val description: String,
    val loaded: Boolean = false,
    val availableOnDisk: Boolean = false
)

enum class UsbGadgetProfile(val id: String, val label: String, val summary: String) {
    ADB("adb", "ADB", "Standard Android Debug Bridge"),
    HID_ADB("hid_adb", "HID + ADB", "USB Keyboard/Mouse Macro + ADB"),
    HID_ONLY("hid", "HID ONLY", "USB Keyboard + Mouse Gadget"),
    MASS_STORAGE("mass_storage", "USB ISO", "Bootable Mass Storage LUN0"),
    RNDIS("rndis_adb", "RNDIS ETH", "USB Ethernet Gadget + ADB"),
    MTP_ADB("mtp_adb", "MTP + ADB", "File Transfer + ADB")
}

enum class KeyboardProfile(val id: String, val label: String, val summary: String) {
    DAILY("daily", "DAILY QWERTY", "Sym=SYM, Fn=Palette, Red=Flipper"),
    TERMINAL("terminal", "LINUX DECK", "Sym=Left Ctrl, Fn=Palette, Red=Esc")
}

data class OsControlState(
    val activeUsbProfile: UsbGadgetProfile = UsbGadgetProfile.ADB,
    val currentDpi: Int = 320,
    val keyboardProfile: KeyboardProfile = KeyboardProfile.DAILY,
    val phantomKillerDisabled: Boolean = false,
    val trebuchetDisabled: Boolean = false,
    val wifiEnabled: Boolean = true,
    val bluetoothEnabled: Boolean = false,
    val airplaneMode: Boolean = false,
    val kioskLockEnabled: Boolean = false,
    val kernelModules: List<KernelModuleInfo> = emptyList(),
    val bootLogTail: List<String> = emptyList(),
    val statusBanner: String = "OS Shell Ready"
)

data class CommandPaletteEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val action: () -> Unit
)
