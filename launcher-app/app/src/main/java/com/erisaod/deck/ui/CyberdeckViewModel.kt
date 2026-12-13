/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.erisaod.deck.CyberdeckEdition
import com.erisaod.deck.data.AppDiscoveryRepository
import com.erisaod.deck.data.SystemTelemetryManager
import com.erisaod.deck.flipper.FlipperIrBlaster
import com.erisaod.deck.flipper.FlipperManager
import com.erisaod.deck.flipper.FlipperProtoCodec
import com.erisaod.deck.model.AppEntry
import com.erisaod.deck.model.CommandPaletteEntry
import com.erisaod.deck.model.DeckTab
import com.erisaod.deck.model.FlipperDiscoveredDevice
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.HidMacroScript
import com.erisaod.deck.model.IrSignalEntry
import com.erisaod.deck.model.KernelModuleInfo
import com.erisaod.deck.model.KeyboardProfile
import com.erisaod.deck.model.NetHunterState
import com.erisaod.deck.model.NetHunterToolPreset
import com.erisaod.deck.model.OsControlState
import com.erisaod.deck.model.TelemetryState
import com.erisaod.deck.model.UsbGadgetProfile
import com.erisaod.deck.nethunter.HidMacroEngine
import com.erisaod.deck.nethunter.NetHunterManager
import com.erisaod.deck.oscontrol.OsSystemController
import com.erisaod.deck.rfid.UhppoteManager
import com.erisaod.deck.rfid.UhppoteState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets

class CyberdeckViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    val appRepo = AppDiscoveryRepository(ctx)
    private val telemetryMgr = SystemTelemetryManager(ctx)
    private val netHunterMgr = NetHunterManager(appRepo)
    val flipperMgr = FlipperManager(ctx, viewModelScope)
    val uhppoteMgr = UhppoteManager(ctx, viewModelScope, flipperMgr)
    private val osController = OsSystemController()

    val availableTabs: List<DeckTab> = if (CyberdeckEdition.isOsEdition) {
        listOf(DeckTab.DECK, DeckTab.KALI, DeckTab.FLIPPER, DeckTab.RFID, DeckTab.BRIDGE, DeckTab.APPS, DeckTab.OS)
    } else {
        listOf(DeckTab.DECK, DeckTab.KALI, DeckTab.FLIPPER, DeckTab.RFID, DeckTab.BRIDGE, DeckTab.APPS)
    }

    private val _activeTab = MutableStateFlow(DeckTab.DECK)
    val activeTab: StateFlow<DeckTab> = _activeTab.asStateFlow()

    private val _telemetry = MutableStateFlow(TelemetryState())
    val telemetry: StateFlow<TelemetryState> = _telemetry.asStateFlow()

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _netHunter = MutableStateFlow(NetHunterState())
    val netHunter: StateFlow<NetHunterState> = _netHunter.asStateFlow()

    val flipper: StateFlow<FlipperState> = flipperMgr.state
    val uhppote: StateFlow<UhppoteState> = uhppoteMgr.state

    private val _osState = MutableStateFlow(OsControlState())
    val osState: StateFlow<OsControlState> = _osState.asStateFlow()

    private val _irSignals = MutableStateFlow(FlipperIrBlaster.parseIrFile(FlipperIrBlaster.BUILTIN_DEMO_IR_FILE))
    val irSignals: StateFlow<List<IrSignalEntry>> = _irSignals.asStateFlow()

    private val _irSourceName = MutableStateFlow("Universal TV Pack (Built-in)")
    val irSourceName: StateFlow<String> = _irSourceName.asStateFlow()

    private val _selectedMacro = MutableStateFlow(HidMacroEngine.DEFAULT_MACROS.first())
    val selectedMacro: StateFlow<HidMacroScript> = _selectedMacro.asStateFlow()

    private val _macroScriptDraft = MutableStateFlow(HidMacroEngine.DEFAULT_MACROS.first().script)
    val macroScriptDraft: StateFlow<String> = _macroScriptDraft.asStateFlow()

    private val _commandPaletteOpen = MutableStateFlow(false)
    val commandPaletteOpen: StateFlow<Boolean> = _commandPaletteOpen.asStateFlow()

    private val _commandQuery = MutableStateFlow("")
    val commandQuery: StateFlow<String> = _commandQuery.asStateFlow()

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    init {
        refreshApps()
        refreshNetHunter()
        if (CyberdeckEdition.isOsEdition) {
            refreshOsState()
        }
        startTelemetryLoop()
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch {
            while (isActive) {
                val sample = telemetryMgr.sample(appRepo.isDefaultHome())
                _telemetry.value = sample
                delay(4000)
            }
        }
    }

    fun selectTab(tab: DeckTab) {
        if (tab in availableTabs) {
            _activeTab.value = tab
            if (tab == DeckTab.KALI) refreshNetHunter()
            if (tab == DeckTab.OS) refreshOsState()
        }
    }

    fun openCommandPalette(initialQuery: String = "") {
        _commandQuery.value = initialQuery
        _commandPaletteOpen.value = true
    }

    fun closeCommandPalette() {
        _commandPaletteOpen.value = false
        _commandQuery.value = ""
    }

    fun updateCommandQuery(q: String) {
        _commandQuery.value = q
    }

    fun updateAppSearch(q: String) {
        _appSearchQuery.value = q
    }

    fun showBanner(message: String) {
        _toastBanner.value = message
        viewModelScope.launch {
            delay(3600)
            if (_toastBanner.value == message) _toastBanner.value = null
        }
    }

    // --- Apps ---

    fun refreshApps() {
        viewModelScope.launch {
            _apps.value = appRepo.loadLaunchableApps()
        }
    }

    fun launchApp(packageName: String) {
        val ok = appRepo.launchPackage(packageName)
        if (!ok) showBanner("Package not installed: $packageName")
    }

    fun launchSpeedDial(keyChar: Char): Boolean {
        val match = _apps.value.firstOrNull { it.speedDialKey?.equals(keyChar, ignoreCase = true) == true }
            ?: return false
        launchApp(match.packageName)
        return true
    }

    fun openHomeSettings() = appRepo.openHomeSettings()

    // --- Kali NetHunter ---

    fun refreshNetHunter() {
        viewModelScope.launch {
            val prev = _netHunter.value.consoleOutput
            _netHunter.value = netHunterMgr.probeState(prev)
        }
    }

    fun mountKaliChroot() {
        viewModelScope.launch {
            _netHunter.update { it.copy(isBusy = true) }
            val path = _netHunter.value.chrootPath ?: "/data/local/nhsystem/kali-arm64"
            val out = netHunterMgr.mountChroot(path)
            appendKaliConsole("$ mount-chroot -> $out")
            _netHunter.value = netHunterMgr.probeState(_netHunter.value.consoleOutput)
            showBanner("Chroot mount updated")
        }
    }

    fun toggleKexDesktop() {
        viewModelScope.launch {
            val start = !_netHunter.value.kexRunning
            val path = _netHunter.value.chrootPath ?: "/data/local/nhsystem/kali-arm64"
            _netHunter.update { it.copy(isBusy = true) }
            val out = netHunterMgr.toggleKexDesktop(start, path)
            appendKaliConsole("$ deck-gui (${if (start) "start" else "stop"}) -> $out")
            _netHunter.value = netHunterMgr.probeState(_netHunter.value.consoleOutput)
            if (start && _netHunter.value.kexInstalled) {
                appRepo.launchPackage(AppDiscoveryRepository.PKG_KEX)
            }
        }
    }

    fun toggleBluebinder() {
        viewModelScope.launch {
            val start = !_netHunter.value.bluebinderRunning
            val path = _netHunter.value.chrootPath ?: "/data/local/nhsystem/kali-arm64"
            _netHunter.update { it.copy(isBusy = true) }
            val out = netHunterMgr.toggleBluebinder(start, path)
            appendKaliConsole("$ deck-bt -> $out")
            _netHunter.value = netHunterMgr.probeState(_netHunter.value.consoleOutput)
        }
    }

    fun toggleMonitorMode(iface: String, enable: Boolean) {
        viewModelScope.launch {
            val path = _netHunter.value.chrootPath ?: "/data/local/nhsystem/kali-arm64"
            val out = netHunterMgr.toggleMonitorMode(iface, enable, path)
            appendKaliConsole("$ iw $iface ${if (enable) "monitor" else "managed"} -> $out")
            refreshNetHunter()
        }
    }

    fun runToolPreset(preset: NetHunterToolPreset) {
        if (preset.openInTerminal && _netHunter.value.nhtermInstalled) {
            appRepo.launchNetHunterTerminalCommand(preset.kaliCommand)
            showBanner("Launched ${preset.name} in NetHunter Terminal")
        } else {
            runKaliInlineCommand(preset.kaliCommand)
        }
    }

    fun runKaliInlineCommand(command: String) {
        if (command.isBlank()) return
        viewModelScope.launch {
            _netHunter.update { it.copy(isBusy = true) }
            appendKaliConsole("# $command")
            val out = netHunterMgr.runInlineCommand(command, _netHunter.value.chrootPath)
            out.lines().forEach { appendKaliConsole(it) }
            _netHunter.update { it.copy(isBusy = false) }
        }
    }

    private fun appendKaliConsole(line: String) {
        _netHunter.update { st ->
            st.copy(consoleOutput = (st.consoleOutput + line).takeLast(140))
        }
    }

    // --- USB HID Macros ---

    fun selectMacro(macro: HidMacroScript) {
        _selectedMacro.value = macro
        _macroScriptDraft.value = macro.script
    }

    fun updateMacroDraft(text: String) {
        _macroScriptDraft.value = text
    }

    fun runHidMacroOnDevice() {
        viewModelScope.launch {
            val vars = mapOf("TITAN_IP" to _telemetry.value.primaryIp)
            appendKaliConsole("[HID] Executing macro '${_selectedMacro.value.name}' on /dev/hidg0...")
            val res = HidMacroEngine.executeOnHidGadget(_macroScriptDraft.value, vars)
            res.onSuccess { count ->
                appendKaliConsole("[HID] Sent $count keystrokes OK")
                showBanner("Sent $count HID keystrokes")
            }.onFailure { err ->
                appendKaliConsole("[HID ERROR] ${err.message}")
                showBanner(err.message ?: "HID failed")
            }
        }
    }

    fun pushMacroToFlipper(filename: String = "titan_macro.txt") {
        viewModelScope.launch(Dispatchers.IO) {
            val vars = mapOf("TITAN_IP" to _telemetry.value.primaryIp)
            val expanded = HidMacroEngine.expandVariables(_macroScriptDraft.value, vars)
            val remotePath = "/ext/badusb/$filename"
            val ok = flipperMgr.writeFileBytes(remotePath, expanded.toByteArray(StandardCharsets.UTF_8))
            showBanner(if (ok) "Pushed $remotePath to Flipper Zero" else "Connect Flipper RPC first")
        }
    }

    // --- Flipper Zero & Bridge ---

    fun scanFlipperBle() = flipperMgr.startBleScan()
    fun stopFlipperScan() = flipperMgr.stopBleScan()
    fun connectFlipperBle(dev: FlipperDiscoveredDevice) = flipperMgr.connectBle(dev)
    fun connectFlipperUsb(rpcMode: Boolean = true) = flipperMgr.connectUsb(rpcMode)
    fun disconnectFlipper() = flipperMgr.disconnect()
    fun toggleFlipperScreenStream() {
        if (flipper.value.isStreamingScreen) flipperMgr.stopScreenStream() else flipperMgr.startScreenStream()
    }
    fun sendFlipperKey(key: Int, longPress: Boolean = false) = flipperMgr.sendButton(key, longPress)
    fun launchFlipperApp(name: String, args: String = "") = flipperMgr.launchFlipperApp(name, args)
    fun openFlipperFile(path: String) = flipperMgr.openFileOnFlipper(path)
    fun browseFlipperDir(path: String) = flipperMgr.listDirectory(path)
    fun toggleFlipperBridge() = flipperMgr.toggleTcpBridge(!flipper.value.bridgeRunning)

    fun syncFlipperFolderToKali(remoteDir: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sub = remoteDir.substringAfterLast('/').ifBlank { "misc" }
            val dest = "/sdcard/nh_files/flipper_loot/$sub"
            val msg = flipperMgr.syncFolderToLocal(remoteDir, dest)
            appendKaliConsole(msg)
            showBanner(msg)
            refreshNetHunter()
        }
    }

    fun loadIrFileFromFlipper(remotePath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = flipperMgr.readFileBytes(remotePath)
            if (bytes == null) {
                showBanner("Failed to read $remotePath from Flipper")
                return@launch
            }
            val parsed = FlipperIrBlaster.parseIrFile(String(bytes, StandardCharsets.UTF_8))
            if (parsed.isEmpty()) {
                showBanner("No IR signals parsed from $remotePath")
            } else {
                _irSignals.value = parsed
                _irSourceName.value = remotePath
                showBanner("Loaded ${parsed.size} IR signals for Titan Slim IR blaster")
            }
        }
    }

    fun transmitIrOnTitanSlim(entry: IrSignalEntry) {
        val res = FlipperIrBlaster.transmitOnTitanSlim(ctx, entry)
        res.onSuccess { showBanner(it) }
            .onFailure { showBanner(it.message ?: "IR transmit failed") }
    }

    // --- OS Replacement Edition Controls ---

    fun refreshOsState() {
        viewModelScope.launch {
            _osState.value = osController.probeOsState()
        }
    }

    fun switchUsbGadget(profile: UsbGadgetProfile) {
        viewModelScope.launch {
            val out = osController.switchUsbGadgetProfile(profile)
            showBanner(out)
            refreshOsState()
            refreshNetHunter()
        }
    }

    fun toggleKernelModule(mod: KernelModuleInfo) {
        viewModelScope.launch {
            val out = osController.toggleKernelModule(mod, load = !mod.loaded)
            showBanner(out)
            refreshOsState()
        }
    }

    fun setDisplayDpi(dpi: Int) {
        viewModelScope.launch {
            val out = osController.setDisplayDpi(dpi)
            showBanner(out)
            refreshOsState()
        }
    }

    fun setKeyboardProfile(profile: KeyboardProfile) {
        viewModelScope.launch {
            val out = osController.setKeyboardProfile(profile)
            showBanner(out)
            refreshOsState()
        }
    }

    fun toggleRadio(radio: String, enable: Boolean) {
        viewModelScope.launch {
            val out = osController.setRadioState(radio, enable)
            showBanner(out)
            refreshOsState()
        }
    }

    fun enforceSoleHome() {
        viewModelScope.launch {
            val out = osController.enforceCyberdeckAsSoleHome(ctx.packageName)
            showBanner(out)
            refreshOsState()
        }
    }

    fun executePowerAction(target: String) {
        viewModelScope.launch {
            val out = osController.powerAction(target)
            showBanner(out)
        }
    }

    // --- Command Palette Aggregation ---

    fun buildCommandPaletteEntries(query: String): List<CommandPaletteEntry> {
        val q = query.trim().lowercase()
        val entries = mutableListOf<CommandPaletteEntry>()

        // Quick cyberdeck actions
        entries += CommandPaletteEntry("act_nh_term", "NetHunter Terminal", "Launch Kali terminal", "KALI") {
            launchApp(AppDiscoveryRepository.PKG_NHTERM)
        }
        entries += CommandPaletteEntry("act_kex", "Toggle KeX Portrait VNC", "Start/stop 384x640 i3wm desktop", "KALI") {
            toggleKexDesktop()
        }
        entries += CommandPaletteEntry("act_bt", "Toggle Bluebinder (deck-bt)", "Bridge MT6631 BT -> hci0", "KALI") {
            toggleBluebinder()
        }
        entries += CommandPaletteEntry("act_fz_usb", "Connect Flipper Zero (USB-OTG)", "Userspace CDC-ACM RPC", "FLIPPER") {
            selectTab(DeckTab.FLIPPER)
            connectFlipperUsb(true)
        }
        entries += CommandPaletteEntry("act_fz_ble", "Scan Flipper Zero (BLE)", "BLE Serial GATT RPC", "FLIPPER") {
            selectTab(DeckTab.FLIPPER)
            scanFlipperBle()
        }
        entries += CommandPaletteEntry("act_fz_alert", "Ping / Alert Flipper Zero", "Audiovisual find-me alert", "FLIPPER") {
            flipperMgr.playAlert()
        }
        entries += CommandPaletteEntry("act_fz_stream", "Toggle Flipper OLED Stream", "128x64 live mirror + D-pad", "FLIPPER") {
            selectTab(DeckTab.FLIPPER)
            toggleFlipperScreenStream()
        }
        entries += CommandPaletteEntry("act_bridge", "Toggle Kali <-> Flipper TCP Bridge", "127.0.0.1:4242 flipperctl relay", "BRIDGE") {
            toggleFlipperBridge()
        }
        entries += CommandPaletteEntry("act_rfid_scan", "ERIS_RFID: Scan UHPPOTE LAN", "Broadcast UDP/60000 controller discovery", "RFID") {
            selectTab(DeckTab.RFID)
            uhppoteMgr.discoverControllers()
        }
        entries += CommandPaletteEntry("act_rfid_sim", "ERIS_RFID: Toggle Virtual UT0311-L04", "Offline UHPPOTE controller simulator", "RFID") {
            selectTab(DeckTab.RFID)
            uhppoteMgr.toggleSimulatorMode(!uhppote.value.simulatorMode)
        }
        entries += CommandPaletteEntry("act_rfid_open1", "ERIS_RFID: Open Door 1", "Send UHPPOTE remote open door 1", "RFID") {
            selectTab(DeckTab.RFID)
            uhppoteMgr.openDoor(1)
        }
        entries += CommandPaletteEntry("act_rfid_fap", "ERIS_RFID: Launch uhppoted.fap", "Start Flipper 125kHz/Wiegand companion", "RFID") {
            uhppoteMgr.launchUhppotedFapOnFlipper()
        }
        entries += CommandPaletteEntry("act_rfid_deploy", "ERIS_RFID: Deploy uhppoted.fap", "Push bundled .fap to Flipper /ext/apps/GPIO", "RFID") {
            selectTab(DeckTab.RFID)
            uhppoteMgr.deployUhppotedFapToFlipper()
        }
        entries += CommandPaletteEntry("act_rfid_relay", "ERIS_RFID: Toggle UHP1 USB Relay", "Relay Flipper Dual-CDC VCP1 -> UDP/60000", "RFID") {
            selectTab(DeckTab.RFID)
            uhppoteMgr.toggleUhp1Relay(_telemetry.value.primaryIp)
        }

        // NetHunter presets
        NetHunterManager.TOOL_PRESETS.forEach { preset ->
            entries += CommandPaletteEntry("nh_${preset.id}", preset.name, preset.summary, "KALI") {
                selectTab(DeckTab.KALI)
                runToolPreset(preset)
            }
        }

        // Flipper Apps
        listOf("Sub-GHz", "NFC", "125 kHz RFID", "Infrared", "iButton", "Bad USB", "GPIO", "U2F").forEach { app ->
            entries += CommandPaletteEntry("fz_app_$app", "Flipper: $app", "Start $app on Flipper Zero", "FLIPPER") {
                launchFlipperApp(app)
            }
        }

        // OS Edition quick commands
        if (CyberdeckEdition.isOsEdition) {
            UsbGadgetProfile.entries.forEach { prof ->
                entries += CommandPaletteEntry("os_usb_${prof.id}", "USB Mode: ${prof.label}", prof.summary, "OS") {
                    switchUsbGadget(prof)
                }
            }
            entries += CommandPaletteEntry("os_reboot", "Reboot Titan Slim", "System power reboot", "OS") {
                executePowerAction("reboot")
            }
            entries += CommandPaletteEntry("os_bootloader", "Reboot to Bootloader", "Enter fastboot mode", "OS") {
                executePowerAction("bootloader")
            }
        }

        // Installed Android apps
        _apps.value.forEach { app ->
            entries += CommandPaletteEntry("app_${app.packageName}", app.label, app.packageName, "APP") {
                launchApp(app.packageName)
            }
        }

        if (q.isEmpty()) return entries.take(20)
        return entries.filter {
            it.title.lowercase().contains(q) ||
                it.subtitle.lowercase().contains(q) ||
                it.badge.lowercase().contains(q)
        }.take(24)
    }

    fun onNfcTagDetected(uid: ByteArray) {
        uhppoteMgr.onNfcTagScanned(uid)
        showBanner("NFC Tag captured -> ERIS_RFID (${uhppote.value.cardNumberInput})")
    }

    override fun onCleared() {
        super.onCleared()
        uhppoteMgr.cleanup()
        flipperMgr.cleanup()
    }
}
