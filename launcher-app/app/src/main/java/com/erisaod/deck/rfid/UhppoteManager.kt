/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

import android.content.Context
import com.erisaod.deck.flipper.FlipperManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets
import java.util.Calendar

data class UhppoteState(
    val simulatorMode: Boolean = false,
    val controllers: List<UhppoteProtocol.ControllerInfo> = emptyList(),
    val selectedController: UhppoteProtocol.ControllerInfo? = null,
    val manualSerial: String = "405419896",
    val manualIp: String = "255.255.255.255",
    val status: UhppoteProtocol.ControllerStatus? = null,
    val doorControls: Map<Int, UhppoteProtocol.DoorControl> = emptyMap(),
    val totalCards: Long? = null,
    val queriedCard: UhppoteProtocol.CardRecord? = null,
    val cardNumberInput: String = "8165538",
    val cardPinInput: String = "0",
    val cardDoorsMask: List<Boolean> = listOf(true, true, true, true),
    val cardFormat: RfidWiegandCodec.CardNumberFormat = RfidWiegandCodec.CardNumberFormat.W26_RAW24,
    val lastScannedCard: RfidWiegandCodec.ScannedCardInfo? = null,
    val flipperRfidFiles: List<String> = emptyList(),
    val recentEvents: List<UhppoteProtocol.AccessEvent> = emptyList(),
    val listenerConfig: UhppoteProtocol.ListenerConfig? = null,
    val antipassback: Int? = null,
    val listeningEvents: Boolean = false,
    val uhp1RelayRunning: Boolean = false,
    val isBusy: Boolean = false,
    val log: List<String> = emptyList()
)

class UhppoteManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val flipperMgr: FlipperManager
) {
    private val _state = MutableStateFlow(UhppoteState())
    val state: StateFlow<UhppoteState> = _state.asStateFlow()

    val udpClient = UhppoteUdpClient()
    private val uhp1Relay = Uhp1BridgeRelay(
        context = context,
        scope = scope,
        udpClient = udpClient,
        onLog = { appendLog(it) },
        onRunningChanged = { running -> _state.update { it.copy(uhp1RelayRunning = running) } }
    )

    private fun targetSerial(): Long =
        _state.value.selectedController?.controller
            ?: _state.value.manualSerial.trim().toLongOrNull()
            ?: 0L

    private fun targetIp(): String =
        _state.value.selectedController?.sourceIp?.ifBlank { null }
            ?: _state.value.manualIp.trim().ifBlank { "255.255.255.255" }

    fun toggleSimulatorMode(enable: Boolean) {
        udpClient.simulatorMode = enable
        _state.update { it.copy(simulatorMode = enable) }
        appendLog(if (enable) "[SIM] Virtual UT0311-L04 (#${udpClient.simulator.serial}) ENABLED" else "[LAN] Switched to real LAN UDP/60000")
        discoverControllers()
    }

    fun updateManualTarget(serial: String, ip: String) {
        _state.update { it.copy(manualSerial = serial, manualIp = ip) }
    }

    fun selectController(ctrl: UhppoteProtocol.ControllerInfo) {
        _state.update {
            it.copy(
                selectedController = ctrl,
                manualSerial = ctrl.controller.toString(),
                manualIp = ctrl.sourceIp
            )
        }
        refreshStatus()
    }

    fun setCardNumberInput(v: String) = _state.update { it.copy(cardNumberInput = v) }
    fun setCardPinInput(v: String) = _state.update { it.copy(cardPinInput = v) }
    fun toggleCardDoor(doorIdx: Int) = _state.update { st ->
        val next = st.cardDoorsMask.toMutableList()
        if (doorIdx in next.indices) next[doorIdx] = !next[doorIdx]
        st.copy(cardDoorsMask = next)
    }

    fun setCardFormat(fmt: RfidWiegandCodec.CardNumberFormat) {
        _state.update { st ->
            val updatedNum = st.lastScannedCard?.numberFor(fmt)?.toString() ?: st.cardNumberInput
            st.copy(cardFormat = fmt, cardNumberInput = updatedNum)
        }
    }

    // --- Controller Discovery & Status ---

    fun discoverControllers() {
        scope.launch(Dispatchers.IO) {
            _state.update { it.copy(isBusy = true) }
            val list = udpClient.discoverControllers()
            val selected = list.firstOrNull() ?: _state.value.selectedController
            _state.update {
                it.copy(
                    controllers = list,
                    selectedController = selected,
                    manualSerial = selected?.controller?.toString() ?: it.manualSerial,
                    manualIp = selected?.sourceIp ?: it.manualIp,
                    isBusy = false
                )
            }
            appendLog("[DISCOVER] Found ${list.size} UHPPOTE controller(s)")
            if (selected != null) refreshStatus()
        }
    }

    fun refreshStatus() {
        val serial = targetSerial()
        if (serial == 0L) {
            appendLog("[ERR] Enter or discover a controller serial first")
            return
        }
        scope.launch(Dispatchers.IO) {
            _state.update { it.copy(isBusy = true) }
            val ip = targetIp()
            val stPkt = udpClient.sendReceive(UhppoteProtocol.encodeGetStatus(serial), ip)
            val st = stPkt?.let { UhppoteProtocol.decodeGetStatus(it) }

            val cardsPkt = udpClient.sendReceive(UhppoteProtocol.encodeGetCards(serial), ip)
            val cardsCnt = cardsPkt?.let { UhppoteProtocol.decodeGetCards(it)?.second }

            val apbPkt = udpClient.sendReceive(UhppoteProtocol.encodeGetAntiPassback(serial), ip)
            val apb = apbPkt?.let { UhppoteProtocol.decodeGetAntiPassback(it)?.second }

            val lisPkt = udpClient.sendReceive(UhppoteProtocol.encodeGetListener(serial), ip)
            val lis = lisPkt?.let { UhppoteProtocol.decodeGetListener(it) }

            val doorMap = mutableMapOf<Int, UhppoteProtocol.DoorControl>()
            for (d in 1..4) {
                val dp = udpClient.sendReceive(UhppoteProtocol.encodeGetDoorControl(serial, d), ip, timeoutMs = 800)
                dp?.let { UhppoteProtocol.decodeGetDoorControl(it) }?.let { doorMap[d] = it }
            }

            _state.update {
                it.copy(
                    status = st ?: it.status,
                    totalCards = cardsCnt ?: it.totalCards,
                    antipassback = apb ?: it.antipassback,
                    listenerConfig = lis ?: it.listenerConfig,
                    doorControls = doorMap.ifEmpty { it.doorControls },
                    isBusy = false
                )
            }
            appendLog(
                if (st != null) "[STATUS] #$serial ${st.systemDate.format()} ${st.systemTime.format()} cards=${cardsCnt ?: "?"}"
                else "[STATUS] No reply from #$serial @ $ip"
            )
        }
    }

    fun openDoor(door: Int) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeOpenDoor(serial, door), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_OPEN_DOOR)?.second } == true
            appendLog("[DOOR $door] Remote Open -> ${if (ok) "UNLOCKED" else "NO REPLY"}")
            if (ok) refreshStatus()
        }
    }

    fun setDoorControl(door: Int, mode: Int, delaySec: Int = 5) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeSetDoorControl(serial, door, mode, delaySec), targetIp())
            val dc = rsp?.let { UhppoteProtocol.decodeSetDoorControl(it) }
            if (dc != null) {
                _state.update { it.copy(doorControls = it.doorControls + (door to dc)) }
                appendLog("[DOOR $door] Set ${UhppoteProtocol.doorModeStr(dc.mode)} (${dc.delay}s)")
            } else {
                appendLog("[DOOR $door] Set mode failed")
            }
        }
    }

    fun syncControllerClock() {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val cal = Calendar.getInstance()
            val dt = UhppoteProtocol.UDateTime(
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND), true
            )
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeSetTime(serial, dt), targetIp())
            val set = rsp?.let { UhppoteProtocol.decodeSetTime(it)?.second }
            appendLog(if (set != null) "[TIME] Synced #$serial -> ${set.format()}" else "[TIME] Sync failed")
        }
    }

    // --- Card Management ---

    fun queryCard() {
        val serial = targetSerial()
        val cardNum = _state.value.cardNumberInput.trim().toLongOrNull() ?: return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeGetCard(serial, cardNum), targetIp())
            val rec = rsp?.let { UhppoteProtocol.decodeGetCard(it) }
            _state.update { it.copy(queriedCard = rec) }
            appendLog(
                if (rec != null && rec.cardNumber != 0L)
                    "[CARD] #${rec.cardNumber} doors=${rec.doors} valid=${rec.startDate.format()}..${rec.endDate.format()} pin=${rec.pin}"
                else "[CARD] #$cardNum not enrolled on #$serial"
            )
        }
    }

    fun putCard() {
        val serial = targetSerial()
        val cardNum = _state.value.cardNumberInput.trim().toLongOrNull() ?: return
        val pin = _state.value.cardPinInput.trim().toIntOrNull()?.coerceIn(0, 999999) ?: 0
        val doors = _state.value.cardDoorsMask.map { if (it) 1 else 0 }
        val card = UhppoteProtocol.CardRecord(
            controller = serial,
            cardNumber = cardNum,
            startDate = UhppoteProtocol.UDate(2025, 1, 1, true),
            endDate = UhppoteProtocol.UDate(2099, 12, 31, true),
            doors = doors,
            pin = pin,
            firstCardMask = 0
        )
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodePutCard(serial, card), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_PUT_CARD)?.second } == true
            appendLog("[CARD] Enroll #$cardNum doors=$doors -> ${if (ok) "OK" else "FAIL"}")
            if (ok) {
                queryCard()
                refreshStatus()
            }
        }
    }

    fun deleteCard() {
        val serial = targetSerial()
        val cardNum = _state.value.cardNumberInput.trim().toLongOrNull() ?: return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeDeleteCard(serial, cardNum), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_DELETE_CARD)?.second } == true
            appendLog("[CARD] Delete #$cardNum -> ${if (ok) "DELETED" else "FAIL"}")
            if (ok) refreshStatus()
        }
    }

    // --- Events & Live Push Listener ---

    fun pullLatestEvents() {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val lastPkt = udpClient.sendReceive(UhppoteProtocol.encodeGetEvent(serial, 0xFFFFFFFFL), targetIp())
            val lastEv = lastPkt?.let { UhppoteProtocol.decodeGetEvent(it) } ?: run {
                appendLog("[EVENT] No events retrieved")
                return@launch
            }
            val collected = mutableListOf(lastEv)
            var idx = lastEv.index - 1
            var fetched = 0
            while (idx > 0 && fetched < 9) {
                val p = udpClient.sendReceive(UhppoteProtocol.encodeGetEvent(serial, idx), targetIp(), timeoutMs = 800)
                p?.let { UhppoteProtocol.decodeGetEvent(it) }?.takeIf { it.index > 0 }?.let { collected += it }
                idx--
                fetched++
            }
            _state.update { it.copy(recentEvents = collected) }
            appendLog("[EVENT] Loaded ${collected.size} latest event(s) (top=#${lastEv.index})")
        }
    }

    fun toggleLiveEventListener(localIp: String) {
        if (udpClient.isListeningEvents) {
            udpClient.stopEventListener()
            _state.update { it.copy(listeningEvents = false) }
            appendLog("[LISTEN] Stopped UDP/60001 event listener")
        } else {
            val res = udpClient.startEventListener(scope, 60001) { src, st ->
                val ev = UhppoteProtocol.AccessEvent(
                    controller = st.controller,
                    index = st.eventIndex,
                    eventType = st.eventType,
                    granted = st.eventGranted,
                    door = st.eventDoor,
                    direction = st.eventDirection,
                    card = st.eventCard,
                    timestamp = st.eventTimestamp,
                    reason = st.eventReason
                )
                _state.update { it.copy(status = st, recentEvents = (listOf(ev) + it.recentEvents).take(25)) }
                appendLog("[PUSH $src] #${st.controller} D${st.eventDoor} card=${st.eventCard} ${UhppoteProtocol.eventReasonStr(st.eventReason)}")
            }
            res.onSuccess { port ->
                _state.update { it.copy(listeningEvents = true) }
                appendLog("[LISTEN] Listening for UHPPOTE events on $localIp:$port")
            }.onFailure { err ->
                appendLog("[LISTEN ERR] ${err.message}")
            }
        }
    }

    fun setControllerListenerToSelf(localIp: String) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeSetListener(serial, localIp, 60001, 0), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_SET_LISTENER)?.second } == true
            appendLog("[LISTENER] Point #$serial -> $localIp:60001 : ${if (ok) "OK" else "FAIL"}")
            if (ok) refreshStatus()
        }
    }

    fun setAntiPassback(mode: Int) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeSetAntiPassback(serial, mode), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_SET_ANTIPASSBACK)?.second } == true
            if (ok) _state.update { it.copy(antipassback = mode) }
            appendLog("[APB] Set ${UhppoteProtocol.antipassbackStr(mode)} -> ${if (ok) "OK" else "FAIL"}")
        }
    }

    fun setPcControl(enable: Boolean) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeSetPcControl(serial, enable), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_SET_PC_CONTROL)?.second } == true
            appendLog("[PC-CTRL] ${if (enable) "ENABLE" else "DISABLE"} -> ${if (ok) "OK" else "FAIL"}")
        }
    }

    fun activateAllKeypads(enable: Boolean) {
        val serial = targetSerial()
        if (serial == 0L) return
        scope.launch(Dispatchers.IO) {
            val rsp = udpClient.sendReceive(UhppoteProtocol.encodeActivateKeypads(serial, enable, enable, enable, enable), targetIp())
            val ok = rsp?.let { UhppoteProtocol.decodeBoolReply(it, UhppoteProtocol.CMD_ACTIVATE_KEYPADS)?.second } == true
            appendLog("[KEYPADS] Readers 1-4 ${if (enable) "ON" else "OFF"} -> ${if (ok) "OK" else "FAIL"}")
        }
    }

    // --- Titan Slim Onboard NFC + Flipper `.rfid` & `uhppoted.fap` Integration ---

    fun onNfcTagScanned(uidBytes: ByteArray) {
        val info = RfidWiegandCodec.decodeRawBytes("Titan-NFC", uidBytes)
        val num = info.numberFor(_state.value.cardFormat)
        _state.update { it.copy(lastScannedCard = info, cardNumberInput = num.toString()) }
        appendLog("[NFC] UID=${info.rawHex} -> FC=${info.facilityCode} CN=${info.cardId} (#$num)")
    }

    fun listFlipperRfidFiles() {
        scope.launch(Dispatchers.IO) {
            val items = flipperMgr.listDirectorySync("/ext/lfrfid")
                .filter { !it.isDir && it.name.endsWith(".rfid", ignoreCase = true) }
                .map { it.fullPath }
            _state.update { it.copy(flipperRfidFiles = items) }
            appendLog("[FLIPPER] Found ${items.size} .rfid file(s) in /ext/lfrfid")
        }
    }

    fun importFlipperRfidFile(remotePath: String) {
        scope.launch(Dispatchers.IO) {
            val bytes = flipperMgr.readFileBytes(remotePath) ?: run {
                appendLog("[FLIPPER] Failed to read $remotePath")
                return@launch
            }
            val parsed = RfidWiegandCodec.parseFlipperRfidFile(String(bytes, StandardCharsets.UTF_8))
            if (parsed == null) {
                appendLog("[FLIPPER] Could not parse .rfid: $remotePath")
                return@launch
            }
            val num = parsed.numberFor(_state.value.cardFormat)
            _state.update { it.copy(lastScannedCard = parsed, cardNumberInput = num.toString()) }
            appendLog("[FLIPPER] Loaded ${remotePath.substringAfterLast('/')} (${parsed.source}) -> #$num")
        }
    }

    fun pushCurrentCardAsFlipperRfid(andEmulate: Boolean = false) {
        val num = _state.value.cardNumberInput.trim().toLongOrNull() ?: return
        val fc = ((num ushr 16) and 0xFF).toInt()
        val cn = (num and 0xFFFF).toInt()
        val content = RfidWiegandCodec.generateFlipperH10301File(fc, cn)
        val remotePath = "/ext/lfrfid/eris_$num.rfid"
        scope.launch(Dispatchers.IO) {
            val ok = flipperMgr.writeFileBytes(remotePath, content.toByteArray(StandardCharsets.UTF_8))
            appendLog(if (ok) "[FLIPPER] Pushed $remotePath (FC=$fc CN=$cn)" else "[FLIPPER] Push failed — connect Flipper RPC first")
            if (ok && andEmulate) {
                flipperMgr.launchFlipperApp("125 kHz RFID", remotePath)
            }
        }
    }

    fun deployUhppotedFapToFlipper() {
        scope.launch(Dispatchers.IO) {
            val bytes = runCatching { context.assets.open("uhppoted.fap").use { it.readBytes() } }.getOrNull()
            if (bytes == null) {
                appendLog("[FAP] Bundled uhppoted.fap asset missing")
                return@launch
            }
            val dest = "/ext/apps/GPIO/uhppoted.fap"
            appendLog("[FAP] Deploying uhppoted.fap (${bytes.size}B) -> $dest ...")
            val ok = flipperMgr.writeFileBytes(dest, bytes)
            appendLog(if (ok) "[FAP] Deployed $dest OK!" else "[FAP] Deploy failed — connect Flipper RPC first")
        }
    }

    fun launchUhppotedFapOnFlipper() {
        flipperMgr.launchFlipperApp("/ext/apps/GPIO/uhppoted.fap")
        appendLog("[FAP] Launched /ext/apps/GPIO/uhppoted.fap on Flipper Zero")
    }

    fun toggleUhp1Relay(localIp: String) {
        if (uhp1Relay.isRunning) {
            uhp1Relay.stop()
            appendLog("[UHP1] Stopped USB-C Dual-CDC relay")
        } else {
            uhp1Relay.startUsbDualCdcRelay(localIp)
        }
    }

    private fun appendLog(msg: String) {
        _state.update { st -> st.copy(log = (st.log + msg).takeLast(80)) }
    }

    fun cleanup() {
        udpClient.stopEventListener()
        uhp1Relay.stop()
    }
}
