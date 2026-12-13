/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipperProtoCodecTest {

    @Test
    fun `varint roundtrip across multi-byte lengths`() {
        val values = listOf(0L, 1L, 127L, 128L, 300L, 1024L, 16384L, 65535L)
        for (v in values) {
            val out = java.io.ByteArrayOutputStream()
            FlipperProtoCodec.writeVarint(out, v)
            val decoded = FlipperProtoCodec.readVarint(out.toByteArray(), 0)
            assertEquals(v, decoded?.first)
            assertEquals(out.size(), decoded?.second)
        }
    }

    @Test
    fun `stream frame decoder reassembles fragmented BLE chunks`() {
        val f1 = FlipperProtoCodec.buildPing(7, byteArrayOf(1, 2, 3, 4))
        val f2 = FlipperProtoCodec.buildAppStart(8, "Sub-GHz", "/ext/subghz/gate.sub")
        val combined = f1 + f2

        val decoder = FlipperProtoCodec.StreamFrameDecoder()
        val received = mutableListOf<ByteArray>()
        // Feed 3 bytes at a time (simulating small BLE notifications)
        var i = 0
        while (i < combined.size) {
            val end = minOf(i + 3, combined.size)
            received += decoder.feed(combined.copyOfRange(i, end))
            i = end
        }
        assertEquals(2, received.size)

        val m1 = FlipperProtoCodec.decodeMain(received[0])
        assertEquals(7, m1.commandId)
        assertEquals(FlipperProtoCodec.MAIN_SYSTEM_PING_REQ, m1.contentField)

        val m2 = FlipperProtoCodec.decodeMain(received[1])
        assertEquals(8, m2.commandId)
        assertEquals(FlipperProtoCodec.MAIN_APP_START_REQ, m2.contentField)
    }

    @Test
    fun `oled 128x64 vertical page pixel mapping matches Flipper XBM layout`() {
        val frame = ByteArray(1024)
        // Set pixel (x=5, y=0) -> page 0, byte 5, bit 0
        frame[5] = 0x01
        // Set pixel (x=127, y=63) -> page 7 (7*128=896), byte 1023, bit 7
        frame[1023] = 0x80.toByte()

        assertTrue(FlipperProtoCodec.isOledPixelSet(frame, 5, 0))
        assertFalse(FlipperProtoCodec.isOledPixelSet(frame, 5, 1))
        assertTrue(FlipperProtoCodec.isOledPixelSet(frame, 127, 63))
        assertFalse(FlipperProtoCodec.isOledPixelSet(frame, 126, 63))
    }

    @Test
    fun `storage write chunk encodes has_next flag accurately`() {
        val framed = FlipperProtoCodec.buildStorageWriteChunk(
            cmdId = 42,
            path = "/ext/badusb/test.txt",
            chunk = "STRING hi".toByteArray(),
            hasNext = true
        )
        val decoder = FlipperProtoCodec.StreamFrameDecoder()
        val msgs = decoder.feed(framed)
        assertEquals(1, msgs.size)
        val main = FlipperProtoCodec.decodeMain(msgs[0])
        assertEquals(42, main.commandId)
        assertTrue(main.hasNext)
        assertEquals(FlipperProtoCodec.MAIN_STORAGE_WRITE_REQ, main.contentField)
    }

    @Test
    fun `gpio and gui input frames encode expected wire fields`() {
        val decoder = FlipperProtoCodec.StreamFrameDecoder()
        val inputMsg = decoder.feed(
            FlipperProtoCodec.buildSendInput(12, FlipperProtoCodec.KEY_OK, FlipperProtoCodec.INPUT_SHORT)
        ).first()
        val decoded = FlipperProtoCodec.decodeMain(inputMsg)
        assertEquals(12, decoded.commandId)
        assertEquals(FlipperProtoCodec.MAIN_GUI_SEND_INPUT_REQ, decoded.contentField)

        val otgMsg = decoder.feed(FlipperProtoCodec.buildGpioSetOtgMode(13, true)).first()
        val decodedOtg = FlipperProtoCodec.decodeMain(otgMsg)
        assertEquals(13, decodedOtg.commandId)
        assertEquals(FlipperProtoCodec.MAIN_GPIO_SET_OTG_MODE, decodedOtg.contentField)
        assertTrue(FlipperProtoCodec.decodeGpioOtgMode(decodedOtg.contentBytes))
    }

    @Test
    fun `key value decode extracts device info strings`() {
        // Wire: field 1 ("hardware_name"), field 2 ("MyFlipper")
        val raw = byteArrayOf(
            0x0A, 13, *("hardware_name".toByteArray()),
            0x12, 9, *("MyFlipper".toByteArray())
        )
        val (k, v) = FlipperProtoCodec.decodeKeyValue(raw)
        assertEquals("hardware_name", k)
        assertEquals("MyFlipper", v)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0), ByteArray(8))
    }
}
