/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Native Android LAN UDP/60000 client + Broadcast Discovery + Live Event Push Listener (UDP/60001)
 * with built-in offline [VirtualUhppoteSimulator] mode.
 */
class UhppoteUdpClient(
    val simulator: VirtualUhppoteSimulator = VirtualUhppoteSimulator()
) {
    @Volatile
    var simulatorMode: Boolean = false

    private var listenerSocket: DatagramSocket? = null
    private var listenerJob: Job? = null

    val isListeningEvents: Boolean get() = listenerSocket != null && listenerSocket?.isClosed == false

    suspend fun discoverControllers(
        broadcastIp: String = "255.255.255.255",
        port: Int = UhppoteProtocol.DEFAULT_PORT,
        timeoutMs: Int = 1800
    ): List<UhppoteProtocol.ControllerInfo> = withContext(Dispatchers.IO) {
        val req = UhppoteProtocol.encodeGetController(0L)
        if (simulatorMode) {
            val rsp = simulator.handlePacket(req) ?: return@withContext emptyList()
            return@withContext listOfNotNull(UhppoteProtocol.decodeGetController(rsp, simulator.ipString))
        }

        val found = linkedMapOf<Long, UhppoteProtocol.ControllerInfo>()
        runCatching {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.reuseAddress = true
                val target = InetAddress.getByName(broadcastIp)
                sock.send(DatagramPacket(req, req.size, target, port))

                val deadline = System.currentTimeMillis() + timeoutMs
                val rxBuf = ByteArray(256)
                while (true) {
                    val rem = (deadline - System.currentTimeMillis()).toInt()
                    if (rem <= 0) break
                    sock.soTimeout = rem
                    try {
                        val dp = DatagramPacket(rxBuf, rxBuf.size)
                        sock.receive(dp)
                        if (dp.length == UhppoteProtocol.PACKET_SIZE) {
                            val slice = rxBuf.copyOf(UhppoteProtocol.PACKET_SIZE)
                            val info = UhppoteProtocol.decodeGetController(slice, dp.address.hostAddress.orEmpty())
                            if (info != null) {
                                found[info.controller] = info
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        break
                    }
                }
            }
        }
        found.values.toList()
    }

    suspend fun sendReceive(
        packet: ByteArray,
        destIp: String = "255.255.255.255",
        port: Int = UhppoteProtocol.DEFAULT_PORT,
        timeoutMs: Int = 1800,
        expectReply: Boolean = true
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (simulatorMode) {
            return@withContext simulator.handlePacket(packet)
        }
        runCatching {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = timeoutMs
                val target = InetAddress.getByName(destIp)
                sock.send(DatagramPacket(packet, packet.size, target, port))
                if (!expectReply) return@use null
                val rxBuf = ByteArray(256)
                val dp = DatagramPacket(rxBuf, rxBuf.size)
                sock.receive(dp)
                if (dp.length == UhppoteProtocol.PACKET_SIZE) rxBuf.copyOf(UhppoteProtocol.PACKET_SIZE) else null
            }
        }.getOrNull()
    }

    fun startEventListener(
        scope: CoroutineScope,
        bindPort: Int = 60001,
        onEvent: (srcIp: String, status: UhppoteProtocol.ControllerStatus) -> Unit
    ): Result<Int> = runCatching {
        stopEventListener()
        val sock = DatagramSocket(bindPort).apply {
            reuseAddress = true
            soTimeout = 500
        }
        listenerSocket = sock
        listenerJob = scope.launch(Dispatchers.IO) {
            val rxBuf = ByteArray(256)
            while (isActive && !sock.isClosed) {
                try {
                    val dp = DatagramPacket(rxBuf, rxBuf.size)
                    sock.receive(dp)
                    if (dp.length == UhppoteProtocol.PACKET_SIZE) {
                        val parsed = UhppoteProtocol.decodeListenEvent(rxBuf.copyOf(UhppoteProtocol.PACKET_SIZE))
                        if (parsed != null) {
                            onEvent(dp.address.hostAddress.orEmpty(), parsed)
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // loop
                } catch (_: Exception) {
                    break
                }
            }
        }
        sock.localPort
    }

    fun stopEventListener() {
        listenerJob?.cancel()
        listenerJob = null
        runCatching { listenerSocket?.close() }
        listenerSocket = null
    }
}
