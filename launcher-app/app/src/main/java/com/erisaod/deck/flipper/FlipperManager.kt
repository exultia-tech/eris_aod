/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import android.content.Context
import android.util.Base64
import com.erisaod.deck.data.RootShell
import com.erisaod.deck.model.FlipperDiscoveredDevice
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.FlipperStorageItem
import com.erisaod.deck.model.FlipperTransportMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class FlipperManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(FlipperState())
    val state: StateFlow<FlipperState> = _state.asStateFlow()

    private val frameDecoder = FlipperProtoCodec.StreamFrameDecoder()
    private val nextCmdId = AtomicInteger(1)
    private val pendingRpc = ConcurrentHashMap<Int, PendingRpcCollector>()

    private class PendingRpcCollector {
        val frames = mutableListOf<FlipperProtoCodec.DecodedMain>()
        val done = CompletableDeferred<List<FlipperProtoCodec.DecodedMain>>()
    }

    private val bleTransport = FlipperBleTransport(
        context = context,
        scope = scope,
        onBytesReceived = { bytes -> onIncomingRpcBytes(bytes) },
        onStateChanged = { connected, name, status ->
            _state.update {
                it.copy(
                    mode = if (connected) FlipperTransportMode.BLE_RPC else FlipperTransportMode.DISCONNECTED,
                    deviceName = name,
                    statusLine = status,
                    isStreamingScreen = if (!connected) false else it.isStreamingScreen
                )
            }
            if (connected) {
                frameDecoder.reset()
                scope.launch(Dispatchers.IO) { bootstrapSessionInfo() }
            }
        }
    )

    private val usbTransport = FlipperUsbTransport(
        context = context,
        scope = scope,
        onRpcBytes = { bytes -> onIncomingRpcBytes(bytes) },
        onCliText = { text -> appendCli(text) },
        onStateChanged = { connected, rpcMode, name, status ->
            val mode = when {
                !connected -> FlipperTransportMode.DISCONNECTED
                rpcMode -> FlipperTransportMode.USB_RPC
                else -> FlipperTransportMode.USB_CLI
            }
            _state.update {
                it.copy(
                    mode = mode,
                    deviceName = name,
                    statusLine = status,
                    isStreamingScreen = if (!connected || !rpcMode) false else it.isStreamingScreen
                )
            }
            if (connected && rpcMode) {
                frameDecoder.reset()
                scope.launch(Dispatchers.IO) { bootstrapSessionInfo() }
            }
        }
    )

    private val tcpBridge = FlipperTcpBridgeServer(
        scope = scope,
        handler = { req -> handleBridgeRequest(req) },
        onClientCountChanged = { count ->
            _state.update { it.copy(bridgeClients = count) }
        }
    )

    // --- Scanning & Connection ---

    fun startBleScan() {
        _state.update { it.copy(isScanning = true, discoveredDevices = emptyList(), statusLine = "Scanning BLE for Flipper Zero...") }
        val res = bleTransport.startScan { dev ->
            _state.update { st ->
                val list = st.discoveredDevices.filterNot { it.address == dev.address } + dev
                st.copy(discoveredDevices = list.sortedByDescending { it.rssi })
            }
        }
        if (res.isFailure) {
            _state.update {
                it.copy(isScanning = false, statusLine = "BLE scan error: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun stopBleScan() {
        bleTransport.stopScan()
        _state.update { it.copy(isScanning = false) }
    }

    fun connectBle(device: FlipperDiscoveredDevice) {
        usbTransport.disconnect()
        _state.update { it.copy(mode = FlipperTransportMode.CONNECTING, isScanning = false) }
        bleTransport.connect(device.address)
    }

    fun connectUsb(rpcMode: Boolean = true) {
        bleTransport.disconnect()
        _state.update { it.copy(mode = FlipperTransportMode.CONNECTING, isScanning = false) }
        usbTransport.connectAttached(startRpc = rpcMode)
    }

    fun disconnect() {
        stopScreenStream()
        bleTransport.disconnect()
        usbTransport.disconnect()
        frameDecoder.reset()
        pendingRpc.clear()
        _state.update {
            it.copy(
                mode = FlipperTransportMode.DISCONNECTED,
                deviceName = "Not Connected",
                isStreamingScreen = false,
                statusLine = "Disconnected"
            )
        }
    }

    // --- Protobuf RPC Execution ---

    private fun isRpcReady(): Boolean {
        val m = _state.value.mode
        return m == FlipperTransportMode.BLE_RPC || m == FlipperTransportMode.USB_RPC
    }

    private fun sendRpcRaw(bytes: ByteArray): Boolean = when (_state.value.mode) {
        FlipperTransportMode.BLE_RPC -> bleTransport.send(bytes)
        FlipperTransportMode.USB_RPC -> usbTransport.writeRaw(bytes)
        else -> false
    }

    private suspend fun sendRpcAwait(cmdId: Int, framedBytes: ByteArray, timeoutMs: Long = 5000): List<FlipperProtoCodec.DecodedMain> {
        if (!isRpcReady()) return emptyList()
        val collector = PendingRpcCollector()
        pendingRpc[cmdId] = collector
        if (!sendRpcRaw(framedBytes)) {
            pendingRpc.remove(cmdId)
            return emptyList()
        }
        return withTimeoutOrNull(timeoutMs) { collector.done.await() }.orEmpty().also {
            pendingRpc.remove(cmdId)
        }
    }

    private fun onIncomingRpcBytes(chunk: ByteArray) {
        val frames = frameDecoder.feed(chunk)
        for (raw in frames) {
            val decoded = FlipperProtoCodec.decodeMain(raw)
            // Unsolicited GUI ScreenFrame pushes have commandId == 0
            if (decoded.contentField == FlipperProtoCodec.MAIN_GUI_SCREEN_FRAME) {
                val sf = FlipperProtoCodec.decodeScreenFrame(decoded.contentBytes)
                if (sf.data.size >= 1024) {
                    _state.update {
                        it.copy(
                            screenBitmapBytes = sf.data,
                            screenOrientation = sf.orientation,
                            isStreamingScreen = true
                        )
                    }
                }
                continue
            }
            val collector = pendingRpc[decoded.commandId]
            if (collector != null) {
                collector.frames += decoded
                if (!decoded.hasNext) {
                    pendingRpc.remove(decoded.commandId)
                    collector.done.complete(collector.frames.toList())
                }
            }
        }
    }

    private suspend fun bootstrapSessionInfo() {
        val infoMap = fetchDeviceInfo()
        val powerMap = fetchPowerInfo()
        val storage = fetchStorageInfo("/ext")
        val otg = fetchOtgMode()

        val name = infoMap["hardware_name"]?.ifBlank { null } ?: _state.value.deviceName
        val fw = infoMap["firmware_version"] ?: infoMap["firmware_origin_fork"] ?: ""
        val hw = infoMap["hardware_model"] ?: "Flipper Zero"
        val batt = powerMap["battery_charge"]?.toIntOrNull()
        val charging = powerMap["battery_state"]?.contains("charg", ignoreCase = true) == true

        _state.update {
            it.copy(
                deviceName = name,
                firmwareVersion = fw,
                hardwareModel = hw,
                batteryPercent = batt,
                isCharging = charging,
                sdTotalMb = storage?.first?.let { b -> b / (1024 * 1024) },
                sdFreeMb = storage?.second?.let { b -> b / (1024 * 1024) },
                otg5vEnabled = otg,
                statusLine = "Synced $name ($fw)"
            )
        }
        listDirectory("/ext")
    }

    suspend fun fetchDeviceInfo(): Map<String, String> {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildDeviceInfo(id), 4000)
        return res.filter { it.contentField == FlipperProtoCodec.MAIN_SYSTEM_DEVICE_INFO_RESP }
            .associate { FlipperProtoCodec.decodeKeyValue(it.contentBytes) }
    }

    suspend fun fetchPowerInfo(): Map<String, String> {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildPowerInfo(id), 4000)
        return res.filter { it.contentField == FlipperProtoCodec.MAIN_SYSTEM_POWER_INFO_RESP }
            .associate { FlipperProtoCodec.decodeKeyValue(it.contentBytes) }
    }

    suspend fun fetchStorageInfo(path: String = "/ext"): Pair<Long, Long>? {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildStorageInfo(id, path), 4000)
        val frame = res.firstOrNull { it.contentField == FlipperProtoCodec.MAIN_STORAGE_INFO_RESP } ?: return null
        return FlipperProtoCodec.decodeStorageInfo(frame.contentBytes)
    }

    suspend fun ping(): Boolean {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildPing(id), 3000)
        val ok = res.any { it.contentField == FlipperProtoCodec.MAIN_SYSTEM_PING_RESP && it.commandStatus == 0 }
        appendCli(if (ok) "[RPC] PONG OK" else "[RPC] PING FAILED")
        return ok
    }

    fun playAlert() {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            sendRpcAwait(id, FlipperProtoCodec.buildPlayAlert(id), 3000)
            appendCli("[RPC] Audiovisual alert sent")
        }
    }

    fun syncDateTime() {
        scope.launch(Dispatchers.IO) {
            val cal = Calendar.getInstance()
            val dow = cal.get(Calendar.DAY_OF_WEEK) // Sun=1..Sat=7 -> Flipper Mon=1..Sun=7
            val flipperWeekday = if (dow == Calendar.SUNDAY) 7 else dow - 1
            val id = nextCmdId.getAndIncrement()
            sendRpcAwait(
                id,
                FlipperProtoCodec.buildSetDateTime(
                    cmdId = id,
                    hour = cal.get(Calendar.HOUR_OF_DAY),
                    minute = cal.get(Calendar.MINUTE),
                    second = cal.get(Calendar.SECOND),
                    day = cal.get(Calendar.DAY_OF_MONTH),
                    month = cal.get(Calendar.MONTH) + 1,
                    year = cal.get(Calendar.YEAR),
                    weekday = flipperWeekday
                ),
                3000
            )
            appendCli("[RPC] Clock synced from Titan Slim")
        }
    }

    fun unlockDesktop() {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            sendRpcAwait(id, FlipperProtoCodec.buildUnlockDesktop(id), 3000)
            appendCli("[RPC] Desktop unlock requested")
        }
    }

    fun rebootFlipper(mode: Int = FlipperProtoCodec.REBOOT_OS) {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            sendRpcRaw(FlipperProtoCodec.buildReboot(id, mode))
            appendCli("[RPC] Reboot command sent (mode=$mode)")
        }
    }

    // --- Live 128x64 Screen Stream & Virtual Remote ---

    fun startScreenStream() {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            val res = sendRpcAwait(id, FlipperProtoCodec.buildStartScreenStream(id), 3000)
            if (res.any { it.commandStatus == 0 }) {
                _state.update { it.copy(isStreamingScreen = true, statusLine = "Streaming 128x64 OLED (6x crisp scale)") }
            }
        }
    }

    fun stopScreenStream() {
        if (!_state.value.isStreamingScreen) return
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            sendRpcRaw(FlipperProtoCodec.buildStopScreenStream(id))
        }
        _state.update { it.copy(isStreamingScreen = false) }
    }

    fun sendButton(key: Int, longPress: Boolean = false) {
        scope.launch(Dispatchers.IO) {
            val id1 = nextCmdId.getAndIncrement()
            sendRpcRaw(FlipperProtoCodec.buildSendInput(id1, key, FlipperProtoCodec.INPUT_PRESS))
            val id2 = nextCmdId.getAndIncrement()
            sendRpcRaw(
                FlipperProtoCodec.buildSendInput(
                    id2,
                    key,
                    if (longPress) FlipperProtoCodec.INPUT_LONG else FlipperProtoCodec.INPUT_SHORT
                )
            )
            val id3 = nextCmdId.getAndIncrement()
            sendRpcRaw(FlipperProtoCodec.buildSendInput(id3, key, FlipperProtoCodec.INPUT_RELEASE))
        }
    }

    // --- Flipper App Launcher & File Emulation ---

    fun launchFlipperApp(appName: String, filePath: String = "") {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            val res = sendRpcAwait(id, FlipperProtoCodec.buildAppStart(id, appName, filePath), 4000)
            val status = res.firstOrNull()?.commandStatus ?: -1
            appendCli("[APP] Start '$appName' ${filePath.ifBlank { "" }} -> status=$status")
            _state.update { it.copy(statusLine = if (status == 0) "Started $appName" else "App start status=$status") }
        }
    }

    fun openFileOnFlipper(path: String) {
        val ext = path.substringAfterLast('.', "").lowercase()
        val appName = when (ext) {
            "sub" -> "Sub-GHz"
            "nfc" -> "NFC"
            "rfid" -> "125 kHz RFID"
            "ir" -> "Infrared"
            "ibtn" -> "iButton"
            "txt" -> "Bad USB"
            "fap" -> path
            else -> null
        }
        if (appName != null) {
            launchFlipperApp(appName, if (ext == "fap") "" else path)
        } else {
            appendCli("[STORAGE] Unsupported direct launch extension: .$ext")
        }
    }

    fun exitCurrentApp() {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            sendRpcAwait(id, FlipperProtoCodec.buildAppExit(id), 3000)
            appendCli("[APP] Exit current app requested")
        }
    }

    // --- SD Card Storage Browser & Transfer ---

    fun listDirectory(path: String) {
        scope.launch(Dispatchers.IO) {
            val entries = listDirectorySync(path)
            _state.update {
                it.copy(
                    currentPath = path,
                    storageEntries = entries,
                    statusLine = "$path (${entries.size} items)"
                )
            }
        }
    }

    suspend fun listDirectorySync(path: String): List<FlipperStorageItem> {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildStorageList(id, path), 6000)
        val items = mutableListOf<FlipperStorageItem>()
        for (frame in res) {
            if (frame.contentField == FlipperProtoCodec.MAIN_STORAGE_LIST_RESP) {
                for (f in FlipperProtoCodec.decodeStorageList(frame.contentBytes)) {
                    if (f.name.isBlank()) continue
                    val full = if (path.endsWith("/")) "$path${f.name}" else "$path/${f.name}"
                    items += FlipperStorageItem(f.name, full, f.isDir, f.size)
                }
            }
        }
        return items.sortedWith(compareByDescending<FlipperStorageItem> { it.isDir }.thenBy { it.name.lowercase() })
    }

    suspend fun readFileBytes(remotePath: String): ByteArray? {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildStorageRead(id, remotePath), 12000)
        if (res.isEmpty() || res.any { it.commandStatus != 0 }) return null
        val out = ByteArrayOutputStream()
        for (frame in res) {
            if (frame.contentField == FlipperProtoCodec.MAIN_STORAGE_READ_RESP) {
                FlipperProtoCodec.decodeStorageRead(frame.contentBytes)?.data?.let { out.write(it) }
            }
        }
        return out.toByteArray()
    }

    suspend fun writeFileBytes(remotePath: String, data: ByteArray): Boolean {
        if (!isRpcReady()) return false
        val id = nextCmdId.getAndIncrement()
        val chunkSize = 512
        val total = data.size
        val collector = PendingRpcCollector()
        pendingRpc[id] = collector

        var offset = 0
        do {
            val end = minOf(offset + chunkSize, total)
            val slice = if (total == 0) ByteArray(0) else data.copyOfRange(offset, end)
            val hasNext = end < total
            val framed = FlipperProtoCodec.buildStorageWriteChunk(id, remotePath, slice, hasNext)
            if (!sendRpcRaw(framed)) {
                pendingRpc.remove(id)
                return false
            }
            offset = end
        } while (offset < total)

        val res = withTimeoutOrNull(8000) { collector.done.await() }.orEmpty()
        pendingRpc.remove(id)
        val ok = res.any { it.commandStatus == 0 }
        appendCli("[STORAGE] Write $remotePath (${data.size}B) -> ${if (ok) "OK" else "FAIL"}")
        return ok
    }

    suspend fun syncFolderToLocal(remoteDir: String, localDir: String): String {
        val entries = listDirectorySync(remoteDir).filter { !it.isDir }
        if (entries.isEmpty()) return "No files found in $remoteDir"
        val outDir = File(localDir)
        if (!outDir.exists()) outDir.mkdirs()
        var pulled = 0
        for (item in entries.take(30)) {
            val bytes = readFileBytes(item.fullPath) ?: continue
            val dest = File(outDir, item.name)
            runCatching {
                dest.writeBytes(bytes)
                pulled++
            }.onFailure {
                // Fallback via root if writing into /sdcard/nh_files/
                val tmp = File(context.cacheDir, item.name)
                tmp.writeBytes(bytes)
                RootShell.execRoot("mkdir -p '$localDir' && cp '${tmp.absolutePath}' '$localDir/${item.name}'", 5)
                tmp.delete()
                pulled++
            }
        }
        val msg = "Synced $pulled/${entries.size} files from $remoteDir -> $localDir"
        appendCli("[BRIDGE] $msg")
        return msg
    }

    // --- GPIO Controls ---

    suspend fun fetchOtgMode(): Boolean {
        val id = nextCmdId.getAndIncrement()
        val res = sendRpcAwait(id, FlipperProtoCodec.buildGpioGetOtgMode(id), 3000)
        val frame = res.firstOrNull { it.contentField == FlipperProtoCodec.MAIN_GPIO_GET_OTG_MODE_RESP } ?: return false
        return FlipperProtoCodec.decodeGpioOtgMode(frame.contentBytes)
    }

    fun setOtg5v(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            val id = nextCmdId.getAndIncrement()
            val res = sendRpcAwait(id, FlipperProtoCodec.buildGpioSetOtgMode(id, enabled), 3000)
            if (res.any { it.commandStatus == 0 }) {
                _state.update { it.copy(otg5vEnabled = enabled, statusLine = "5V OTG GPIO ${if (enabled) "ON" else "OFF"}") }
            }
        }
    }

    fun toggleGpioPin(pinIndex: Int, high: Boolean) {
        scope.launch(Dispatchers.IO) {
            val idMode = nextCmdId.getAndIncrement()
            sendRpcAwait(idMode, FlipperProtoCodec.buildGpioSetPinMode(idMode, pinIndex, isInput = false), 2000)
            val idWrite = nextCmdId.getAndIncrement()
            val res = sendRpcAwait(idWrite, FlipperProtoCodec.buildGpioWritePin(idWrite, pinIndex, high), 2000)
            if (res.any { it.commandStatus == 0 }) {
                _state.update { st ->
                    st.copy(gpioPins = st.gpioPins.map { p ->
                        if (p.pinIndex == pinIndex) p.copy(isOutput = true, high = high) else p
                    })
                }
            }
        }
    }

    fun readGpioPin(pinIndex: Int) {
        scope.launch(Dispatchers.IO) {
            val idMode = nextCmdId.getAndIncrement()
            sendRpcAwait(idMode, FlipperProtoCodec.buildGpioSetPinMode(idMode, pinIndex, isInput = true), 2000)
            val idRead = nextCmdId.getAndIncrement()
            val res = sendRpcAwait(idRead, FlipperProtoCodec.buildGpioReadPin(idRead, pinIndex), 2000)
            val valFrame = res.firstOrNull { it.contentField == FlipperProtoCodec.MAIN_GPIO_READ_PIN_RESP }
            if (valFrame != null) {
                val level = FlipperProtoCodec.decodeGpioReadPin(valFrame.contentBytes) != 0
                _state.update { st ->
                    st.copy(gpioPins = st.gpioPins.map { p ->
                        if (p.pinIndex == pinIndex) p.copy(isOutput = false, high = level) else p
                    })
                }
            }
        }
    }

    // --- Raw CLI Mode (USB CLI) ---

    fun sendCliLine(command: String) {
        if (_state.value.mode == FlipperTransportMode.USB_CLI) {
            appendCli("> $command")
            usbTransport.sendCliCommand(command)
        } else {
            appendCli("[INFO] Connect in USB CLI mode to send raw CLI text (currently ${_state.value.mode})")
        }
    }

    // --- Localhost TCP Bridge for Kali NetHunter `flipperctl.py` ---

    fun toggleTcpBridge(enable: Boolean, port: Int = 4242) {
        if (enable) {
            val res = tcpBridge.start(port)
            res.onSuccess { p ->
                _state.update { it.copy(bridgeRunning = true, bridgePort = p, statusLine = "Kali bridge listening on 127.0.0.1:$p") }
                appendCli("[BRIDGE] TCP bridge UP at 127.0.0.1:$p")
            }.onFailure { err ->
                appendCli("[BRIDGE] Failed to start: ${err.message}")
            }
        } else {
            tcpBridge.stop()
            _state.update { it.copy(bridgeRunning = false, bridgeClients = 0) }
            appendCli("[BRIDGE] TCP bridge stopped")
        }
    }

    private suspend fun handleBridgeRequest(req: JSONObject): JSONObject {
        val cmd = req.optString("cmd", "").lowercase()
        if (cmd == "status") {
            val st = _state.value
            return FlipperTcpBridgeServer.okJson(
                JSONObject()
                    .put("mode", st.mode.name)
                    .put("device", st.deviceName)
                    .put("firmware", st.firmwareVersion)
                    .put("battery", st.batteryPercent ?: -1)
                    .put("otg5v", st.otg5vEnabled)
            )
        }
        if (!isRpcReady()) {
            return JSONObject().put("ok", false).put("error", "Flipper Zero not connected in RPC mode")
        }
        return when (cmd) {
            "ping" -> FlipperTcpBridgeServer.okJson(JSONObject().put("pong", ping()))
            "info" -> FlipperTcpBridgeServer.okJson(JSONObject(fetchDeviceInfo()))
            "power" -> FlipperTcpBridgeServer.okJson(JSONObject(fetchPowerInfo()))
            "alert" -> {
                playAlert()
                FlipperTcpBridgeServer.okJson("alert_sent")
            }
            "ls" -> {
                val path = req.optString("path", "/ext")
                val items = listDirectorySync(path).map {
                    JSONObject().put("name", it.name).put("path", it.fullPath).put("dir", it.isDir).put("size", it.sizeBytes)
                }
                FlipperTcpBridgeServer.okJson(FlipperTcpBridgeServer.listToJsonArray(items))
            }
            "read" -> {
                val path = req.optString("path", "")
                val bytes = readFileBytes(path)
                    ?: return JSONObject().put("ok", false).put("error", "Failed to read $path")
                FlipperTcpBridgeServer.okJson(
                    JSONObject()
                        .put("path", path)
                        .put("size", bytes.size)
                        .put("b64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                )
            }
            "write" -> {
                val path = req.optString("path", "")
                val b64 = req.optString("b64", "")
                val text = req.optString("text", "")
                val payload = if (b64.isNotEmpty()) Base64.decode(b64, Base64.DEFAULT) else text.toByteArray(StandardCharsets.UTF_8)
                val ok = writeFileBytes(path, payload)
                JSONObject().put("ok", ok).put("path", path).put("bytes", payload.size)
            }
            "app_start" -> {
                val app = req.optString("app", "")
                val args = req.optString("args", "")
                launchFlipperApp(app, args)
                FlipperTcpBridgeServer.okJson("started:$app")
            }
            "open" -> {
                val path = req.optString("path", "")
                openFileOnFlipper(path)
                FlipperTcpBridgeServer.okJson("opened:$path")
            }
            "button" -> {
                val keyName = req.optString("key", "ok").lowercase()
                val key = when (keyName) {
                    "up" -> FlipperProtoCodec.KEY_UP
                    "down" -> FlipperProtoCodec.KEY_DOWN
                    "left" -> FlipperProtoCodec.KEY_LEFT
                    "right" -> FlipperProtoCodec.KEY_RIGHT
                    "back" -> FlipperProtoCodec.KEY_BACK
                    else -> FlipperProtoCodec.KEY_OK
                }
                sendButton(key, req.optBoolean("long", false))
                FlipperTcpBridgeServer.okJson("sent:$keyName")
            }
            "otg" -> {
                val enable = req.optBoolean("on", false)
                setOtg5v(enable)
                FlipperTcpBridgeServer.okJson("otg:$enable")
            }
            "gpio_write" -> {
                toggleGpioPin(req.optInt("pin", 0), req.optBoolean("high", false))
                FlipperTcpBridgeServer.okJson("gpio_written")
            }
            else -> JSONObject().put("ok", false).put("error", "Unknown command: $cmd")
        }
    }

    private fun appendCli(line: String) {
        val parts = line.replace("\r\n", "\n").replace("\r", "\n").split("\n").filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        _state.update { st ->
            st.copy(cliLog = (st.cliLog + parts).takeLast(120))
        }
    }

    fun cleanup() {
        tcpBridge.stop()
        bleTransport.disconnect()
        usbTransport.cleanup()
    }
}
