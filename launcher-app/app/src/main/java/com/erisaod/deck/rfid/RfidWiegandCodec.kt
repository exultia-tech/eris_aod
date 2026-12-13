/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

/**
 * Native Kotlin port of `eris_rfid/src/reader/rfid_bridge.c` and `wiegand_gpio.c`
 * plus Flipper Zero `.rfid` file parser & generator and Titan Slim NFC UID conversion.
 */
object RfidWiegandCodec {

    enum class CardNumberFormat(val label: String) {
        W26_RAW24("W26 Raw24"),
        W26_UHPPOTE("W26 FC*100k"),
        W34_RAW32("W34 32-bit")
    }

    data class ScannedCardInfo(
        val source: String,
        val rawBytes: ByteArray,
        val facilityCode: Int,
        val cardId: Int,
        val raw24: Long,
        val uhppoteW26: Long,
        val raw32: Long,
        val parityOk: Boolean = true
    ) {
        fun numberFor(fmt: CardNumberFormat): Long = when (fmt) {
            CardNumberFormat.W26_RAW24 -> raw24
            CardNumberFormat.W26_UHPPOTE -> uhppoteW26
            CardNumberFormat.W34_RAW32 -> raw32
        }

        val rawHex: String get() = rawBytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ScannedCardInfo) return false
            return source == other.source && rawBytes.contentEquals(other.rawBytes) &&
                facilityCode == other.facilityCode && cardId == other.cardId &&
                raw24 == other.raw24 && uhppoteW26 == other.uhppoteW26 &&
                raw32 == other.raw32 && parityOk == other.parityOk
        }

        override fun hashCode(): Int =
            listOf(source, rawBytes.contentHashCode(), facilityCode, cardId, raw24, uhppoteW26, raw32, parityOk).hashCode()
    }

    fun decodeRawBytes(source: String, data: ByteArray): ScannedCardInfo {
        if (data.isEmpty()) {
            return ScannedCardInfo(source, ByteArray(0), 0, 0, 0, 0, 0, true)
        }
        val fc: Int
        val cn: Int
        val raw24: Long
        val raw32: Long

        when {
            data.size >= 4 -> {
                val base = data.size - 4
                val b0 = data[base].toLong() and 0xFFL
                val b1 = data[base + 1].toLong() and 0xFFL
                val b2 = data[base + 2].toLong() and 0xFFL
                val b3 = data[base + 3].toLong() and 0xFFL
                raw32 = (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
                fc = b1.toInt()
                cn = ((b2 shl 8) or b3).toInt()
                raw24 = ((fc.toLong() shl 16) or cn.toLong()) and 0x00FFFFFFL
            }
            data.size == 3 -> {
                fc = data[0].toInt() and 0xFF
                cn = ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
                raw24 = ((fc.toLong() shl 16) or cn.toLong()) and 0x00FFFFFFL
                raw32 = raw24
            }
            data.size == 2 -> {
                fc = 0
                cn = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                raw24 = cn.toLong()
                raw32 = cn.toLong()
            }
            else -> {
                fc = 0
                cn = data[0].toInt() and 0xFF
                raw24 = cn.toLong()
                raw32 = cn.toLong()
            }
        }
        val uhppoteW26 = fc.toLong() * 100000L + cn.toLong()
        return ScannedCardInfo(source, data.copyOf(), fc, cn, raw24, uhppoteW26, raw32, true)
    }

    fun fromWiegand26(fc: Int, cn: Int, parityOk: Boolean = true): ScannedCardInfo {
        val f = fc and 0xFF
        val c = cn and 0xFFFF
        val raw = byteArrayOf(f.toByte(), ((c ushr 8) and 0xFF).toByte(), (c and 0xFF).toByte())
        val raw24 = ((f.toLong() shl 16) or c.toLong()) and 0x00FFFFFFL
        return ScannedCardInfo("Wiegand-26", raw, f, c, raw24, f.toLong() * 100000L + c.toLong(), raw24, parityOk)
    }

    fun fromWiegand34(raw32: Long, parityOk: Boolean = true): ScannedCardInfo {
        val v = raw32 and 0xFFFFFFFFL
        val raw = byteArrayOf(
            ((v ushr 24) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            (v and 0xFF).toByte()
        )
        val fc = ((v ushr 16) and 0xFF).toInt()
        val cn = (v and 0xFFFF).toInt()
        return ScannedCardInfo("Wiegand-34", raw, fc, cn, v and 0x00FFFFFFL, fc.toLong() * 100000L + cn.toLong(), v, parityOk)
    }

    // --- Wiegand-26 & Wiegand-34 Parity Codec (1:1 with wiegand_gpio.c) ---

    fun encodeWiegand26(facilityCode: Int, cardId: Int): Long {
        val data24 = (((facilityCode and 0xFF).toLong() shl 16) or (cardId and 0xFFFF).toLong()) and 0x00FFFFFFL
        val evenBit = if ((java.lang.Long.bitCount((data24 ushr 12) and 0xFFFL) and 1) != 0) 1L else 0L
        val oddBit = if ((java.lang.Long.bitCount(data24 and 0xFFFL) and 1) != 0) 0L else 1L
        return (evenBit shl 25) or (data24 shl 1) or oddBit
    }

    fun decodeWiegand26(bits26: Long): Triple<Int, Int, Boolean> {
        val data24 = (bits26 ushr 1) and 0x00FFFFFFL
        val rxEven = (bits26 ushr 25) and 1L
        val rxOdd = bits26 and 1L
        val calcEven = if ((java.lang.Long.bitCount((data24 ushr 12) and 0xFFFL) and 1) != 0) 1L else 0L
        val calcOdd = if ((java.lang.Long.bitCount(data24 and 0xFFFL) and 1) != 0) 0L else 1L
        val fc = ((data24 ushr 16) and 0xFFL).toInt()
        val cn = (data24 and 0xFFFFL).toInt()
        return Triple(fc, cn, rxEven == calcEven && rxOdd == calcOdd)
    }

    fun encodeWiegand34(raw32: Long): Long {
        val v = raw32 and 0xFFFFFFFFL
        val evenBit = if ((java.lang.Long.bitCount((v ushr 16) and 0xFFFFL) and 1) != 0) 1L else 0L
        val oddBit = if ((java.lang.Long.bitCount(v and 0xFFFFL) and 1) != 0) 0L else 1L
        return (evenBit shl 33) or (v shl 1) or oddBit
    }

    fun decodeWiegand34(bits34: Long): Pair<Long, Boolean> {
        val data32 = (bits34 ushr 1) and 0xFFFFFFFFL
        val rxEven = (bits34 ushr 33) and 1L
        val rxOdd = bits34 and 1L
        val calcEven = if ((java.lang.Long.bitCount((data32 ushr 16) and 0xFFFFL) and 1) != 0) 1L else 0L
        val calcOdd = if ((java.lang.Long.bitCount(data32 and 0xFFFFL) and 1) != 0) 0L else 1L
        return data32 to (rxEven == calcEven && rxOdd == calcOdd)
    }

    // --- Flipper Zero `.rfid` File Parser & Generator ---

    fun parseFlipperRfidFile(content: String): ScannedCardInfo? {
        var keyType = "RFID"
        var dataHex = ""
        for (line in content.lineSequence()) {
            val trimmed = line.trim()
            val colon = trimmed.indexOf(':')
            if (colon <= 0) continue
            val k = trimmed.substring(0, colon).trim().lowercase()
            val v = trimmed.substring(colon + 1).trim()
            when (k) {
                "key type" -> keyType = v
                "data" -> dataHex = v
            }
        }
        val bytes = dataHex.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .mapNotNull { it.toIntOrNull(16)?.toByte() }
            .toByteArray()
        if (bytes.isEmpty()) return null
        return decodeRawBytes(keyType, bytes)
    }

    fun generateFlipperH10301File(facilityCode: Int, cardId: Int): String {
        val b0 = facilityCode and 0xFF
        val b1 = (cardId ushr 8) and 0xFF
        val b2 = cardId and 0xFF
        return buildString {
            appendLine("Filetype: Flipper RFID key")
            appendLine("Version: 1")
            appendLine("# Generated by ERIS_AOD // REV 1 (UHPPOTE W26 -> H10301)")
            appendLine("Key type: H10301")
            appendLine("Data: %02X %02X %02X".format(b0, b1, b2))
        }
    }

    fun generateFlipperEm4100File(raw32: Long): String {
        val v = raw32 and 0xFFFFFFFFL
        return buildString {
            appendLine("Filetype: Flipper RFID key")
            appendLine("Version: 1")
            appendLine("# Generated by ERIS_AOD // REV 1 (UHPPOTE -> EM4100)")
            appendLine("Key type: EM4100")
            appendLine(
                "Data: 00 %02X %02X %02X %02X".format(
                    ((v ushr 24) and 0xFF).toInt(),
                    ((v ushr 16) and 0xFF).toInt(),
                    ((v ushr 8) and 0xFF).toInt(),
                    (v and 0xFF).toInt()
                )
            )
        }
    }
}
