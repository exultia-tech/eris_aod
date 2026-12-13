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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.erisaod.deck.data.AppDiscoveryRepository
import com.erisaod.deck.model.NetHunterState
import com.erisaod.deck.nethunter.HidMacroEngine
import com.erisaod.deck.nethunter.NetHunterManager
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

@Composable
fun NetHunterScreen(
    vm: CyberdeckViewModel,
    nh: NetHunterState
) {
    val selectedMacro by vm.selectedMacro.collectAsState()
    val macroDraft by vm.macroScriptDraft.collectAsState()
    var customCmd by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Chroot & Services Status Card
        item {
            SectionHeader("KALI NETHUNTER CHROOT", CyberColors.KaliGreen, nh.chrootPath ?: "NOT FOUND")
            CyberCard(borderColor = CyberColors.KaliGreen.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StatusPill("CHROOT:${if (nh.chrootMounted) "MOUNTED" else "IDLE"}", nh.chrootMounted, CyberColors.KaliGreen)
                    StatusPill("KeX:${if (nh.kexRunning) "ON" else "OFF"}", nh.kexRunning, CyberColors.Cyan)
                    StatusPill("BT:${if (nh.bluebinderRunning) "hci0" else "OFF"}", nh.bluebinderRunning, CyberColors.Violet)
                    StatusPill("HID:${if (nh.hidDeviceReady) "OK" else "NO"}", nh.hidDeviceReady, CyberColors.Amber)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CyberButton("MOUNT CHROOT", CyberColors.KaliGreen, Modifier.weight(1f), filled = !nh.chrootMounted) {
                        vm.mountKaliChroot()
                    }
                    CyberButton(if (nh.kexRunning) "STOP KeX" else "START KeX", CyberColors.Cyan, Modifier.weight(1f), filled = nh.kexRunning) {
                        vm.toggleKexDesktop()
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CyberButton(if (nh.bluebinderRunning) "STOP deck-bt" else "START deck-bt", CyberColors.Violet, Modifier.weight(1f), filled = nh.bluebinderRunning) {
                        vm.toggleBluebinder()
                    }
                    CyberButton("NH TERMINAL", CyberColors.KaliGreen, Modifier.weight(1f)) {
                        vm.launchApp(AppDiscoveryRepository.PKG_NHTERM)
                    }
                    CyberButton("NH APP", CyberColors.Cyan, Modifier.weight(1f)) {
                        vm.launchApp(AppDiscoveryRepository.PKG_NETHUNTER)
                    }
                }
            }
        }

        // Wireless Interfaces Monitor Mode Control
        if (nh.wirelessIfaces.isNotEmpty()) {
            item {
                SectionHeader("WIRELESS INTERFACES", CyberColors.Cyan, "${nh.wirelessIfaces.size} FOUND")
                CyberCard {
                    nh.wirelessIfaces.forEach { iface ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(iface, color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                CyberButton("MON ON", CyberColors.Amber) { vm.toggleMonitorMode(iface, true) }
                                CyberButton("MANAGED", CyberColors.TextSecondary) { vm.toggleMonitorMode(iface, false) }
                            }
                        }
                    }
                }
            }
        }

        // Tool Presets Grid
        item {
            SectionHeader("KALI TOOLBOX PRESETS", CyberColors.Cyan, "TAP TO RUN")
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                NetHunterManager.TOOL_PRESETS.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { preset ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CyberColors.BgSurface)
                                    .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(6.dp))
                                    .clickable { vm.runToolPreset(preset) }
                                    .padding(8.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        preset.name,
                                        color = CyberColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(preset.category, color = CyberColors.KaliGreen, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    preset.summary,
                                    color = CyberColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // USB HID Keyboard Macro Studio (/dev/hidg0 + Flipper Push)
        item {
            SectionHeader("USB HID KEYBOARD MACROS", CyberColors.Amber, "/dev/hidg0")
            CyberCard(borderColor = CyberColors.Amber.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HidMacroEngine.DEFAULT_MACROS.forEach { macro ->
                        val active = macro.id == selectedMacro.id
                        CyberButton(
                            label = macro.name.take(18),
                            accent = if (active) CyberColors.Amber else CyberColors.TextSecondary,
                            filled = active
                        ) { vm.selectMacro(macro) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                BasicTextField(
                    value = macroDraft,
                    onValueChange = { vm.updateMacroDraft(it) },
                    textStyle = TextStyle(
                        color = CyberColors.KaliGreen,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    cursorBrush = SolidColor(CyberColors.Amber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(CyberColors.BgVoid)
                        .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(5.dp))
                        .padding(7.dp)
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CyberButton("RUN ON /dev/hidg0", CyberColors.Amber, Modifier.weight(1f), filled = true) {
                        vm.runHidMacroOnDevice()
                    }
                    CyberButton("PUSH TO FLIPPER", CyberColors.FlipperOrange, Modifier.weight(1f)) {
                        vm.pushMacroToFlipper("${selectedMacro.id}.txt")
                    }
                }
            }
        }

        // Inline Kali Command Console
        item {
            SectionHeader("INLINE KALI / ROOT CONSOLE", CyberColors.KaliGreen, if (nh.isBusy) "RUNNING..." else "READY")
            CyberCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BasicTextField(
                        value = customCmd,
                        onValueChange = { customCmd = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = CyberColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        ),
                        cursorBrush = SolidColor(CyberColors.KaliGreen),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(CyberColors.BgVoid)
                            .border(1.dp, CyberColors.BorderBright, RoundedCornerShape(5.dp))
                            .padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                    CyberButton("RUN", CyberColors.KaliGreen, filled = true) {
                        vm.runKaliInlineCommand(customCmd)
                        customCmd = ""
                    }
                }
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(CyberColors.BgVoid)
                        .padding(7.dp)
                ) {
                    val lines = nh.consoleOutput.takeLast(16)
                    if (lines.isEmpty()) {
                        Text(
                            "root@ERIS_AOD:~# ready",
                            color = CyberColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    } else {
                        lines.forEach { ln ->
                            Text(
                                text = ln,
                                color = if (ln.startsWith("#") || ln.startsWith("$")) CyberColors.Cyan else CyberColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}
