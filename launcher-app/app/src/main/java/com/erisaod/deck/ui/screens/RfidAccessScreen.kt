/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.FlipperTransportMode
import com.erisaod.deck.model.TelemetryState
import com.erisaod.deck.rfid.RfidWiegandCodec
import com.erisaod.deck.rfid.UhppoteProtocol
import com.erisaod.deck.rfid.UhppoteState
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

private enum class RfidSubView(val label: String) {
    DOORS("DOORS"),
    CARDS("CARDS"),
    EVENTS("EVENTS"),
    RELAY("FAP/UHP1")
}

@Composable
fun RfidAccessScreen(
    vm: CyberdeckViewModel,
    rfid: UhppoteState,
    telemetry: TelemetryState,
    flipper: FlipperState
) {
    var subView by remember { mutableStateOf(RfidSubView.DOORS) }
    var wgFcInput by remember { mutableStateOf("124") }
    var wgCnInput by remember { mutableStateOf("39074") }
    val fzConnected = flipper.mode == FlipperTransportMode.BLE_RPC || flipper.mode == FlipperTransportMode.USB_RPC

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Controller Discovery & Target Bar
        item {
            SectionHeader(
                "ERIS_RFID // UHPPOTE UDP/60000",
                CyberColors.Amber,
                if (rfid.simulatorMode) "VIRTUAL SIM" else "LAN UDP"
            )
            CyberCard(borderColor = CyberColors.Amber.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CyberButton("SCAN LAN", CyberColors.Cyan, Modifier.weight(1f), filled = true) {
                        vm.uhppoteMgr.discoverControllers()
                    }
                    CyberButton(
                        label = if (rfid.simulatorMode) "SIM: ON" else "SIM: OFF",
                        accent = if (rfid.simulatorMode) CyberColors.KaliGreen else CyberColors.TextSecondary,
                        modifier = Modifier.weight(0.9f),
                        filled = rfid.simulatorMode
                    ) { vm.uhppoteMgr.toggleSimulatorMode(!rfid.simulatorMode) }
                    CyberButton("STATUS", CyberColors.Amber, Modifier.weight(0.8f)) {
                        vm.uhppoteMgr.refreshStatus()
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Manual Serial + Target IP Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    BasicTextField(
                        value = rfid.manualSerial,
                        onValueChange = { vm.uhppoteMgr.updateManualTarget(it, rfid.manualIp) },
                        singleLine = true,
                        textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        cursorBrush = SolidColor(CyberColors.Amber),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CyberColors.BgVoid)
                            .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 6.dp)
                    )
                    BasicTextField(
                        value = rfid.manualIp,
                        onValueChange = { vm.uhppoteMgr.updateManualTarget(rfid.manualSerial, it) },
                        singleLine = true,
                        textStyle = TextStyle(color = CyberColors.Cyan, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        cursorBrush = SolidColor(CyberColors.Cyan),
                        modifier = Modifier
                            .weight(1.1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CyberColors.BgVoid)
                            .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 6.dp)
                    )
                }

                if (rfid.controllers.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    rfid.controllers.forEach { ctrl ->
                        val active = rfid.selectedController?.controller == ctrl.controller
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) CyberColors.Amber.copy(alpha = 0.16f) else CyberColors.BgElevated)
                                .border(1.dp, if (active) CyberColors.Amber else CyberColors.BorderDim, RoundedCornerShape(4.dp))
                                .clickable { vm.uhppoteMgr.selectController(ctrl) }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("#${ctrl.controller} (${ctrl.versionText})", color = CyberColors.Amber, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                            Text("${ctrl.sourceIp} | ${ctrl.mac}", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        // Sub-view Switcher
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RfidSubView.entries.forEach { tab ->
                    val active = subView == tab
                    CyberButton(
                        label = tab.label,
                        accent = if (active) CyberColors.Amber else CyberColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                        filled = active
                    ) { subView = tab }
                }
            }
        }

        when (subView) {
            RfidSubView.DOORS -> {
                item {
                    SectionHeader("DOOR CONTROL & LIVE STATUS", CyberColors.KaliGreen, rfid.totalCards?.let { "$it CARDS" } ?: "")
                    CyberCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (d in 1..4) {
                                CyberButton("OPEN D$d", CyberColors.KaliGreen, Modifier.weight(1f), filled = true) {
                                    vm.uhppoteMgr.openDoor(d)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val st = rfid.status
                        if (st != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (d in 1..4) {
                                    val open = st.doorOpen.getOrElse(d - 1) { false }
                                    val relay = st.isRelayUnlocked(d)
                                    StatusPill(
                                        label = "D$d:${if (relay) "UNLK" else if (open) "OPEN" else "SHUT"}",
                                        active = relay || open,
                                        activeColor = if (relay) CyberColors.KaliGreen else CyberColors.Amber
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Clock: ${st.systemDate.format()} ${st.systemTime.format()} | Fire:${st.fireAlarm} Forced:${st.lockForced}",
                                color = CyberColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp
                            )
                            if (st.hasEvent) {
                                Text(
                                    "Last Ev #${st.eventIndex}: D${st.eventDoor} card=${st.eventCard} ${UhppoteProtocol.eventReasonStr(st.eventReason)} (${st.eventTimestamp.format()})",
                                    color = CyberColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                        } else {
                            Text("Tap SCAN LAN or enable SIM: ON to query controller status", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }

                        Spacer(Modifier.height(8.dp))
                        Text("Door 1 Mode Quick-Set:", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CyberButton("CONTROLLED", CyberColors.Cyan, Modifier.weight(1f)) {
                                vm.uhppoteMgr.setDoorControl(1, UhppoteProtocol.DOOR_CONTROLLED, 5)
                            }
                            CyberButton("NORM OPEN", CyberColors.KaliGreen, Modifier.weight(1f)) {
                                vm.uhppoteMgr.setDoorControl(1, UhppoteProtocol.DOOR_NORMALLY_OPEN, 5)
                            }
                            CyberButton("LOCKED (NC)", CyberColors.Crimson, Modifier.weight(1f)) {
                                vm.uhppoteMgr.setDoorControl(1, UhppoteProtocol.DOOR_NORMALLY_CLOSED, 5)
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CyberButton("SYNC CLOCK", CyberColors.Cyan, Modifier.weight(1f)) { vm.uhppoteMgr.syncControllerClock() }
                            CyberButton("KEYPADS ON", CyberColors.Amber, Modifier.weight(1f)) { vm.uhppoteMgr.activateAllKeypads(true) }
                            CyberButton("PC-CTRL OFF", CyberColors.Violet, Modifier.weight(1f)) { vm.uhppoteMgr.setPcControl(false) }
                        }
                    }
                }
            }

            RfidSubView.CARDS -> {
                item {
                    SectionHeader("CARD / BADGE MANAGER + NFC / FLIPPER", CyberColors.Cyan, rfid.cardFormat.label)
                    CyberCard(borderColor = CyberColors.Cyan.copy(alpha = 0.45f)) {
                        Text("Tap a 13.56MHz NFC badge to Titan Slim OR load .rfid from Flipper:", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                        Spacer(Modifier.height(5.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            RfidWiegandCodec.CardNumberFormat.entries.forEach { fmt ->
                                val active = rfid.cardFormat == fmt
                                CyberButton(fmt.label, if (active) CyberColors.Cyan else CyberColors.TextSecondary, Modifier.weight(1f), filled = active) {
                                    vm.uhppoteMgr.setCardFormat(fmt)
                                }
                            }
                        }

                        rfid.lastScannedCard?.let { sc ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "[${sc.source}] Raw: ${sc.rawHex} | FC=${sc.facilityCode} CN=${sc.cardId} | W26=${sc.raw24} | W34=${sc.raw32}",
                                color = CyberColors.KaliGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            BasicTextField(
                                value = rfid.cardNumberInput,
                                onValueChange = { vm.uhppoteMgr.setCardNumberInput(it) },
                                singleLine = true,
                                textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                cursorBrush = SolidColor(CyberColors.Cyan),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CyberColors.BgVoid)
                                    .border(1.dp, CyberColors.BorderBright, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                            BasicTextField(
                                value = rfid.cardPinInput,
                                onValueChange = { vm.uhppoteMgr.setCardPinInput(it) },
                                singleLine = true,
                                textStyle = TextStyle(color = CyberColors.Amber, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                cursorBrush = SolidColor(CyberColors.Amber),
                                modifier = Modifier
                                    .weight(0.6f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CyberColors.BgVoid)
                                    .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (i in 0..3) {
                                val on = rfid.cardDoorsMask.getOrElse(i) { true }
                                CyberButton("D${i + 1}:${if (on) "ON" else "OFF"}", if (on) CyberColors.KaliGreen else CyberColors.TextMuted, Modifier.weight(1f), filled = on) {
                                    vm.uhppoteMgr.toggleCardDoor(i)
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CyberButton("GET CARD", CyberColors.Cyan, Modifier.weight(1f)) { vm.uhppoteMgr.queryCard() }
                            CyberButton("ENROLL (PUT)", CyberColors.KaliGreen, Modifier.weight(1f), filled = true) { vm.uhppoteMgr.putCard() }
                            CyberButton("DELETE", CyberColors.Crimson, Modifier.weight(0.8f)) { vm.uhppoteMgr.deleteCard() }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CyberButton("LOAD FLIPPER .rfid", CyberColors.FlipperOrange, Modifier.weight(1f), enabled = fzConnected) {
                                vm.uhppoteMgr.listFlipperRfidFiles()
                            }
                            CyberButton("PUSH + EMULATE", CyberColors.FlipperOrange, Modifier.weight(1f), filled = fzConnected, enabled = fzConnected) {
                                vm.uhppoteMgr.pushCurrentCardAsFlipperRfid(andEmulate = true)
                            }
                        }

                        if (rfid.flipperRfidFiles.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            rfid.flipperRfidFiles.take(8).forEach { path ->
                                Text(
                                    text = "> ${path.substringAfterLast('/')}",
                                    color = CyberColors.FlipperOrange,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { vm.uhppoteMgr.importFlipperRfidFile(path) }
                                        .padding(vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                // Native Wiegand-26/34 Parity Calculator
                item {
                    SectionHeader("WIEGAND-26 / 34 PARITY CODEC", CyberColors.Violet)
                    CyberCard {
                        val fc = wgFcInput.toIntOrNull()?.coerceIn(0, 255) ?: 0
                        val cn = wgCnInput.toIntOrNull()?.coerceIn(0, 65535) ?: 0
                        val w26 = RfidWiegandCodec.encodeWiegand26(fc, cn)
                        val info = RfidWiegandCodec.fromWiegand26(fc, cn)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            BasicTextField(
                                value = wgFcInput,
                                onValueChange = { wgFcInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                cursorBrush = SolidColor(CyberColors.Violet),
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).background(CyberColors.BgVoid).border(1.dp, CyberColors.BorderDim, RoundedCornerShape(4.dp)).padding(6.dp)
                            )
                            BasicTextField(
                                value = wgCnInput,
                                onValueChange = { wgCnInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                cursorBrush = SolidColor(CyberColors.Violet),
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).background(CyberColors.BgVoid).border(1.dp, CyberColors.BorderDim, RoundedCornerShape(4.dp)).padding(6.dp)
                            )
                            CyberButton("USE ID", CyberColors.Violet) {
                                vm.uhppoteMgr.setCardNumberInput(info.numberFor(rfid.cardFormat).toString())
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "W26 Frame: 0x%07X | Raw24=${info.raw24} | FC*100k=${info.uhppoteW26}".format(w26),
                            color = CyberColors.Violet,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            RfidSubView.EVENTS -> {
                item {
                    SectionHeader("ACCESS EVENTS & UDP/60001 LISTENER", CyberColors.Cyan, if (rfid.listeningEvents) "LISTENING" else "IDLE")
                    CyberCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CyberButton("PULL EVENTS", CyberColors.Cyan, Modifier.weight(1f), filled = true) {
                                vm.uhppoteMgr.pullLatestEvents()
                            }
                            CyberButton(if (rfid.listeningEvents) "STOP :60001" else "LISTEN :60001", CyberColors.KaliGreen, Modifier.weight(1f), filled = rfid.listeningEvents) {
                                vm.uhppoteMgr.toggleLiveEventListener(telemetry.primaryIp)
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        CyberButton("POINT CONTROLLER LISTENER -> ${telemetry.primaryIp}:60001", CyberColors.Amber, Modifier.fillMaxWidth()) {
                            vm.uhppoteMgr.setControllerListenerToSelf(telemetry.primaryIp)
                        }
                        Spacer(Modifier.height(6.dp))
                        if (rfid.recentEvents.isEmpty()) {
                            Text("No events fetched yet", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        } else {
                            rfid.recentEvents.take(10).forEach { ev ->
                                Text(
                                    "#${ev.index} D${ev.door} [${if (ev.granted) "OK" else "DENY"}] card=${ev.card} ${UhppoteProtocol.eventReasonStr(ev.reason)} @ ${ev.timestamp.format()}",
                                    color = if (ev.granted) CyberColors.KaliGreen else CyberColors.Crimson,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }
            }

            RfidSubView.RELAY -> {
                item {
                    SectionHeader("FLIPPER uhppoted.fap & UHP1 USB RELAY", CyberColors.FlipperOrange, if (rfid.uhp1RelayRunning) "RELAY UP" else "IDLE")
                    CyberCard(borderColor = CyberColors.FlipperOrange.copy(alpha = 0.55f)) {
                        Text(
                            "Run native Flipper Zero hardware features (125kHz LF-RFID & Wiegand D0/D1 GPIO) via uhppoted.fap, while ERIS_AOD relays UDP/60000 over Wi-Fi/LTE or Virtual Simulator via USB-C Dual-CDC (UHP1).",
                            color = CyberColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CyberButton("DEPLOY uhppoted.fap", CyberColors.FlipperOrange, Modifier.weight(1f), enabled = fzConnected) {
                                vm.uhppoteMgr.deployUhppotedFapToFlipper()
                            }
                            CyberButton("LAUNCH ON FLIPPER", CyberColors.KaliGreen, Modifier.weight(1f), filled = fzConnected, enabled = fzConnected) {
                                vm.uhppoteMgr.launchUhppotedFapOnFlipper()
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        CyberButton(
                            label = if (rfid.uhp1RelayRunning) "STOP UHP1 USB-C RELAY" else "START UHP1 USB-C DUAL-CDC RELAY",
                            accent = if (rfid.uhp1RelayRunning) CyberColors.Crimson else CyberColors.Cyan,
                            modifier = Modifier.fillMaxWidth(),
                            filled = true
                        ) { vm.uhppoteMgr.toggleUhp1Relay(telemetry.primaryIp) }
                    }
                }
            }
        }

        // ERIS_RFID Activity Log
        item {
            SectionHeader("ERIS_RFID LOG", CyberColors.TextSecondary)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(CyberColors.BgSurface)
                    .padding(7.dp)
            ) {
                val lines = rfid.log.takeLast(10)
                if (lines.isEmpty()) {
                    Text("ERIS_RFID ready — tap SCAN LAN or SIM: ON", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                } else {
                    lines.forEach { ln ->
                        Text(ln, color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}
