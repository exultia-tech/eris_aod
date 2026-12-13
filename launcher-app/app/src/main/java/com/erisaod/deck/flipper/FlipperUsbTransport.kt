/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets

/**
 * Userspace Android USB-OTG CDC-ACM host driver for Flipper Zero (VID 0x0483, PID 0x5740).
 * Works directly via [UsbManager] WITHOUT requiring kernel `cdc-acm.ko` on the Titan Slim!
 */
class FlipperUsbTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onRpcBytes: (ByteArray) -> Unit,
    private val onCliText: (String) -> Unit,
    private val onStateChanged: (connected: Boolean, rpcMode: Boolean, deviceName: String, status: String) -> Unit
) {
    companion object {
        const val FLIPPER_VID = 0x0483
        const val FLIPPER_PID = 0x5740
        private const val ACTION_USB_PERM = "com.erisaod.deck.USB_FLIPPER_PERMISSION"

        private const val CDC_REQ_SET_LINE_CODING = 0x20
        private const val CDC_REQ_SET_CONTROL_LINE_STATE = 0x22
    }

    private val usbManager: UsbManager? = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private var connection: UsbDeviceConnection? = null
    private var controlIface: UsbInterface? = null
    private var dataIface: UsbInterface? = null
    private var inEndpoint: UsbEndpoint? = null
    private var outEndpoint: UsbEndpoint? = null
    private var readJob: Job? = null

    @Volatile
    private var isRpcMode: Boolean = false
    private var pendingRpcStart: Boolean = true
    private var receiverRegistered = false

    private val permReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_USB_PERM) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (granted && device != null) {
                openDevice(device, pendingRpcStart)
            } else {
                onStateChanged(false, false, "Not Connected", "USB permission denied for Flipper Zero")
            }
        }
    }

    fun findAttachedFlipper(): UsbDevice? {
        val mgr = usbManager ?: return null
        return mgr.deviceList.values.firstOrNull { it.vendorId == FLIPPER_VID && it.productId == FLIPPER_PID }
    }

    fun connectAttached(startRpc: Boolean = true): Boolean {
        val mgr = usbManager
        if (mgr == null) {
            onStateChanged(false, false, "Not Connected", "USB Host service unavailable")
            return false
        }
        val dev = findAttachedFlipper()
        if (dev == null) {
            onStateChanged(false, false, "Not Connected", "No Flipper Zero detected on USB-C OTG")
            return false
        }
        pendingRpcStart = startRpc
        if (mgr.hasPermission(dev)) {
            openDevice(dev, startRpc)
        } else {
            registerPermReceiver()
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERM).setPackage(context.packageName), flags)
            onStateChanged(false, false, dev.productName ?: "Flipper USB", "Requesting USB-OTG permission...")
            mgr.requestPermission(dev, pi)
        }
        return true
    }

    private fun openDevice(device: UsbDevice, startRpc: Boolean) {
        disconnect()
        val mgr = usbManager ?: return
        val conn = mgr.openDevice(device)
        if (conn == null) {
            onStateChanged(false, false, "Not Connected", "Failed to open Flipper USB device")
            return
        }

        // Locate CDC Control (class 0x02) and CDC Data (class 0x0A) interfaces
        var ctrlIf: UsbInterface? = null
        var dataIf: UsbInterface? = null
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            when (intf.interfaceClass) {
                UsbConstants.USB_CLASS_COMM -> ctrlIf = intf
                UsbConstants.USB_CLASS_CDC_DATA -> dataIf = intf
            }
        }
        if (dataIf == null) {
            // Fallback: pick first interface with bulk IN & OUT endpoints
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                if (intf.endpointCount >= 2) {
                    dataIf = intf
                    break
                }
            }
        }
        if (dataIf == null || !conn.claimInterface(dataIf, true)) {
            conn.close()
            onStateChanged(false, false, "Not Connected", "Could not claim Flipper CDC Data interface")
            return
        }
        ctrlIf?.let { conn.claimInterface(it, true) }

        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until dataIf.endpointCount) {
            val ep = dataIf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
            }
        }
        if (epIn == null || epOut == null) {
            conn.close()
            onStateChanged(false, false, "Not Connected", "Bulk IN/OUT endpoints missing")
            return
        }

        connection = conn
        controlIface = ctrlIf
        dataIface = dataIf
        inEndpoint = epIn
        outEndpoint = epOut

        // Configure 115200 8N1 (little-endian: 0x0001C200, 0 stop, 0 parity, 8 data bits)
        val lineCoding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0x00, 0x00, 0x08)
        val ctrlIdx = ctrlIf?.id ?: 0
        conn.controlTransfer(0x21, CDC_REQ_SET_LINE_CODING, 0, ctrlIdx, lineCoding, lineCoding.size, 500)
        // Assert DTR (bit 0) + RTS (bit 1)
        conn.controlTransfer(0x21, CDC_REQ_SET_CONTROL_LINE_STATE, 0x03, ctrlIdx, null, 0, 500)

        val label = device.productName?.ifBlank { null } ?: "Flipper Zero (USB)"
        isRpcMode = false

        readJob = scope.launch(Dispatchers.IO) {
            if (startRpc) {
                // Flush prompt & enter Flipper Protobuf RPC mode
                writeRaw("\r\n".toByteArray())
                delay(120)
                drainInput(conn, epIn)
                writeRaw("start_rpc_session\r".toByteArray())
                // Wait for CLI echo newline before switching binary framing on
                waitForRpcReady(conn, epIn)
                isRpcMode = true
                onStateChanged(true, true, label, "USB-OTG Protobuf RPC connected (115200 8N1)")
            } else {
                onStateChanged(true, false, label, "USB-OTG Interactive CLI connected")
                writeRaw("\r".toByteArray())
            }

            val buf = ByteArray(4096)
            while (isActive) {
                val n = conn.bulkTransfer(epIn, buf, buf.size, 200)
                if (n > 0) {
                    val slice = buf.copyOf(n)
                    if (isRpcMode) {
                        onRpcBytes(slice)
                    } else {
                        onCliText(String(slice, StandardCharsets.UTF_8))
                    }
                } else if (n < 0) {
                    // Timeout (-1) is normal on Android bulkTransfer; verify device still attached
                    if (findAttachedFlipper() == null) break
                }
            }
            onStateChanged(false, false, "Not Connected", "Flipper USB disconnected")
        }
    }

    private fun drainInput(conn: UsbDeviceConnection, epIn: UsbEndpoint) {
        val tmp = ByteArray(512)
        repeat(4) {
            if (conn.bulkTransfer(epIn, tmp, tmp.size, 60) <= 0) return
        }
    }

    private fun waitForRpcReady(conn: UsbDeviceConnection, epIn: UsbEndpoint) {
        val tmp = ByteArray(256)
        val seen = StringBuilder()
        val deadline = System.currentTimeMillis() + 900L
        while (System.currentTimeMillis() < deadline) {
            val n = conn.bulkTransfer(epIn, tmp, tmp.size, 120)
            if (n > 0) {
                seen.append(String(tmp, 0, n, StandardCharsets.UTF_8))
                if (seen.contains("\n")) break
            }
        }
    }

    fun writeRaw(bytes: ByteArray): Boolean {
        val conn = connection ?: return false
        val epOut = outEndpoint ?: return false
        var offset = 0
        while (offset < bytes.size) {
            val chunkLen = minOf(512, bytes.size - offset)
            val chunk = bytes.copyOfRange(offset, offset + chunkLen)
            val sent = conn.bulkTransfer(epOut, chunk, chunk.size, 1000)
            if (sent < 0) return false
            offset += sent.coerceAtLeast(chunkLen)
        }
        return true
    }

    fun sendCliCommand(cmd: String): Boolean =
        writeRaw((cmd.trimEnd() + "\r").toByteArray(StandardCharsets.UTF_8))

    fun disconnect() {
        readJob?.cancel()
        readJob = null
        isRpcMode = false
        runCatching { dataIface?.let { connection?.releaseInterface(it) } }
        runCatching { controlIface?.let { connection?.releaseInterface(it) } }
        runCatching { connection?.close() }
        connection = null
        controlIface = null
        dataIface = null
        inEndpoint = null
        outEndpoint = null
    }

    fun cleanup() {
        disconnect()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(permReceiver) }
            receiverRegistered = false
        }
    }

    private fun registerPermReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(ACTION_USB_PERM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(permReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(permReceiver, filter)
        }
        receiverRegistered = true
    }
}
