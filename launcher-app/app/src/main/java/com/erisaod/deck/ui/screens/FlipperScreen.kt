/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.flipper.FlipperProtoCodec
import com.erisaod.deck.model.FlipperState
import com.erisaod.deck.model.FlipperTransportMode
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberCard
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader
import com.erisaod.deck.ui.theme.StatusPill

private enum class FlipperSubView(val label: String) {
    REMOTE("REMOTE"),
    APPS("APPS"),
    STORAGE("SD CARD"),
    GPIO("GPIO"),
    CLI("CLI")
}

@Composable
fun FlipperScreen(
    vm: CyberdeckViewModel,
    fz: FlipperState
) {
    var subView by remember { mutableStateOf(FlipperSubView.REMOTE) }
    var cliInput by remember { mutableStateOf("") }
    val connected = fz.mode != FlipperTransportMode.DISCONNECTED && fz.mode != FlipperTransportMode.CONNECTING

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Flipper Connection & Device Telemetry Card
        item {
            SectionHeader(
                "FLIPPER ZERO COMPANION",
                CyberColors.FlipperOrange,
                fz.mode.name
            )
            CyberCard(borderColor = CyberColors.FlipperOrange.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = fz.deviceName,
                            color = CyberColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = fz.statusLine,
                            color = CyberColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (fz.batteryPercent != null) {
                        StatusPill(
                            label = "BAT ${fz.batteryPercent}%",
                            active = fz.batteryPercent > 20,
                            activeColor = CyberColors.FlipperOrange
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (!connected) {
                        CyberButton("USB-OTG RPC", CyberColors.FlipperOrange, Modifier.weight(1f), filled = true) {
                            vm.connectFlipperUsb(rpcMode = true)
                        }
                        CyberButton(if (fz.isScanning) "STOP SCAN" else "BLE SCAN", CyberColors.Cyan, Modifier.weight(1f), filled = fz.isScanning) {
                            if (fz.isScanning) vm.stopFlipperScan() else vm.scanFlipperBle()
                        }
                        CyberButton("USB CLI", CyberColors.Amber, Modifier.weight(0.8f)) {
                            vm.connectFlipperUsb(rpcMode = false)
                        }
                    } else {
                        CyberButton("ALERT", CyberColors.FlipperOrange, Modifier.weight(1f)) { vm.flipperMgr.playAlert() }
                        CyberButton("SYNC TIME", CyberColors.Cyan, Modifier.weight(1f)) { vm.flipperMgr.syncDateTime() }
                        CyberButton("UNLOCK", CyberColors.KaliGreen, Modifier.weight(1f)) { vm.flipperMgr.unlockDesktop() }
                        CyberButton("DISC", CyberColors.Crimson, Modifier.weight(0.8f)) { vm.disconnectFlipper() }
                    }
                }

                // Discovered BLE Flippers
                if (!connected && fz.discoveredDevices.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    fz.discoveredDevices.forEach { dev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(CyberColors.BgElevated)
                                .border(1.dp, CyberColors.FlipperOrange.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                                .clickable { vm.connectFlipperBle(dev) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(dev.name, color = CyberColors.FlipperOrange, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text("${dev.address} (${dev.rssi} dBm)", color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        // Sub-view Switcher Row
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FlipperSubView.entries.forEach { tab ->
                    val active = subView == tab
                    CyberButton(
                        label = tab.label,
                        accent = if (active) CyberColors.FlipperOrange else CyberColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                        filled = active
                    ) {
                        subView = tab
                        if (tab == FlipperSubView.STORAGE && connected) {
                            vm.browseFlipperDir(fz.currentPath)
                        }
                    }
                }
            }
        }

        when (subView) {
            FlipperSubView.REMOTE -> {
                item {
                    CyberCard(borderColor = CyberColors.FlipperOrange.copy(alpha = 0.6f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "128x64 OLED MIRROR (6x EXACT SCALE)",
                                color = CyberColors.FlipperOrange,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            CyberButton(
                                label = if (fz.isStreamingScreen) "STOP STREAM" else "START STREAM",
                                accent = CyberColors.FlipperOrange,
                                filled = fz.isStreamingScreen,
                                enabled = connected
                            ) { vm.toggleFlipperScreenStream() }
                        }

                        Spacer(Modifier.height(8.dp))

                        // Pixel-exact 2:1 Flipper 128x64 OLED Canvas
                        FlipperOledCanvas(
                            frameBytes = fz.screenBitmapBytes,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(2.dp, CyberColors.FlipperOrange, RoundedCornerShape(6.dp))
                        )

                        Spacer(Modifier.height(10.dp))

                        // Tactile D-Pad + OK/BACK controls (also bound to physical QWERTY!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1.3f)
                            ) {
                                CyberButton("  UP (W)  ", CyberColors.FlipperOrange, enabled = connected) {
                                    vm.sendFlipperKey(FlipperProtoCodec.KEY_UP)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    CyberButton("LEFT (A)", CyberColors.FlipperOrange, enabled = connected) {
                                        vm.sendFlipperKey(FlipperProtoCodec.KEY_LEFT)
                                    }
                                    CyberButton("OK", CyberColors.KaliGreen, filled = true, enabled = connected) {
                                        vm.sendFlipperKey(FlipperProtoCodec.KEY_OK)
                                    }
                                    CyberButton("RIGHT (D)", CyberColors.FlipperOrange, enabled = connected) {
                                        vm.sendFlipperKey(FlipperProtoCodec.KEY_RIGHT)
                                    }
                                }
                                CyberButton(" DOWN (S) ", CyberColors.FlipperOrange, enabled = connected) {
                                    vm.sendFlipperKey(FlipperProtoCodec.KEY_DOWN)
                                }
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(0.7f).padding(start = 8.dp)
                            ) {
                                CyberButton("BACK", CyberColors.Crimson, Modifier.fillMaxWidth(), filled = true, enabled = connected) {
                                    vm.sendFlipperKey(FlipperProtoCodec.KEY_BACK)
                                }
                                CyberButton("HOLD OK", CyberColors.Amber, Modifier.fillMaxWidth(), enabled = connected) {
                                    vm.sendFlipperKey(FlipperProtoCodec.KEY_OK, longPress = true)
                                }
                                CyberButton("EXIT APP", CyberColors.TextSecondary, Modifier.fillMaxWidth(), enabled = connected) {
                                    vm.flipperMgr.exitCurrentApp()
                                }
                            }
                        }
                    }
                }
            }

            FlipperSubView.APPS -> {
                item {
                    SectionHeader("FLIPPER ZERO APPS", CyberColors.FlipperOrange, "RPC LAUNCH")
                    val apps = listOf(
                        "Sub-GHz" to "/ext/subghz",
                        "NFC" to "/ext/nfc",
                        "125 kHz RFID" to "/ext/lfrfid",
                        "Infrared" to "/ext/infrared",
                        "iButton" to "/ext/ibutton",
                        "Bad USB" to "/ext/badusb",
                        "GPIO" to "",
                        "U2F" to ""
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        apps.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pair.forEach { (appName, folder) ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(CyberColors.BgSurface)
                                            .border(1.dp, CyberColors.FlipperOrange.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                            .clickable(enabled = connected) { vm.launchFlipperApp(appName) }
                                            .padding(10.dp)
                                    ) {
                                        Text(appName, color = CyberColors.FlipperOrange, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                        if (folder.isNotEmpty()) {
                                            Text(folder, color = CyberColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FlipperSubView.STORAGE -> {
                item {
                    val spaceText = if (fz.sdFreeMb != null && fz.sdTotalMb != null) "${fz.sdFreeMb}/${fz.sdTotalMb}MB FREE" else fz.currentPath
                    SectionHeader("SD CARD BROWSER", CyberColors.FlipperOrange, spaceText)
                    CyberCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("/ext", "/ext/subghz", "/ext/nfc", "/ext/infrared", "/ext/badusb").forEach { dir ->
                                CyberButton(
                                    label = dir.substringAfterLast('/').ifEmpty { "ext" },
                                    accent = if (fz.currentPath == dir) CyberColors.FlipperOrange else CyberColors.TextSecondary,
                                    filled = fz.currentPath == dir,
                                    enabled = connected
                                ) { vm.browseFlipperDir(dir) }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (fz.currentPath != "/ext" && fz.currentPath.contains('/')) {
                            val parent = fz.currentPath.substringBeforeLast('/').ifBlank { "/ext" }
                            CyberButton(".. (UP TO $parent)", CyberColors.Cyan, Modifier.fillMaxWidth(), enabled = connected) {
                                vm.browseFlipperDir(parent)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        if (fz.storageEntries.isEmpty()) {
                            Text(
                                if (connected) "(empty directory)" else "Connect Flipper Zero to browse /ext",
                                color = CyberColors.TextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        } else {
                            fz.storageEntries.take(30).forEach { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(CyberColors.BgElevated)
                                        .clickable {
                                            if (entry.isDir) vm.browseFlipperDir(entry.fullPath)
                                            else vm.openFlipperFile(entry.fullPath)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${if (entry.isDir) "[DIR] " else ""}${entry.name}",
                                        color = if (entry.isDir) CyberColors.Cyan else CyberColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!entry.isDir && entry.name.endsWith(".ir", ignoreCase = true)) {
                                        CyberButton("IR LOAD", CyberColors.Violet) {
                                            vm.loadIrFileFromFlipper(entry.fullPath)
                                        }
                                    } else if (!entry.isDir) {
                                        Text("${entry.sizeBytes}B", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FlipperSubView.GPIO -> {
                item {
                    SectionHeader("FLIPPER GPIO & 5V OTG", CyberColors.FlipperOrange, if (fz.otg5vEnabled) "5V ON" else "5V OFF")
                    CyberCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("5V GPIO Header Power (Pin 1)", color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            CyberButton(
                                label = if (fz.otg5vEnabled) "5V ON" else "5V OFF",
                                accent = if (fz.otg5vEnabled) CyberColors.Crimson else CyberColors.KaliGreen,
                                filled = fz.otg5vEnabled,
                                enabled = connected
                            ) { vm.flipperMgr.setOtg5v(!fz.otg5vEnabled) }
                        }
                        Spacer(Modifier.height(8.dp))
                        fz.gpioPins.forEach { pin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${pin.label}  [${if (pin.isOutput) "OUT" else "IN"}:${if (pin.high) "HIGH" else "LOW"}]",
                                    color = if (pin.high) CyberColors.KaliGreen else CyberColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    CyberButton("HIGH", CyberColors.KaliGreen, enabled = connected) {
                                        vm.flipperMgr.toggleGpioPin(pin.pinIndex, true)
                                    }
                                    CyberButton("LOW", CyberColors.Amber, enabled = connected) {
                                        vm.flipperMgr.toggleGpioPin(pin.pinIndex, false)
                                    }
                                    CyberButton("RD", CyberColors.Cyan, enabled = connected) {
                                        vm.flipperMgr.readGpioPin(pin.pinIndex)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FlipperSubView.CLI -> {
                item {
                    SectionHeader("FLIPPER RPC / USB CLI LOG", CyberColors.Amber)
                    CyberCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = cliInput,
                                onValueChange = { cliInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                cursorBrush = SolidColor(CyberColors.FlipperOrange),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(CyberColors.BgVoid)
                                    .border(1.dp, CyberColors.BorderBright, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                            CyberButton("SEND", CyberColors.FlipperOrange, filled = true) {
                                vm.flipperMgr.sendCliLine(cliInput)
                                cliInput = ""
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
                            val log = fz.cliLog.takeLast(18)
                            if (log.isEmpty()) {
                                Text(">: Flipper CLI / RPC events will appear here", color = CyberColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            } else {
                                log.forEach { line ->
                                    Text(line, color = CyberColors.FlipperOrange, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun FlipperOledCanvas(
    frameBytes: ByteArray?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(CyberColors.FlipperOledBg),
        contentAlignment = Alignment.Center
    ) {
        if (frameBytes == null || frameBytes.size < 1024) {
            Text(
                text = "ERIS_AOD // FLIPPER 128x64\nCONNECT + START STREAM",
                color = CyberColors.FlipperOledInk,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cellW = size.width / 128f
                val cellH = size.height / 64f
                for (y in 0 until 64) {
                    val pageOffset = (y / 8) * 128
                    val bitMask = 1 shl (y and 7)
                    for (x in 0 until 128) {
                        if ((frameBytes[pageOffset + x].toInt() and bitMask) != 0) {
                            drawRect(
                                color = CyberColors.FlipperOledInk,
                                topLeft = Offset(x * cellW, y * cellH),
                                size = Size(cellW + 0.5f, cellH + 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
