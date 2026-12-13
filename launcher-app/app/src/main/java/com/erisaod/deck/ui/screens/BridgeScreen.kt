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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.FlipperTransportMode
import com.erisaod.deck.model.TelemetryState
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

@Composable
fun BridgeScreen(
    vm: CyberdeckViewModel,
    telemetry: TelemetryState,
    flipper: FlipperState
) {
    val irSignals by vm.irSignals.collectAsState()
    val irSourceName by vm.irSourceName.collectAsState()
    val fzConnected = flipper.mode == FlipperTransportMode.BLE_RPC || flipper.mode == FlipperTransportMode.USB_RPC

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Kali <-> Flipper Local TCP Bridge (127.0.0.1:4242)
        item {
            SectionHeader("KALI <-> FLIPPER TCP BRIDGE", CyberColors.Cyan, "127.0.0.1:${flipper.bridgePort}")
            CyberCard(borderColor = CyberColors.Cyan.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Exposes BLE or USB-OTG Flipper to Kali chroot without cdc-acm.ko",
                            color = CyberColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            StatusPill(if (flipper.bridgeRunning) "TCP UP" else "TCP OFF", flipper.bridgeRunning, CyberColors.KaliGreen)
                            StatusPill("CLIENTS:${flipper.bridgeClients}", flipper.bridgeClients > 0, CyberColors.Cyan)
                            StatusPill("FZ:${flipper.mode.name}", fzConnected, CyberColors.FlipperOrange)
                        }
                    }
                    CyberButton(
                        label = if (flipper.bridgeRunning) "STOP" else "START",
                        accent = if (flipper.bridgeRunning) CyberColors.Crimson else CyberColors.KaliGreen,
                        filled = true
                    ) { vm.toggleFlipperBridge() }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = "Kali CLI: flipperctl --tcp 127.0.0.1:${flipper.bridgePort} info | ls /ext | alert",
                    color = CyberColors.KaliGreen,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp
                )
            }
        }

        // Flipper SD -> Kali NetHunter Archive Sync
        item {
            SectionHeader("FLIPPER SD -> KALI WORKSPACE SYNC", CyberColors.FlipperOrange, "/sdcard/nh_files/flipper_loot")
            CyberCard(borderColor = CyberColors.FlipperOrange.copy(alpha = 0.45f)) {
                Text(
                    text = "Pull captured Flipper Zero files straight into Kali NetHunter storage for offline analysis:",
                    color = CyberColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CyberButton("SUB-GHZ", CyberColors.FlipperOrange, Modifier.weight(1f), enabled = fzConnected) {
                        vm.syncFlipperFolderToKali("/ext/subghz")
                    }
                    CyberButton("NFC", CyberColors.Cyan, Modifier.weight(1f), enabled = fzConnected) {
                        vm.syncFlipperFolderToKali("/ext/nfc")
                    }
                    CyberButton("LF RFID", CyberColors.Amber, Modifier.weight(1f), enabled = fzConnected) {
                        vm.syncFlipperFolderToKali("/ext/lfrfid")
                    }
                    CyberButton("IR", CyberColors.Violet, Modifier.weight(1f), enabled = fzConnected) {
                        vm.syncFlipperFolderToKali("/ext/infrared")
                    }
                }
                Spacer(Modifier.height(6.dp))
                CyberButton(
                    label = "PUSH ACTIVE HID MACRO -> /ext/badusb/titan_macro.txt",
                    accent = CyberColors.Amber,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = fzConnected
                ) { vm.pushMacroToFlipper("titan_macro.txt") }
            }
        }

        // Titan Slim Onboard IR Blaster (Flipper .ir format compatible!)
        item {
            SectionHeader(
                "TITAN SLIM ONBOARD IR BLASTER",
                CyberColors.Violet,
                if (telemetry.hasOnboardIr) "HW IR READY" else "NO IR HW"
            )
            CyberCard(borderColor = CyberColors.Violet.copy(alpha = 0.55f)) {
                Text(
                    text = "Source: $irSourceName",
                    color = CyberColors.Violet,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Replays Flipper Zero .ir files (raw + NEC/Samsung32/SIRC/RC5) straight from Titan Slim's built-in IR LED. Load any .ir file from the Flipper SD Card tab.",
                    color = CyberColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    irSignals.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { sig ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CyberColors.BgElevated)
                                        .border(1.dp, CyberColors.Violet.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                        .clickable { vm.transmitIrOnTitanSlim(sig) }
                                        .padding(horizontal = 8.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = sig.name,
                                        color = CyberColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${sig.protocol.ifBlank { sig.type.uppercase() }} ${sig.frequencyHz / 1000}kHz",
                                        color = CyberColors.Violet,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}
