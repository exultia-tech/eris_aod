/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.CyberdeckEdition
import com.erisaod.deck.model.DeckTab
import com.erisaod.deck.model.FlipperTransportMode
import com.erisaod.deck.ui.components.CommandPaletteOverlay
import com.erisaod.deck.ui.screens.AppDrawerScreen
import com.erisaod.deck.ui.screens.BridgeScreen
import com.erisaod.deck.ui.screens.DeckHomeScreen
import com.erisaod.deck.ui.screens.FlipperScreen
import com.erisaod.deck.ui.screens.NetHunterScreen
import com.erisaod.deck.ui.screens.OsControlScreen
import com.erisaod.deck.ui.screens.RfidAccessScreen
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.CyberdeckTheme

@Composable
fun CyberdeckApp(vm: CyberdeckViewModel) {
    val activeTab by vm.activeTab.collectAsState()
    val telemetry by vm.telemetry.collectAsState()
    val apps by vm.apps.collectAsState()
    val netHunter by vm.netHunter.collectAsState()
    val flipper by vm.flipper.collectAsState()
    val uhppote by vm.uhppote.collectAsState()
    val osState by vm.osState.collectAsState()
    val paletteOpen by vm.commandPaletteOpen.collectAsState()
    val paletteQuery by vm.commandQuery.collectAsState()
    val banner by vm.toastBanner.collectAsState()

    CyberdeckTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CyberColors.BgVoid)
                .statusBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Compact Persistent Top Telemetry Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CyberColors.BgSurface)
                        .border(0.5.dp, CyberColors.BorderDim)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = CyberdeckEdition.editionName,
                        color = if (CyberdeckEdition.isOsEdition) CyberColors.Crimson else CyberColors.Cyan,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (flipper.mode != FlipperTransportMode.DISCONNECTED) "FZ:OK" else "FZ:--",
                            color = if (flipper.mode != FlipperTransportMode.DISCONNECTED) CyberColors.FlipperOrange else CyberColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                        Text(
                            text = if (netHunter.chrootMounted) "NH:UP" else "NH:--",
                            color = if (netHunter.chrootMounted) CyberColors.KaliGreen else CyberColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "${telemetry.batteryPercent}%",
                            color = CyberColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                }

                // Live Toast/Status Banner
                if (banner != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CyberColors.Cyan.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = banner.orEmpty(),
                            color = CyberColors.Cyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Active Workspace Body
                Box(modifier = Modifier.weight(1f)) {
                    when (activeTab) {
                        DeckTab.DECK -> DeckHomeScreen(vm, telemetry, netHunter, flipper, uhppote, apps)
                        DeckTab.KALI -> NetHunterScreen(vm, netHunter)
                        DeckTab.FLIPPER -> FlipperScreen(vm, flipper)
                        DeckTab.RFID -> RfidAccessScreen(vm, uhppote, telemetry, flipper)
                        DeckTab.BRIDGE -> BridgeScreen(vm, telemetry, flipper)
                        DeckTab.APPS -> AppDrawerScreen(vm, apps)
                        DeckTab.OS -> OsControlScreen(vm, osState)
                    }
                }

                // Bottom Tactical Navigation Dock (sized for Titan Slim 384dp width)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CyberColors.BgSurface)
                        .border(0.5.dp, CyberColors.BorderDim)
                        .padding(horizontal = 3.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    vm.availableTabs.forEach { tab ->
                        val selected = tab == activeTab
                        val tabAccent = when (tab) {
                            DeckTab.DECK -> CyberColors.Cyan
                            DeckTab.KALI -> CyberColors.KaliGreen
                            DeckTab.FLIPPER -> CyberColors.FlipperOrange
                            DeckTab.RFID -> CyberColors.Amber
                            DeckTab.BRIDGE -> CyberColors.Violet
                            DeckTab.APPS -> CyberColors.Cyan
                            DeckTab.OS -> CyberColors.Crimson
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (selected) tabAccent.copy(alpha = 0.18f) else CyberColors.BgVoid)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) tabAccent else CyberColors.BorderDim,
                                    shape = RoundedCornerShape(5.dp)
                                )
                                .clickable { vm.selectTab(tab) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = tab.label,
                                color = if (selected) tabAccent else CyberColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 8.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (paletteOpen) {
                val entries = remember(paletteQuery, apps, flipper.mode, netHunter.chrootMounted) {
                    vm.buildCommandPaletteEntries(paletteQuery)
                }
                CommandPaletteOverlay(
                    query = paletteQuery,
                    entries = entries,
                    onQueryChange = { vm.updateCommandQuery(it) },
                    onSelect = { entry ->
                        vm.closeCommandPalette()
                        entry.action()
                    },
                    onDismiss = { vm.closeCommandPalette() }
                )
            }
        }
    }
}
