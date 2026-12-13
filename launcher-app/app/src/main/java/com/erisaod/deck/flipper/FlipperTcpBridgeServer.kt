/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * Localhost-only (127.0.0.1:4242) JSON-line bridge exposing the Android app's connected
 * Flipper Zero (BLE GATT or userspace USB-OTG) to Kali NetHunter chroot CLI tools (`flipperctl.py`),
 * eliminating the need for `cdc-acm.ko` inside Kali chroot!
 */
class FlipperTcpBridgeServer(
    private val scope: CoroutineScope,
    private val handler: suspend (JSONObject) -> JSONObject,
    private val onClientCountChanged: (Int) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val clientCount = AtomicInteger(0)

    val isRunning: Boolean get() = serverSocket != null && serverSocket?.isClosed == false

    fun start(port: Int = 4242): Result<Int> = runCatching {
        stop()
        val ss = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                handleClient(client)
            }
        }
        ss.localPort
    }

    private fun handleClient(socket: Socket) {
        scope.launch(Dispatchers.IO) {
            onClientCountChanged(clientCount.incrementAndGet())
            try {
                socket.use { s ->
                    val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                    val writer = BufferedWriter(OutputStreamWriter(s.getOutputStream()))
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (trimmed.isEmpty()) continue
                        val resp = try {
                            val req = JSONObject(trimmed)
                            handler(req)
                        } catch (e: Exception) {
                            JSONObject().put("ok", false).put("error", e.message ?: "Bad JSON request")
                        }
                        writer.write(resp.toString())
                        writer.write("\n")
                        writer.flush()
                    }
                }
            } finally {
                onClientCountChanged(clientCount.decrementAndGet().coerceAtLeast(0))
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientCount.set(0)
        onClientCountChanged(0)
    }

    companion object {
        fun okJson(data: Any? = null): JSONObject = JSONObject().apply {
            put("ok", true)
            if (data != null) put("data", data)
        }

        fun listToJsonArray(items: List<JSONObject>): JSONArray = JSONArray().apply {
            items.forEach { put(it) }
        }
    }
}
