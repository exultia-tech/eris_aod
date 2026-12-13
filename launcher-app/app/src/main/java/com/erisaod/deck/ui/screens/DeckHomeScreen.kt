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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.CyberdeckEdition
import com.erisaod.deck.data.AppDiscoveryRepository
import com.erisaod.deck.model.AppCategory
import com.erisaod.deck.model.AppEntry
import com.erisaod.deck.model.DeckTab
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.FlipperTransportMode
import com.erisaod.deck.model.NetHunterState
import com.erisaod.deck.model.TelemetryState
import com.erisaod.deck.rfid.UhppoteState
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

@Composable
fun DeckHomeScreen(
    vm: CyberdeckViewModel,
    telemetry: TelemetryState,
    netHunter: NetHunterState,
    flipper: FlipperState,
    uhppote: UhppoteState,
    apps: List<AppEntry>
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Hero Clock + Device Status Card
        item {
            CyberCard(borderColor = CyberColors.Cyan.copy(alpha = 0.5f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text(
                            text = telemetry.clockText,
                            color = CyberColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 34.sp
                        )
                        Text(
                            text = "${telemetry.dateText}  |  ${CyberdeckEdition.editionName}",
                            color = CyberColors.Cyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${telemetry.batteryPercent}%${if (telemetry.isCharging) " CHG" else ""}",
                            color = if (telemetry.batteryPercent <= 20) CyberColors.Crimson else CyberColors.KaliGreen,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "${"%.1f".format(telemetry.batteryTempC)}C  LOAD ${telemetry.cpuLoadText}",
                            color = CyberColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                        Text(
                            text = "RAM ${telemetry.memUsedMb}/${telemetry.memTotalMb}M",
                            color = CyberColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Hardware Bus Status Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPill("SU:${if (telemetry.hasRoot) "OK" else "NO"}", telemetry.hasRoot, CyberColors.KaliGreen)
                    StatusPill("KALI", netHunter.chrootMounted, CyberColors.Cyan) { vm.selectTab(DeckTab.KALI) }
                    StatusPill(
                        "FZ:${if (flipper.mode != FlipperTransportMode.DISCONNECTED) "UP" else "OFF"}",
                        flipper.mode != FlipperTransportMode.DISCONNECTED,
                        CyberColors.FlipperOrange
                    ) { vm.selectTab(DeckTab.FLIPPER) }
                    StatusPill(
                        "RFID",
                        uhppote.controllers.isNotEmpty() || uhppote.simulatorMode || uhppote.uhp1RelayRunning,
                        CyberColors.Amber
                    ) { vm.selectTab(DeckTab.RFID) }
                    StatusPill("HID", telemetry.hasHidGadget, CyberColors.Amber)
                    StatusPill("IR", telemetry.hasOnboardIr, CyberColors.Violet) { vm.selectTab(DeckTab.BRIDGE) }
                }

                if (!telemetry.isDefaultHome) {
                    Spacer(Modifier.height(8.dp))
                    CyberButton(
                        label = "SET ERIS_AOD AS DEFAULT HOME",
                        accent = CyberColors.Amber,
                        filled = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { vm.openHomeSettings() }
                    )
                }
            }
        }

        // Instant Physical Keyboard Command Palette Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(CyberColors.BgElevated)
                    .border(1.dp, CyberColors.BorderBright, RoundedCornerShape(6.dp))
                    .clickable { vm.openCommandPalette() }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "> Type or press [Fn] for Command Palette...",
                    color = CyberColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Text(
                    text = "FN / CTRL+K",
                    color = CyberColors.Cyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp
                )
            }
        }

        // Quick Launch Cyberdeck Grid (2x3)
        item {
            SectionHeader("CYBERDECK QUICK LAUNCH", CyberColors.Cyan, "KEYS 1-${vm.availableTabs.size}")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickTile(
                        title = "KALI SHELL",
                        subtitle = if (netHunter.chrootMounted) "Chroot UP" else "Open Terminal",
                        accent = CyberColors.KaliGreen,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (netHunter.nhtermInstalled) {
                            vm.launchApp(AppDiscoveryRepository.PKG_NHTERM)
                        } else {
                            vm.selectTab(DeckTab.KALI)
                        }
                    }
                    QuickTile(
                        title = "FLIPPER ZERO",
                        subtitle = if (flipper.mode != FlipperTransportMode.DISCONNECTED) flipper.deviceName else "BLE / USB-OTG",
                        accent = CyberColors.FlipperOrange,
                        modifier = Modifier.weight(1f)
                    ) { vm.selectTab(DeckTab.FLIPPER) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickTile(
                        title = "KeX DESKTOP",
                        subtitle = if (netHunter.kexRunning) "384x640 ACTIVE" else "Launch i3wm VNC",
                        accent = CyberColors.Cyan,
                        modifier = Modifier.weight(1f)
                    ) { vm.toggleKexDesktop() }
                    QuickTile(
                        title = "USB HID MACRO",
                        subtitle = if (telemetry.hasHidGadget) "/dev/hidg0 READY" else "Macro Studio",
                        accent = CyberColors.Amber,
                        modifier = Modifier.weight(1f)
                    ) { vm.selectTab(DeckTab.KALI) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickTile(
                        title = "BT ARSENAL",
                        subtitle = if (netHunter.bluebinderRunning) "hci0 BRIDGED" else "Start deck-bt",
                        accent = CyberColors.Violet,
                        modifier = Modifier.weight(1f)
                    ) { vm.toggleBluebinder() }
                    QuickTile(
                        title = "BRIDGE & IR",
                        subtitle = if (flipper.bridgeRunning) "TCP :${flipper.bridgePort} UP" else "Sync + IR Blaster",
                        accent = CyberColors.FlipperOrange,
                        modifier = Modifier.weight(1f)
                    ) { vm.selectTab(DeckTab.BRIDGE) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickTile(
                        title = "ERIS_RFID",
                        subtitle = when {
                            uhppote.simulatorMode -> "SIM #${uhppote.selectedController?.controller ?: 405419896L}"
                            uhppote.controllers.isNotEmpty() -> "${uhppote.controllers.size} UHPPOTE CTRL"
                            else -> "UDP/60000 + NFC"
                        },
                        accent = CyberColors.Amber,
                        modifier = Modifier.weight(1f)
                    ) { vm.selectTab(DeckTab.RFID) }
                    QuickTile(
                        title = "UHP1 RELAY",
                        subtitle = if (uhppote.uhp1RelayRunning) "VCP1 RELAY UP" else "Flipper UDP Bridge",
                        accent = CyberColors.Cyan,
                        modifier = Modifier.weight(1f)
                    ) { vm.selectTab(DeckTab.RFID) }
                }
            }
        }

        // Network Interfaces Telemetry
        item {
            SectionHeader("NETWORK INTERFACES", CyberColors.KaliGreen, telemetry.primaryIp)
            CyberCard {
                if (telemetry.interfaces.isEmpty()) {
                    Text(
                        text = "No active IPv4 interfaces",
                        color = CyberColors.TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                } else {
                    telemetry.interfaces.take(4).forEach { iface ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${iface.name}${if (iface.isMonitorMode) " [MON]" else ""}",
                                color = if (iface.isWireless) CyberColors.Cyan else CyberColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(
                                text = iface.ipv4,
                                color = CyberColors.KaliGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // Pinned Speed-Dial Apps (Physical QWERTY Alt+<Key>)
        item {
            val pinned = apps.filter { it.speedDialKey != null || it.category == AppCategory.CYBERDECK || it.category == AppCategory.COMMS }.take(8)
            SectionHeader("PINNED & SPEED-DIAL", CyberColors.TextSecondary, "ALT + KEY")
            if (pinned.isEmpty()) {
                CyberCard {
                    Text("Loading installed apps...", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    pinned.chunked(2).forEach { rowApps ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowApps.forEach { app ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CyberColors.BgSurface)
                                        .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(6.dp))
                                        .clickable { vm.launchApp(app.packageName) }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = app.label,
                                        color = CyberColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (app.speedDialKey != null) {
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "[${app.speedDialKey}]",
                                            color = CyberColors.Cyan,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                            if (rowApps.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun QuickTile(
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(CyberColors.BgSurface)
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = CyberColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
