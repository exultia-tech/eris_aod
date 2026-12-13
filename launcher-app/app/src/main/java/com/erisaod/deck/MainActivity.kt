/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.erisaod.deck.flipper.FlipperProtoCodec
import com.erisaod.deck.model.DeckTab
import com.erisaod.deck.ui.CyberdeckApp
import com.erisaod.deck.ui.CyberdeckViewModel

/**
 * Unihertz Titan Slim Cyberdeck Main Activity.
 * Routes physical QWERTY keyboard & hardware keys (`aw9523-key.kl` / `mtk-kpd.kl`):
 *  - `Fn` (KEYCODE_PROG_RED / scancode 183) or Ctrl+K -> Command Palette
 *  - Red Side Key (KEYCODE_PROG_GREEN / scancode 249) -> Toggle Flipper Zero workspace
 *  - `Alt + <Letter>` -> Instant speed-dial app launch
 *  - When Flipper OLED Stream is active -> W/A/S/D or Arrows + Enter/Backspace control Flipper Zero directly
 *  - Keys `1`..`6` on DECK screen -> Instant workspace switch
 */
class MainActivity : ComponentActivity() {

    private val vm: CyberdeckViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions applied seamlessly for BLE / Notifications */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = runCatching { NfcAdapter.getDefaultAdapter(this) }.getOrNull()
        requestRuntimePermissions()
        handleUsbIntent(intent)

        setContent {
            CyberdeckApp(vm)
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        if (adapter.isEnabled) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V
            runCatching {
                adapter.enableReaderMode(
                    this,
                    { tag ->
                        val uid = tag?.id
                        if (uid != null && uid.isNotEmpty()) {
                            runOnUiThread { vm.onNfcTagDetected(uid) }
                        }
                    },
                    flags,
                    null
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { nfcAdapter?.disableReaderMode(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            vm.selectTab(DeckTab.FLIPPER)
            vm.connectFlipperUsb(rpcMode = true)
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            needed += Manifest.permission.BLUETOOTH_SCAN
            needed += Manifest.permission.BLUETOOTH_CONNECT
        }
        needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // 1. Fn Key (KEYCODE_PROG_RED, scancode 183) or Ctrl+K opens Command Palette
        if (keyCode == KeyEvent.KEYCODE_PROG_RED || (event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_K)) {
            if (vm.commandPaletteOpen.value) vm.closeCommandPalette() else vm.openCommandPalette()
            return true
        }

        // 2. Red Side Key (KEYCODE_PROG_GREEN, scancode 249) jumps directly to Flipper Zero / toggles back to Deck
        if (keyCode == KeyEvent.KEYCODE_PROG_GREEN) {
            val target = if (vm.activeTab.value == DeckTab.FLIPPER) DeckTab.DECK else DeckTab.FLIPPER
            vm.selectTab(target)
            return true
        }

        // 3. ESC closes Command Palette
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && vm.commandPaletteOpen.value) {
            vm.closeCommandPalette()
            return true
        }

        // 4. Enter in Command Palette executes top match immediately
        if (keyCode == KeyEvent.KEYCODE_ENTER && vm.commandPaletteOpen.value) {
            val top = vm.buildCommandPaletteEntries(vm.commandQuery.value).firstOrNull()
            if (top != null) {
                vm.closeCommandPalette()
                top.action()
                return true
            }
        }

        // 5. Alt + Letter speed-dial (BlackBerry-style on Titan Slim QWERTY)
        if (event.isAltPressed && keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) {
            val ch = ('A' + (keyCode - KeyEvent.KEYCODE_A))
            if (vm.launchSpeedDial(ch)) return true
        }

        // 6. When Flipper OLED Screen Stream is active, route physical keys directly to Flipper D-Pad
        if (vm.activeTab.value == DeckTab.FLIPPER && vm.flipper.value.isStreamingScreen && !vm.commandPaletteOpen.value) {
            val flipperKey = when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> FlipperProtoCodec.KEY_UP
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> FlipperProtoCodec.KEY_DOWN
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> FlipperProtoCodec.KEY_LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> FlipperProtoCodec.KEY_RIGHT
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE -> FlipperProtoCodec.KEY_OK
                KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ESCAPE -> FlipperProtoCodec.KEY_BACK
                else -> null
            }
            if (flipperKey != null) {
                vm.sendFlipperKey(flipperKey)
                return true
            }
        }

        // 7. Number keys 1..7 on DECK screen jump tabs immediately
        if (vm.activeTab.value == DeckTab.DECK && !vm.commandPaletteOpen.value) {
            val tabIdx = when (keyCode) {
                KeyEvent.KEYCODE_1 -> 0
                KeyEvent.KEYCODE_2 -> 1
                KeyEvent.KEYCODE_3 -> 2
                KeyEvent.KEYCODE_4 -> 3
                KeyEvent.KEYCODE_5 -> 4
                KeyEvent.KEYCODE_6 -> 5
                KeyEvent.KEYCODE_7 -> 6
                else -> -1
            }
            if (tabIdx in vm.availableTabs.indices) {
                vm.selectTab(vm.availableTabs[tabIdx])
                return true
            }
        }

        // 8. Suppress Back on Home screen (standard Android launcher behavior)
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (vm.commandPaletteOpen.value) {
                vm.closeCommandPalette()
                return true
            }
            if (vm.activeTab.value != DeckTab.DECK) {
                vm.selectTab(DeckTab.DECK)
                return true
            }
            return true
        }

        return super.onKeyDown(keyCode, event)
    }
}
