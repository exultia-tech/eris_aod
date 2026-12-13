/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.CyberdeckEdition
import com.erisaod.deck.model.KeyboardProfile
import com.erisaod.deck.model.OsControlState
import com.erisaod.deck.model.UsbGadgetProfile
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

@Composable
fun OsControlScreen(
    vm: CyberdeckViewModel,
    os: OsControlState
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // OS Shell Identity & Sole Home Enforcement
        item {
            SectionHeader("ERIS_AOD // OS CONTROL [REV 1]", CyberColors.Crimson, CyberdeckEdition.KERNEL_TARGET)
            CyberCard(borderColor = CyberColors.Crimson.copy(alpha = 0.55f)) {
                Text(os.statusBanner, color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    StatusPill("NO-PHANTOM", os.phantomKillerDisabled, CyberColors.KaliGreen)
                    StatusPill("TREBUCHET:OFF", os.trebuchetDisabled, CyberColors.Cyan)
                    StatusPill("DPI:${os.currentDpi}", true, CyberColors.Amber)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CyberButton("LOCK AS SOLE OS HOME", CyberColors.Crimson, Modifier.weight(1f), filled = true) {
                        vm.enforceSoleHome()
                    }
                    CyberButton("REFRESH", CyberColors.Cyan) { vm.refreshOsState() }
                }
            }
        }

        // USB ConfigFS Gadget Profile Switcher
        item {
            SectionHeader("USB-C CONFIGFS GADGET MODE", CyberColors.Amber, os.activeUsbProfile.label)
            CyberCard(borderColor = CyberColors.Amber.copy(alpha = 0.45f)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    UsbGadgetProfile.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { prof ->
                                val active = os.activeUsbProfile == prof
                                CyberButton(
                                    label = prof.label,
                                    accent = if (active) CyberColors.Amber else CyberColors.TextSecondary,
                                    modifier = Modifier.weight(1f),
                                    filled = active
                                ) { vm.switchUsbGadget(prof) }
                            }
                        }
                    }
                }
            }
        }

        // Hardware Ergonomics: DPI & Physical Keyboard Layout Profile
        item {
            SectionHeader("TITAN SLIM HARDWARE PROFILES", CyberColors.Cyan)
            CyberCard {
                Text("Display Density (768x1280 LCD)", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(280 to "280 COMPACT", 320 to "320 NATIVE", 360 to "360 LARGE").forEach { (dpi, label) ->
                        CyberButton(
                            label = label,
                            accent = if (os.currentDpi == dpi) CyberColors.Cyan else CyberColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                            filled = os.currentDpi == dpi
                        ) { vm.setDisplayDpi(dpi) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Physical Keyboard Layout (aw9523-key.kl)", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    KeyboardProfile.entries.forEach { kp ->
                        val active = os.keyboardProfile == kp
                        CyberButton(
                            label = kp.label,
                            accent = if (active) CyberColors.KaliGreen else CyberColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                            filled = active
                        ) { vm.setKeyboardProfile(kp) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(os.keyboardProfile.summary, color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
            }
        }

        // Radio Kill Switches
        item {
            SectionHeader("RADIO KILL SWITCHES", CyberColors.Violet)
            CyberCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CyberButton(if (os.wifiEnabled) "WIFI:ON" else "WIFI:OFF", if (os.wifiEnabled) CyberColors.KaliGreen else CyberColors.TextMuted, Modifier.weight(1f), filled = os.wifiEnabled) {
                        vm.toggleRadio("wifi", !os.wifiEnabled)
                    }
                    CyberButton(if (os.bluetoothEnabled) "BT:ON" else "BT:OFF", if (os.bluetoothEnabled) CyberColors.Cyan else CyberColors.TextMuted, Modifier.weight(1f), filled = os.bluetoothEnabled) {
                        vm.toggleRadio("bt", !os.bluetoothEnabled)
                    }
                    CyberButton(if (os.airplaneMode) "AIRPLANE:ON" else "AIRPLANE", if (os.airplaneMode) CyberColors.Crimson else CyberColors.TextMuted, Modifier.weight(1f), filled = os.airplaneMode) {
                        vm.toggleRadio("airplane", !os.airplaneMode)
                    }
                }
            }
        }

        // Kernel .ko Module Manager (4.14.186 MT6771)
        item {
            val loadedCount = os.kernelModules.count { it.loaded }
            SectionHeader("KERNEL MODULES (4.14.186 .ko)", CyberColors.KaliGreen, "$loadedCount LOADED")
            CyberCard {
                os.kernelModules.forEach { mod ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${mod.fileName}${if (mod.loaded) " [LOADED]" else ""}",
                                color = if (mod.loaded) CyberColors.KaliGreen else CyberColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Text(
                                text = mod.description,
                                color = CyberColors.TextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        CyberButton(
                            label = if (mod.loaded) "UNLOAD" else if (mod.availableOnDisk) "LOAD" else "N/A",
                            accent = if (mod.loaded) CyberColors.Crimson else CyberColors.KaliGreen,
                            enabled = mod.loaded || mod.availableOnDisk
                        ) { vm.toggleKernelModule(mod) }
                    }
                }
            }
        }

        // System Power & Bootloader Matrix
        item {
            SectionHeader("POWER & BOOTLOADER", CyberColors.Crimson)
            CyberCard(borderColor = CyberColors.Crimson.copy(alpha = 0.45f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CyberButton("REBOOT", CyberColors.Amber, Modifier.weight(1f)) { vm.executePowerAction("reboot") }
                    CyberButton("RECOVERY", CyberColors.Cyan, Modifier.weight(1f)) { vm.executePowerAction("recovery") }
                    CyberButton("BOOTLOADER", CyberColors.FlipperOrange, Modifier.weight(1f)) { vm.executePowerAction("bootloader") }
                }
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CyberButton("FASTBOOTD", CyberColors.Violet, Modifier.weight(1f)) { vm.executePowerAction("fastbootd") }
                    CyberButton("SOFT REBOOT", CyberColors.Amber, Modifier.weight(1f)) { vm.executePowerAction("soft_reboot") }
                    CyberButton("SHUTDOWN", CyberColors.Crimson, Modifier.weight(1f), filled = true) { vm.executePowerAction("shutdown") }
                }
            }
        }

        // Cyberdeck OS Boot Log Tail
        if (os.bootLogTail.isNotEmpty()) {
            item {
                SectionHeader("CYBERDECK BOOT LOG", CyberColors.TextSecondary)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(CyberColors.BgSurface)
                        .padding(8.dp)
                ) {
                    os.bootLogTail.forEach { ln ->
                        Text(ln, color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}
