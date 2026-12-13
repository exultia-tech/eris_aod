/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.erisaod.deck.model.FlipperDiscoveredDevice
import com.erisaod.deck.model.FlipperTransportMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native Android BLE GATT Serial Transport for Flipper Zero.
 * UUIDs verified directly against `flipperzero-firmware/targets/f7/ble_glue/services/serial_service_uuid.inc`.
 */
@SuppressLint("MissingPermission")
class FlipperBleTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onBytesReceived: (ByteArray) -> Unit,
    private val onStateChanged: (connected: Boolean, deviceName: String, status: String) -> Unit
) {
    companion object {
        val UUID_SERIAL_SERVICE: UUID = UUID.fromString("8fe5b3d5-2e7f-4a98-2a48-7acc60fe0000")
        val UUID_CHAR_TX: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e61fe0000")
        val UUID_CHAR_RX: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e62fe0000")
        val UUID_CHAR_FLOW_CTRL: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e63fe0000")
        val UUID_CHAR_RPC_STATUS: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e64fe0000")
        val UUID_CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private val FLIPPER_ADV_PREFIXES = setOf("00003080", "00003081", "00003082", "00003083")
    }

    private val btManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btManager?.adapter

    private var activeGatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var flowChar: BluetoothGattCharacteristic? = null
    private var rpcStatusChar: BluetoothGattCharacteristic? = null

    private var scanCallback: ScanCallback? = null
    private var mtuPayload = 20
    private val flowCredits = AtomicInteger(1024)
    private val writeSignal = Channel<Unit>(Channel.CONFLATED)
    private val descriptorQueue = ArrayDeque<Pair<BluetoothGattCharacteristic, ByteArray>>()

    fun startScan(onDiscovered: (FlipperDiscoveredDevice) -> Unit): Result<Unit> {
        val adapter = btAdapter ?: return Result.failure(IllegalStateException("Bluetooth unavailable"))
        if (!adapter.isEnabled) return Result.failure(IllegalStateException("Bluetooth is OFF"))
        val scanner = adapter.bluetoothLeScanner
            ?: return Result.failure(IllegalStateException("BLE Scanner unavailable"))

        stopScan()

        // Also surface already-bonded Flippers immediately
        runCatching {
            adapter.bondedDevices?.forEach { dev ->
                val name = dev.name.orEmpty()
                if (name.contains("Flipper", ignoreCase = true)) {
                    onDiscovered(
                        FlipperDiscoveredDevice(
                            name = name,
                            address = dev.address,
                            transport = FlipperTransportMode.BLE_RPC,
                            rssi = 0
                        )
                    )
                }
            }
        }

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = dev.name ?: result.scanRecord?.deviceName ?: ""
                val svcUuids = result.scanRecord?.serviceUuids.orEmpty()
                val matchesUuid = svcUuids.any { u ->
                    val prefix = u.uuid.toString().lowercase().take(8)
                    prefix in FLIPPER_ADV_PREFIXES
                }
                if (matchesUuid || name.contains("Flipper", ignoreCase = true)) {
                    onDiscovered(
                        FlipperDiscoveredDevice(
                            name = name.ifBlank { "Flipper (${dev.address.takeLast(5)})" },
                            address = dev.address,
                            transport = FlipperTransportMode.BLE_RPC,
                            rssi = result.rssi
                        )
                    )
                }
            }
        }
        scanCallback = cb
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        return runCatching {
            scanner.startScan(null, settings, cb)
        }
    }

    fun stopScan() {
        val cb = scanCallback ?: return
        runCatching { btAdapter?.bluetoothLeScanner?.stopScan(cb) }
        scanCallback = null
    }

    fun connect(address: String) {
        stopScan()
        disconnect()
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            onStateChanged(false, "Disconnected", "Bluetooth adapter disabled")
            return
        }
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            onStateChanged(false, "Disconnected", "Invalid BLE address: $address")
            return
        }
        val name = device.name ?: "Flipper Zero"
        onStateChanged(false, name, "Connecting BLE GATT to $name...")
        activeGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        runCatching { activeGatt?.disconnect() }
        runCatching { activeGatt?.close() }
        activeGatt = null
        rxChar = null
        txChar = null
        flowChar = null
        rpcStatusChar = null
        descriptorQueue.clear()
    }

    fun send(bytes: ByteArray): Boolean {
        val gatt = activeGatt ?: return false
        val rx = rxChar ?: return false
        scope.launch(Dispatchers.IO) {
            var offset = 0
            while (offset < bytes.size) {
                val chunkLen = minOf(mtuPayload, bytes.size - offset)
                val chunk = bytes.copyOfRange(offset, offset + chunkLen)
                writeCharacteristicCompat(gatt, rx, chunk)
                flowCredits.addAndGet(-chunkLen)
                offset += chunkLen
                writeSignal.tryReceive()
                // Brief pacing for STM32WB BLE GATT buffer
                kotlinx.coroutines.delay(14)
            }
        }
        return true
    }

    fun resetRpcSession() {
        val gatt = activeGatt ?: return
        val statusChar = rpcStatusChar ?: return
        writeCharacteristicCompat(gatt, statusChar, byteArrayOf(0, 0, 0, 0))
    }

    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        data: ByteArray
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            char.value = data
            @Suppress("DEPRECATION")
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
    }

    private fun writeNextDescriptor(gatt: BluetoothGatt) {
        val next = descriptorQueue.removeFirstOrNull()
        if (next == null) {
            val name = gatt.device.name ?: "Flipper Zero"
            onStateChanged(true, name, "BLE RPC ready (MTU payload ${mtuPayload}B)")
            return
        }
        val (char, descVal) = next
        gatt.setCharacteristicNotification(char, true)
        val cccd = char.getDescriptor(UUID_CCCD)
        if (cccd != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, descVal)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = descVal
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
        } else {
            writeNextDescriptor(gatt)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val name = gatt.device.name ?: "Flipper Zero"
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                onStateChanged(false, name, "Connected — negotiating MTU 512...")
                if (!gatt.requestMtu(512)) {
                    gatt.discoverServices()
                }
            } else {
                disconnect()
                onStateChanged(false, "Not Connected", "BLE disconnected (status=$status)")
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            mtuPayload = (mtu - 3).coerceIn(20, 509)
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStateChanged(false, gatt.device.name ?: "Flipper", "Service discovery failed ($status)")
                return
            }
            val svc = gatt.getService(UUID_SERIAL_SERVICE)
            if (svc == null) {
                onStateChanged(false, gatt.device.name ?: "Flipper", "Flipper Serial Service not found")
                return
            }
            txChar = svc.getCharacteristic(UUID_CHAR_TX)
            rxChar = svc.getCharacteristic(UUID_CHAR_RX)
            flowChar = svc.getCharacteristic(UUID_CHAR_FLOW_CTRL)
            rpcStatusChar = svc.getCharacteristic(UUID_CHAR_RPC_STATUS)

            descriptorQueue.clear()
            txChar?.let { descriptorQueue.addLast(it to BluetoothGattDescriptor.ENABLE_INDICATION_VALUE) }
            flowChar?.let { descriptorQueue.addLast(it to BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
            rpcStatusChar?.let { descriptorQueue.addLast(it to BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
            writeNextDescriptor(gatt)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            writeNextDescriptor(gatt)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            writeSignal.trySend(Unit)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleCharData(characteristic.uuid, value)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleCharData(characteristic.uuid, characteristic.value ?: return)
        }

        private fun handleCharData(uuid: UUID, value: ByteArray) {
            when (uuid) {
                UUID_CHAR_TX -> onBytesReceived(value)
                UUID_CHAR_FLOW_CTRL -> {
                    if (value.size >= 4) {
                        val credits = ByteBuffer.wrap(value, 0, 4).order(ByteOrder.BIG_ENDIAN).int
                        flowCredits.set(credits.coerceAtLeast(64))
                    }
                }
            }
        }
    }
}
