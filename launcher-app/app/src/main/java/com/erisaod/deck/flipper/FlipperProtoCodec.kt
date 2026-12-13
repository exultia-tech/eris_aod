/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Zero-dependency Proto3 wire codec matching Flipper Zero's official RPC definitions
 * (`assets/protobuf/{flipper,system,storage,app,gui,gpio,desktop}.proto`).
 *
 * All frames on BLE Serial Service & USB `start_rpc_session` are length-delimited:
 * `[varint32 byte_length][PB.Main serialized bytes]`.
 */
object FlipperProtoCodec {

    // PB.Main field numbers from assets/protobuf/flipper.proto
    const val MAIN_COMMAND_ID = 1
    const val MAIN_COMMAND_STATUS = 2
    const val MAIN_HAS_NEXT = 3
    const val MAIN_EMPTY = 4
    const val MAIN_SYSTEM_PING_REQ = 5
    const val MAIN_SYSTEM_PING_RESP = 6
    const val MAIN_STORAGE_LIST_REQ = 7
    const val MAIN_STORAGE_LIST_RESP = 8
    const val MAIN_STORAGE_READ_REQ = 9
    const val MAIN_STORAGE_READ_RESP = 10
    const val MAIN_STORAGE_WRITE_REQ = 11
    const val MAIN_STORAGE_DELETE_REQ = 12
    const val MAIN_STORAGE_MKDIR_REQ = 13
    const val MAIN_APP_START_REQ = 16
    const val MAIN_STOP_SESSION = 19
    const val MAIN_GUI_START_STREAM_REQ = 20
    const val MAIN_GUI_STOP_STREAM_REQ = 21
    const val MAIN_GUI_SCREEN_FRAME = 22
    const val MAIN_GUI_SEND_INPUT_REQ = 23
    const val MAIN_STORAGE_INFO_REQ = 28
    const val MAIN_STORAGE_INFO_RESP = 29
    const val MAIN_SYSTEM_REBOOT_REQ = 31
    const val MAIN_SYSTEM_DEVICE_INFO_REQ = 32
    const val MAIN_SYSTEM_DEVICE_INFO_RESP = 33
    const val MAIN_SYSTEM_SET_DATETIME_REQ = 37
    const val MAIN_SYSTEM_PLAY_ALERT_REQ = 38
    const val MAIN_SYSTEM_POWER_INFO_REQ = 44
    const val MAIN_SYSTEM_POWER_INFO_RESP = 45
    const val MAIN_APP_EXIT_REQ = 47
    const val MAIN_APP_LOAD_FILE_REQ = 48
    const val MAIN_APP_BUTTON_PRESS_RELEASE_REQ = 75
    const val MAIN_GPIO_SET_PIN_MODE = 51
    const val MAIN_GPIO_SET_INPUT_PULL = 52
    const val MAIN_GPIO_READ_PIN = 55
    const val MAIN_GPIO_READ_PIN_RESP = 56
    const val MAIN_GPIO_WRITE_PIN = 57
    const val MAIN_DESKTOP_UNLOCK_REQ = 67
    const val MAIN_GPIO_GET_OTG_MODE = 72
    const val MAIN_GPIO_GET_OTG_MODE_RESP = 73
    const val MAIN_GPIO_SET_OTG_MODE = 74

    // PB_Gui.InputKey enum
    const val KEY_UP = 0
    const val KEY_DOWN = 1
    const val KEY_RIGHT = 2
    const val KEY_LEFT = 3
    const val KEY_OK = 4
    const val KEY_BACK = 5

    // PB_Gui.InputType enum
    const val INPUT_PRESS = 0
    const val INPUT_RELEASE = 1
    const val INPUT_SHORT = 2
    const val INPUT_LONG = 3
    const val INPUT_REPEAT = 4

    // PB_System.RebootRequest.RebootMode
    const val REBOOT_OS = 0
    const val REBOOT_DFU = 1
    const val REBOOT_UPDATE = 2

    data class DecodedMain(
        val commandId: Int = 0,
        val commandStatus: Int = 0,
        val hasNext: Boolean = false,
        val contentField: Int = 0,
        val contentBytes: ByteArray = ByteArray(0)
    )

    data class StorageFileEntry(
        val isDir: Boolean,
        val name: String,
        val size: Long,
        val data: ByteArray = ByteArray(0)
    )

    data class ScreenFrame(
        val data: ByteArray,
        val orientation: Int
    )

    // --- Framing (varint32 length-prefixed Protobuf messages) ---

    fun frameMessage(payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 5)
        writeVarint(out, payload.size.toLong())
        out.write(payload)
        return out.toByteArray()
    }

    class StreamFrameDecoder {
        private var buffer = ByteArray(0)

        fun feed(chunk: ByteArray): List<ByteArray> {
            if (chunk.isEmpty()) return emptyList()
            val combined = ByteArray(buffer.size + chunk.size)
            System.arraycopy(buffer, 0, combined, 0, buffer.size)
            System.arraycopy(chunk, 0, combined, buffer.size, chunk.size)
            buffer = combined

            val frames = mutableListOf<ByteArray>()
            var offset = 0
            while (offset < buffer.size) {
                val (len, afterVarint) = readVarint(buffer, offset) ?: break
                val msgLen = len.toInt()
                if (msgLen < 0 || msgLen > 2 * 1024 * 1024) {
                    // Corrupted framing; reset stream buffer
                    buffer = ByteArray(0)
                    return frames
                }
                if (afterVarint + msgLen > buffer.size) break
                frames += buffer.copyOfRange(afterVarint, afterVarint + msgLen)
                offset = afterVarint + msgLen
            }
            buffer = if (offset >= buffer.size) ByteArray(0) else buffer.copyOfRange(offset, buffer.size)
            return frames
        }

        fun reset() {
            buffer = ByteArray(0)
        }
    }

    // --- High-level Request Builders (returns length-delimited framed bytes) ---

    fun buildPing(cmdId: Int, data: ByteArray = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())): ByteArray {
        val inner = ByteArrayOutputStream()
        writeBytesField(inner, 1, data)
        return wrapMain(cmdId, MAIN_SYSTEM_PING_REQ, inner.toByteArray())
    }

    fun buildDeviceInfo(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_SYSTEM_DEVICE_INFO_REQ, ByteArray(0))

    fun buildPowerInfo(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_SYSTEM_POWER_INFO_REQ, ByteArray(0))

    fun buildPlayAlert(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_SYSTEM_PLAY_ALERT_REQ, ByteArray(0))

    fun buildUnlockDesktop(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_DESKTOP_UNLOCK_REQ, ByteArray(0))

    fun buildReboot(cmdId: Int, mode: Int = REBOOT_OS): ByteArray {
        val inner = ByteArrayOutputStream()
        if (mode != 0) writeVarintField(inner, 1, mode.toLong())
        return wrapMain(cmdId, MAIN_SYSTEM_REBOOT_REQ, inner.toByteArray())
    }

    fun buildSetDateTime(
        cmdId: Int,
        hour: Int,
        minute: Int,
        second: Int,
        day: Int,
        month: Int,
        year: Int,
        weekday: Int
    ): ByteArray {
        val dt = ByteArrayOutputStream()
        if (hour != 0) writeVarintField(dt, 1, hour.toLong())
        if (minute != 0) writeVarintField(dt, 2, minute.toLong())
        if (second != 0) writeVarintField(dt, 3, second.toLong())
        if (day != 0) writeVarintField(dt, 4, day.toLong())
        if (month != 0) writeVarintField(dt, 5, month.toLong())
        if (year != 0) writeVarintField(dt, 6, year.toLong())
        if (weekday != 0) writeVarintField(dt, 7, weekday.toLong())

        val req = ByteArrayOutputStream()
        writeBytesField(req, 1, dt.toByteArray())
        return wrapMain(cmdId, MAIN_SYSTEM_SET_DATETIME_REQ, req.toByteArray())
    }

    fun buildStartScreenStream(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_GUI_START_STREAM_REQ, ByteArray(0))

    fun buildStopScreenStream(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_GUI_STOP_STREAM_REQ, ByteArray(0))

    fun buildSendInput(cmdId: Int, key: Int, type: Int): ByteArray {
        val inner = ByteArrayOutputStream()
        if (key != 0) writeVarintField(inner, 1, key.toLong())
        if (type != 0) writeVarintField(inner, 2, type.toLong())
        return wrapMain(cmdId, MAIN_GUI_SEND_INPUT_REQ, inner.toByteArray())
    }

    fun buildStorageInfo(cmdId: Int, path: String = "/ext"): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        return wrapMain(cmdId, MAIN_STORAGE_INFO_REQ, inner.toByteArray())
    }

    fun buildStorageList(cmdId: Int, path: String): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        return wrapMain(cmdId, MAIN_STORAGE_LIST_REQ, inner.toByteArray())
    }

    fun buildStorageRead(cmdId: Int, path: String): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        return wrapMain(cmdId, MAIN_STORAGE_READ_REQ, inner.toByteArray())
    }

    fun buildStorageWriteChunk(cmdId: Int, path: String, chunk: ByteArray, hasNext: Boolean): ByteArray {
        val fileMsg = ByteArrayOutputStream()
        writeBytesField(fileMsg, 4, chunk) // PB_Storage.File.data = 4
        val req = ByteArrayOutputStream()
        writeStringField(req, 1, path)
        writeBytesField(req, 2, fileMsg.toByteArray())
        return wrapMain(cmdId, MAIN_STORAGE_WRITE_REQ, req.toByteArray(), hasNext = hasNext)
    }

    fun buildStorageDelete(cmdId: Int, path: String, recursive: Boolean = false): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        if (recursive) writeVarintField(inner, 2, 1L)
        return wrapMain(cmdId, MAIN_STORAGE_DELETE_REQ, inner.toByteArray())
    }

    fun buildStorageMkdir(cmdId: Int, path: String): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        return wrapMain(cmdId, MAIN_STORAGE_MKDIR_REQ, inner.toByteArray())
    }

    fun buildAppStart(cmdId: Int, appName: String, args: String = ""): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, appName)
        if (args.isNotEmpty()) writeStringField(inner, 2, args)
        return wrapMain(cmdId, MAIN_APP_START_REQ, inner.toByteArray())
    }

    fun buildAppExit(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_APP_EXIT_REQ, ByteArray(0))

    fun buildAppLoadFile(cmdId: Int, path: String): ByteArray {
        val inner = ByteArrayOutputStream()
        writeStringField(inner, 1, path)
        return wrapMain(cmdId, MAIN_APP_LOAD_FILE_REQ, inner.toByteArray())
    }

    fun buildAppButtonPressRelease(cmdId: Int, args: String = "", index: Int = 0): ByteArray {
        val inner = ByteArrayOutputStream()
        if (args.isNotEmpty()) writeStringField(inner, 1, args)
        if (index != 0) writeVarintField(inner, 2, index.toLong())
        return wrapMain(cmdId, MAIN_APP_BUTTON_PRESS_RELEASE_REQ, inner.toByteArray())
    }

    fun buildGpioSetPinMode(cmdId: Int, pin: Int, isInput: Boolean): ByteArray {
        val inner = ByteArrayOutputStream()
        if (pin != 0) writeVarintField(inner, 1, pin.toLong())
        if (isInput) writeVarintField(inner, 2, 1L) // OUTPUT=0, INPUT=1
        return wrapMain(cmdId, MAIN_GPIO_SET_PIN_MODE, inner.toByteArray())
    }

    fun buildGpioWritePin(cmdId: Int, pin: Int, high: Boolean): ByteArray {
        val inner = ByteArrayOutputStream()
        if (pin != 0) writeVarintField(inner, 1, pin.toLong())
        if (high) writeVarintField(inner, 2, 1L)
        return wrapMain(cmdId, MAIN_GPIO_WRITE_PIN, inner.toByteArray())
    }

    fun buildGpioReadPin(cmdId: Int, pin: Int): ByteArray {
        val inner = ByteArrayOutputStream()
        if (pin != 0) writeVarintField(inner, 1, pin.toLong())
        return wrapMain(cmdId, MAIN_GPIO_READ_PIN, inner.toByteArray())
    }

    fun buildGpioSetOtgMode(cmdId: Int, enabled: Boolean): ByteArray {
        val inner = ByteArrayOutputStream()
        if (enabled) writeVarintField(inner, 1, 1L) // OFF=0, ON=1
        return wrapMain(cmdId, MAIN_GPIO_SET_OTG_MODE, inner.toByteArray())
    }

    fun buildGpioGetOtgMode(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_GPIO_GET_OTG_MODE, ByteArray(0))

    fun buildStopSession(cmdId: Int): ByteArray = wrapMain(cmdId, MAIN_STOP_SESSION, ByteArray(0))

    private fun wrapMain(cmdId: Int, contentField: Int, contentBytes: ByteArray, hasNext: Boolean = false): ByteArray {
        val main = ByteArrayOutputStream()
        if (cmdId != 0) writeVarintField(main, MAIN_COMMAND_ID, cmdId.toLong())
        if (hasNext) writeVarintField(main, MAIN_HAS_NEXT, 1L)
        writeBytesField(main, contentField, contentBytes)
        return frameMessage(main.toByteArray())
    }

    // --- Response Decoders ---

    fun decodeMain(bytes: ByteArray): DecodedMain {
        var cmdId = 0
        var status = 0
        var hasNext = false
        var contentField = 0
        var contentBytes = ByteArray(0)

        forEachField(bytes) { fieldNum, wireType, varintVal, lenBytes ->
            when (fieldNum) {
                MAIN_COMMAND_ID -> cmdId = varintVal.toInt()
                MAIN_COMMAND_STATUS -> status = varintVal.toInt()
                MAIN_HAS_NEXT -> hasNext = varintVal != 0L
                else -> if (wireType == 2 && lenBytes != null) {
                    contentField = fieldNum
                    contentBytes = lenBytes
                }
            }
        }
        return DecodedMain(cmdId, status, hasNext, contentField, contentBytes)
    }

    fun decodeKeyValue(bytes: ByteArray): Pair<String, String> {
        var k = ""
        var v = ""
        forEachField(bytes) { fieldNum, wireType, _, lenBytes ->
            if (wireType == 2 && lenBytes != null) {
                when (fieldNum) {
                    1 -> k = String(lenBytes, StandardCharsets.UTF_8)
                    2 -> v = String(lenBytes, StandardCharsets.UTF_8)
                }
            }
        }
        return k to v
    }

    fun decodeStorageInfo(bytes: ByteArray): Pair<Long, Long> {
        var total = 0L
        var free = 0L
        forEachField(bytes) { fieldNum, wireType, varintVal, _ ->
            if (wireType == 0) {
                when (fieldNum) {
                    1 -> total = varintVal
                    2 -> free = varintVal
                }
            }
        }
        return total to free
    }

    fun decodeStorageList(bytes: ByteArray): List<StorageFileEntry> {
        val list = mutableListOf<StorageFileEntry>()
        forEachField(bytes) { fieldNum, wireType, _, lenBytes ->
            if (fieldNum == 1 && wireType == 2 && lenBytes != null) {
                list += decodeStorageFile(lenBytes)
            }
        }
        return list
    }

    fun decodeStorageRead(bytes: ByteArray): StorageFileEntry? {
        var entry: StorageFileEntry? = null
        forEachField(bytes) { fieldNum, wireType, _, lenBytes ->
            if (fieldNum == 1 && wireType == 2 && lenBytes != null) {
                entry = decodeStorageFile(lenBytes)
            }
        }
        return entry
    }

    private fun decodeStorageFile(bytes: ByteArray): StorageFileEntry {
        var isDir = false
        var name = ""
        var size = 0L
        var data = ByteArray(0)
        forEachField(bytes) { fieldNum, wireType, varintVal, lenBytes ->
            when (fieldNum) {
                1 -> if (wireType == 0) isDir = varintVal == 1L
                2 -> if (wireType == 2 && lenBytes != null) name = String(lenBytes, StandardCharsets.UTF_8)
                3 -> if (wireType == 0) size = varintVal
                4 -> if (wireType == 2 && lenBytes != null) data = lenBytes
            }
        }
        return StorageFileEntry(isDir, name, size, data)
    }

    fun decodeScreenFrame(bytes: ByteArray): ScreenFrame {
        var data = ByteArray(0)
        var orientation = 0
        forEachField(bytes) { fieldNum, wireType, varintVal, lenBytes ->
            when (fieldNum) {
                1 -> if (wireType == 2 && lenBytes != null) data = lenBytes
                2 -> if (wireType == 0) orientation = varintVal.toInt()
            }
        }
        return ScreenFrame(data, orientation)
    }

    fun decodeGpioReadPin(bytes: ByteArray): Int {
        var value = 0
        forEachField(bytes) { fieldNum, wireType, varintVal, _ ->
            if (fieldNum == 2 && wireType == 0) value = varintVal.toInt()
        }
        return value
    }

    fun decodeGpioOtgMode(bytes: ByteArray): Boolean {
        var enabled = false
        forEachField(bytes) { fieldNum, wireType, varintVal, _ ->
            if (fieldNum == 1 && wireType == 0) enabled = varintVal == 1L
        }
        return enabled
    }

    /**
     * Decodes Flipper Zero's 128x64 1-bit vertical-page OLED framebuffer (1024 bytes).
     * Bit `(y and 7)` of byte `(y / 8) * 128 + x` is 1 when pixel `(x, y)` is active (dark ink on orange OLED).
     */
    fun isOledPixelSet(frameData: ByteArray, x: Int, y: Int): Boolean {
        if (x !in 0..127 || y !in 0..63) return false
        val idx = (y / 8) * 128 + x
        if (idx >= frameData.size) return false
        val mask = 1 shl (y and 7)
        return (frameData[idx].toInt() and mask) != 0
    }

    // --- Low-level Proto3 Wire Primitives ---

    private fun writeTag(out: ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
        writeVarint(out, ((fieldNumber shl 3) or wireType).toLong())
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNumber: Int, value: Long) {
        writeTag(out, fieldNumber, 0)
        writeVarint(out, value)
    }

    private fun writeBytesField(out: ByteArrayOutputStream, fieldNumber: Int, bytes: ByteArray) {
        writeTag(out, fieldNumber, 2)
        writeVarint(out, bytes.size.toLong())
        out.write(bytes)
    }

    private fun writeStringField(out: ByteArrayOutputStream, fieldNumber: Int, str: String) {
        writeBytesField(out, fieldNumber, str.toByteArray(StandardCharsets.UTF_8))
    }

    fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write((v and 0x7F).toInt())
    }

    fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int>? {
        var shift = 0
        var result = 0L
        var pos = start
        while (pos < buf.size && shift < 64) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return result to pos
            }
            shift += 7
        }
        return null
    }

    private inline fun forEachField(
        buf: ByteArray,
        visitor: (fieldNum: Int, wireType: Int, varintVal: Long, lenBytes: ByteArray?) -> Unit
    ) {
        var pos = 0
        while (pos < buf.size) {
            val (tag, nextPos) = readVarint(buf, pos) ?: break
            pos = nextPos
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when (wireType) {
                0 -> {
                    val (v, p2) = readVarint(buf, pos) ?: break
                    pos = p2
                    visitor(fieldNum, wireType, v, null)
                }
                1 -> {
                    if (pos + 8 > buf.size) break
                    pos += 8
                }
                2 -> {
                    val (lenLong, p2) = readVarint(buf, pos) ?: break
                    val len = lenLong.toInt()
                    if (len < 0 || p2 + len > buf.size) break
                    val slice = buf.copyOfRange(p2, p2 + len)
                    pos = p2 + len
                    visitor(fieldNum, wireType, 0L, slice)
                }
                5 -> {
                    if (pos + 4 > buf.size) break
                    pos += 4
                }
                else -> break
            }
        }
    }
}
