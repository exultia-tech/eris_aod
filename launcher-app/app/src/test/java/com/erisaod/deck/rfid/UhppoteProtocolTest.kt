/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UhppoteProtocolTest {

    private val CTRL = 405419896L // 0x182A3778

    @Test
    fun `all core UHPPOTE request encoders match golden wire layout`() {
        val getCtrl = UhppoteProtocol.encodeGetController(CTRL)
        assertEquals(64, getCtrl.size)
        assertEquals(0x17.toByte(), getCtrl[0])
        assertEquals(0x94.toByte(), getCtrl[1])
        assertEquals(0x78.toByte(), getCtrl[4])
        assertEquals(0x37.toByte(), getCtrl[5])
        assertEquals(0x2A.toByte(), getCtrl[6])
        assertEquals(0x18.toByte(), getCtrl[7])

        val setIp = UhppoteProtocol.encodeSetIp(CTRL, "192.168.1.100", "255.255.255.0", "192.168.1.1")
        assertEquals(0x96.toByte(), setIp[1])
        assertEquals(0x55.toByte(), setIp[20])
        assertEquals(0xAA.toByte(), setIp[21])
        assertEquals(0xAA.toByte(), setIp[22])
        assertEquals(0x55.toByte(), setIp[23])

        val dt = UhppoteProtocol.UDateTime(2026, 12, 5, 14, 35, 59, true)
        val setTime = UhppoteProtocol.encodeSetTime(CTRL, dt)
        assertEquals(0x20.toByte(), setTime[8])
        assertEquals(0x26.toByte(), setTime[9])
        assertEquals(0x12.toByte(), setTime[10])
        assertEquals(0x05.toByte(), setTime[11])
        assertEquals(0x14.toByte(), setTime[12])
        assertEquals(0x35.toByte(), setTime[13])
        assertEquals(0x59.toByte(), setTime[14])

        val decTime = UhppoteProtocol.decodeSetTime(setTime)
        assertNotNull(decTime)
        assertEquals(CTRL, decTime!!.first)
        assertEquals(2026, decTime.second.year)
        assertEquals(59, decTime.second.second)

        val setLis = UhppoteProtocol.encodeSetListener(CTRL, "192.168.1.50", 60001, 15)
        assertEquals(0x90.toByte(), setLis[1])
        assertEquals(0x61.toByte(), setLis[12])
        assertEquals(0xEA.toByte(), setLis[13])
        assertEquals(15.toByte(), setLis[14])

        val card = UhppoteProtocol.CardRecord(
            controller = CTRL,
            cardNumber = 8165538L,
            startDate = UhppoteProtocol.UDate(2025, 1, 1, true),
            endDate = UhppoteProtocol.UDate(2029, 12, 31, true),
            doors = listOf(1, 0, 29, 1),
            pin = 7531,
            firstCardMask = 0x05
        )
        val putCard = UhppoteProtocol.encodePutCard(CTRL, card)
        putCard[1] = UhppoteProtocol.CMD_GET_CARD.toByte()
        val decCard = UhppoteProtocol.decodeGetCard(putCard)!!
        assertEquals(8165538L, decCard.cardNumber)
        assertEquals(7531, decCard.pin)
        assertEquals(listOf(1, 0, 29, 1), decCard.doors)
        assertEquals(0x05, decCard.firstCardMask)

        val fc = UhppoteProtocol.FirstCardConfig(
            door = 1,
            startTime = UhppoteProtocol.UHHmm(8, 0, true),
            endTime = UhppoteProtocol.UHHmm(17, 30, true),
            activeMode = UhppoteProtocol.DOOR_NORMALLY_OPEN,
            inactiveMode = UhppoteProtocol.DOOR_FIRSTCARD_ONLY,
            weekdays = listOf(true, true, true, true, true, false, false)
        )
        val fcPkt = UhppoteProtocol.encodeSetFirstCard(CTRL, fc)
        assertNotNull(fcPkt)
        assertEquals(1.toByte(), fcPkt!![11]) // NORMALLY_OPEN -> wire 1
        assertEquals(3.toByte(), fcPkt[14])   // FIRSTCARD_ONLY -> wire 3
    }

    @Test
    fun `v6_62 SOM 0x19 is rejected by getStatus and accepted by listenEvent`() {
        val pkt = ByteArray(64)
        pkt[0] = 0x19
        pkt[1] = 0x20
        pkt[4] = 0x78; pkt[5] = 0x37; pkt[6] = 0x2A; pkt[7] = 0x18
        pkt[8] = 42
        pkt[12] = 1; pkt[13] = 1; pkt[14] = 2; pkt[15] = 1
        pkt[28] = 1; pkt[49] = 0x03; pkt[50] = 0x01
        pkt[37] = 0x09; pkt[38] = 0x15; pkt[39] = 0x31
        pkt[51] = 0x26; pkt[52] = 0x12; pkt[53] = 0x05

        assertNull(UhppoteProtocol.decodeGetStatus(pkt))
        val ev = UhppoteProtocol.decodeListenEvent(pkt)
        assertNotNull(ev)
        assertEquals(CTRL, ev!!.controller)
        assertEquals(42L, ev.eventIndex)
        assertTrue(ev.doorOpen[0])
        assertTrue(ev.fireAlarm)
        assertTrue(ev.isRelayUnlocked(1) && ev.isRelayUnlocked(2))
    }

    @Test
    fun `virtual UT0311-L04 simulator handles full discovery, open door, card CRUD, and UHP1 relay`() {
        val sim = VirtualUhppoteSimulator(serial = CTRL)
        val ctrlRsp = sim.handlePacket(UhppoteProtocol.encodeGetController(0L))!!
        val info = UhppoteProtocol.decodeGetController(ctrlRsp)!!
        assertEquals(CTRL, info.controller)
        assertEquals("v8.92", info.versionText)

        // Open door 2 -> logs event with reason 44 (Remote Open)
        val openRsp = sim.handlePacket(UhppoteProtocol.encodeOpenDoor(CTRL, 2))!!
        assertTrue(UhppoteProtocol.decodeBoolReply(openRsp, UhppoteProtocol.CMD_OPEN_DOOR)!!.second)

        val stRsp = sim.handlePacket(UhppoteProtocol.encodeGetStatus(CTRL))!!
        val st = UhppoteProtocol.decodeGetStatus(stRsp)!!
        assertEquals(44, st.eventReason)
        assertEquals(2, st.eventDoor)

        // Put + Get + Delete card
        val newCard = UhppoteProtocol.CardRecord(
            controller = CTRL,
            cardNumber = 12345678L,
            startDate = UhppoteProtocol.UDate(2025, 1, 1, true),
            endDate = UhppoteProtocol.UDate(2030, 12, 31, true),
            doors = listOf(1, 1, 1, 1),
            pin = 4321
        )
        assertTrue(UhppoteProtocol.decodeBoolReply(sim.handlePacket(UhppoteProtocol.encodePutCard(CTRL, newCard))!!, UhppoteProtocol.CMD_PUT_CARD)!!.second)
        val fetched = UhppoteProtocol.decodeGetCard(sim.handlePacket(UhppoteProtocol.encodeGetCard(CTRL, 12345678L))!!)!!
        assertEquals(12345678L, fetched.cardNumber)
        assertEquals(4321, fetched.pin)

        assertTrue(UhppoteProtocol.decodeBoolReply(sim.handlePacket(UhppoteProtocol.encodeDeleteCard(CTRL, 12345678L))!!, UhppoteProtocol.CMD_DELETE_CARD)!!.second)
        val afterDel = UhppoteProtocol.decodeGetCard(sim.handlePacket(UhppoteProtocol.encodeGetCard(CTRL, 12345678L))!!)!!
        assertEquals(0L, afterDel.cardNumber)
    }

    @Test
    fun `rfid and wiegand 26 and 34 parity codec and Flipper rfid file roundtrip`() {
        val bits26 = RfidWiegandCodec.encodeWiegand26(124, 39074)
        val (fc, cn, ok26) = RfidWiegandCodec.decodeWiegand26(bits26)
        assertEquals(124, fc)
        assertEquals(39074, cn)
        assertTrue(ok26)

        // Flip a parity bit -> must flag parity failure
        val (_, _, bad26) = RfidWiegandCodec.decodeWiegand26(bits26 xor 1L)
        assertFalse(bad26)

        val bits34 = RfidWiegandCodec.encodeWiegand34(0x12345678L)
        val (raw32, ok34) = RfidWiegandCodec.decodeWiegand34(bits34)
        assertEquals(0x12345678L, raw32)
        assertTrue(ok34)

        val rfidFile = RfidWiegandCodec.generateFlipperH10301File(124, 39074)
        val parsed = RfidWiegandCodec.parseFlipperRfidFile(rfidFile)!!
        assertEquals("H10301", parsed.source)
        assertEquals(124, parsed.facilityCode)
        assertEquals(39074, parsed.cardId)
        assertEquals(8165538L, parsed.raw24)
        assertEquals(12439074L, parsed.uhppoteW26)
        assertArrayEquals(byteArrayOf(0x7C, 0x98.toByte(), 0xA2.toByte()), parsed.rawBytes)
    }

    @Test
    fun `UHP1 line protocol handles PING, POLL, and TX against virtual simulator`() {
        val client = UhppoteUdpClient().apply { simulatorMode = true }
        val pong = Uhp1BridgeRelay.processUhp1Line("PING", "10.0.0.5", client)
        assertEquals(1, pong.size)
        assertTrue(pong[0].startsWith("PONG 10.0.0.5 ERIS_AOD-Sim-"))

        val poll = Uhp1BridgeRelay.processUhp1Line("POLL 100", "10.0.0.5", client)
        assertEquals(listOf("END 0"), poll)

        val reqHex = Uhp1BridgeRelay.hexEncode(UhppoteProtocol.encodeGetController(0L))
        val txRsp = Uhp1BridgeRelay.processUhp1Line("TX 255.255.255.255 60000 1 500 $reqHex", "10.0.0.5", client)
        assertEquals(2, txRsp.size)
        assertTrue(txRsp[0].startsWith("RX ${client.simulator.ipString} 60000 "))
        assertEquals("END 1", txRsp[1])

        val rxBytes = Uhp1BridgeRelay.hexDecode(txRsp[0].split(' ')[3])!!
        val info = UhppoteProtocol.decodeGetController(rxBytes)!!
        assertEquals(client.simulator.serial, info.controller)

        val bad = Uhp1BridgeRelay.processUhp1Line("TX bad", "10.0.0.5", client)
        assertTrue(bad[0].startsWith("ERR "))
    }
}
