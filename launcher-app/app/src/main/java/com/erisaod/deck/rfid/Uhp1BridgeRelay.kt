/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

/**
 * Native Android USB-C Dual-CDC (VCP1) `UHP1` ASCII-Hex UDP/60000 Relay for `eris_rfid`'s
 * `uhppoted.fap` Flipper Zero app.
 *
 * Implements the exact UHP1 line protocol from `eris_rfid/src/net/net_bridge_proto.c`:
 *   Flipper -> Host: `PING`, `TX <ip> <port> <bcast> <timeout_ms> <hex>`, `POLL <timeout_ms>`
 *   Host -> Flipper: `PONG <ip> <info>`, `RX <src_ip> <src_port> <hex>`, `END <count>`, `ERR <msg>`
 */
class Uhp1BridgeRelay(
    private val context: Context,
    private val scope: CoroutineScope,
    private val udpClient: UhppoteUdpClient,
    private val onLog: (String) -> Unit,
    private val onRunningChanged: (Boolean) -> Unit
) {
    companion object {
        const val FLIPPER_VID = 0x0483
        const val FLIPPER_PID = 0x5740

        fun hexEncode(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        fun hexDecode(hex: String): ByteArray? {
            val clean = hex.trim()
            if (clean.isEmpty() || clean.length % 2 != 0) return null
            val out = ByteArray(clean.length / 2)
            for (i in out.indices) {
                val b = clean.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
                out[i] = b.toByte()
            }
            return out
        }

        /**
         * Pure UHP1 line processor (host JVM unit-testable without Android Context / USB hardware).
         */
        fun processUhp1Line(
            line: String,
            localIp: String,
            udpClient: UhppoteUdpClient,
            udpSock: DatagramSocket? = null
        ): List<String> {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return emptyList()

            if (trimmed == "PING") {
                val tag = if (udpClient.simulatorMode) "ERIS_AOD-Sim-${udpClient.simulator.serial}" else "ERIS_AOD-LAN-Relay"
                return listOf("PONG $localIp $tag")
            }

            if (trimmed.startsWith("POLL ")) {
                val timeoutMs = trimmed.split(' ').getOrNull(1)?.toIntOrNull()?.coerceIn(50, 2000) ?: 200
                if (udpClient.simulatorMode || udpSock == null) return listOf("END 0")
                return try {
                    udpSock.soTimeout = timeoutMs
                    val buf = ByteArray(256)
                    val dp = DatagramPacket(buf, buf.size)
                    udpSock.receive(dp)
                    val data = buf.copyOf(dp.length)
                    listOf("RX ${dp.address.hostAddress} ${dp.port} ${hexEncode(data)}", "END 1")
                } catch (_: SocketTimeoutException) {
                    listOf("END 0")
                }
            }

            if (trimmed.startsWith("TX ")) {
                val parts = trimmed.split(Regex("\\s+"))
                if (parts.size != 6) return listOf("ERR Bad TX syntax")
                val destIp = parts[1]
                val destPort = parts[2].toIntOrNull() ?: return listOf("ERR Invalid port")
                val bcast = (parts[3].toIntOrNull() ?: 0) != 0
                val timeoutMs = parts[4].toIntOrNull()?.coerceIn(50, 5000) ?: 1000
                val payload = hexDecode(parts[5]) ?: return listOf("ERR Invalid hex")

                if (udpClient.simulatorMode) {
                    val rsp = udpClient.simulator.handlePacket(payload)
                    return if (rsp != null) {
                        listOf("RX ${udpClient.simulator.ipString} 60000 ${hexEncode(rsp)}", "END 1")
                    } else {
                        listOf("END 0")
                    }
                }

                if (udpSock == null) return listOf("ERR UDP socket unavailable")
                return try {
                    udpSock.broadcast = true
                    udpSock.send(DatagramPacket(payload, payload.size, InetAddress.getByName(destIp), destPort))
                    val outLines = mutableListOf<String>()
                    val deadline = System.currentTimeMillis() + timeoutMs
                    val rxBuf = ByteArray(256)
                    var count = 0
                    while (true) {
                        val rem = (deadline - System.currentTimeMillis()).toInt()
                        if (rem <= 0) break
                        udpSock.soTimeout = rem
                        try {
                            val dp = DatagramPacket(rxBuf, rxBuf.size)
                            udpSock.receive(dp)
                            count++
                            outLines += "RX ${dp.address.hostAddress} ${dp.port} ${hexEncode(rxBuf.copyOf(dp.length))}"
                            if (!bcast) break
                        } catch (_: SocketTimeoutException) {
                            break
                        }
                    }
                    outLines += "END $count"
                    outLines
                } catch (e: Exception) {
                    listOf("ERR ${e.message ?: "UDP error"}")
                }
            }

            return listOf("ERR Unknown command")
        }
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private var conn: UsbDeviceConnection? = null
    private var claimedIfaces = mutableListOf<UsbInterface>()
    private var relayJob: Job? = null

    val isRunning: Boolean get() = relayJob?.isActive == true

    fun processCommandLine(line: String, localIp: String, udpSock: DatagramSocket? = null): List<String> =
        processUhp1Line(line, localIp, udpClient, udpSock)

    fun startUsbDualCdcRelay(localIp: String): Boolean {
        stop()
        val mgr = usbManager ?: run {
            onLog("[UHP1] USB Host unavailable")
            return false
        }
        val dev = mgr.deviceList.values.firstOrNull { it.vendorId == FLIPPER_VID && it.productId == FLIPPER_PID }
        if (dev == null) {
            onLog("[UHP1] No Flipper Zero attached on USB-C OTG")
            return false
        }
        if (!mgr.hasPermission(dev)) {
            onLog("[UHP1] Connect Flipper USB in FZ tab once to grant USB permission")
            return false
        }

        // Flipper Dual-CDC exposes VCP0 (interfaces 0/1) and VCP1 (interfaces 2/3 when uhppoted.fap is in USB-CDC mode).
        // Pick the LAST CDC Data interface so we attach to VCP1 (or VCP0 if single-CDC).
        val cdcDataIfaces = mutableListOf<UsbInterface>()
        for (i in 0 until dev.interfaceCount) {
            val intf = dev.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA) {
                cdcDataIfaces += intf
            }
        }
        val dataIf = cdcDataIfaces.lastOrNull()
        if (dataIf == null) {
            onLog("[UHP1] No CDC Data interface on Flipper (open uhppoted.fap -> USB-C Dual-CDC)")
            return false
        }

        val connection = mgr.openDevice(dev) ?: run {
            onLog("[UHP1] Failed to open Flipper USB device")
            return false
        }
        if (!connection.claimInterface(dataIf, true)) {
            connection.close()
            onLog("[UHP1] Could not claim VCP${cdcDataIfaces.size - 1} interface")
            return false
        }
        claimedIfaces.add(dataIf)

        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until dataIf.endpointCount) {
            val ep = dataIf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
            }
        }
        if (epIn == null || epOut == null) {
            stop()
            onLog("[UHP1] Missing bulk endpoints on CDC data interface")
            return false
        }

        // Configure 115200 8N1 + DTR/RTS on companion control interface (dataIf.id - 1)
        val ctrlId = (dataIf.id - 1).coerceAtLeast(0)
        val lineCoding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0x00, 0x00, 0x08)
        connection.controlTransfer(0x21, 0x20, 0, ctrlId, lineCoding, lineCoding.size, 500)
        connection.controlTransfer(0x21, 0x22, 0x03, ctrlId, null, 0, 500)

        conn = connection
        onRunningChanged(true)
        onLog("[UHP1] Relay UP on Flipper VCP${cdcDataIfaces.size - 1} (${if (udpClient.simulatorMode) "SIMULATOR" else "LAN UDP/60000"})")

        relayJob = scope.launch(Dispatchers.IO) {
            val udpSock = runCatching { DatagramSocket().apply { broadcast = true } }.getOrNull()
            val rxBuf = ByteArray(1024)
            val lineBuf = StringBuilder()
            try {
                while (isActive) {
                    val n = connection.bulkTransfer(epIn, rxBuf, rxBuf.size, 200)
                    if (n > 0) {
                        val text = String(rxBuf, 0, n, StandardCharsets.UTF_8)
                        lineBuf.append(text)
                        while (true) {
                            val nl = lineBuf.indexOf("\n")
                            if (nl == -1) break
                            val cmdLine = lineBuf.substring(0, nl).trim()
                            lineBuf.delete(0, nl + 1)
                            if (cmdLine.isNotEmpty()) {
                                val responses = processCommandLine(cmdLine, localIp, udpSock)
                                for (r in responses) {
                                    val bytes = (r + "\n").toByteArray(StandardCharsets.UTF_8)
                                    connection.bulkTransfer(epOut, bytes, bytes.size, 1000)
                                }
                                onLog("[UHP1] ${cmdLine.take(36)} -> ${responses.lastOrNull().orEmpty()}")
                            }
                        }
                    }
                }
            } finally {
                runCatching { udpSock?.close() }
                onRunningChanged(false)
            }
        }
        return true
    }

    fun stop() {
        relayJob?.cancel()
        relayJob = null
        claimedIfaces.forEach { runCatching { conn?.releaseInterface(it) } }
        claimedIfaces.clear()
        runCatching { conn?.close() }
        conn = null
        onRunningChanged(false)
    }
}
