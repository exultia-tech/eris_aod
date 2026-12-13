/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

import java.util.Calendar

/**
 * Native Kotlin port of `eris_rfid/companion/usb_udp_bridge.py`'s `VirtualUhppoteController`:
 * In-memory UHPPOTE UT0311-L04 controller speaking the exact 64-byte protocol for instant
 * offline testing, workflow validation, and UHP1 Flipper bridge desk testing.
 */
class VirtualUhppoteSimulator(
    val serial: Long = 405419896L,
    ip: String = "192.168.1.100",
    mask: String = "255.255.255.0",
    gw: String = "192.168.1.1"
) {
    private var ipBytes = UhppoteProtocol.parseIpv4(ip)
    private var maskBytes = UhppoteProtocol.parseIpv4(mask)
    private var gwBytes = UhppoteProtocol.parseIpv4(gw)
    private val macBytes = byteArrayOf(0x00, 0x12, 0x23, 0x34, 0x45, 0x56)

    val ipString: String get() = UhppoteProtocol.formatIpv4(ipBytes, 0)

    private val cards = linkedMapOf<Long, UhppoteProtocol.CardRecord>(
        8165538L to UhppoteProtocol.CardRecord(
            controller = serial,
            cardNumber = 8165538L,
            startDate = UhppoteProtocol.UDate(2025, 1, 1, true),
            endDate = UhppoteProtocol.UDate(2029, 12, 31, true),
            doors = listOf(1, 1, 0, 0),
            pin = 1234,
            firstCardMask = 0
        ),
        10058400L to UhppoteProtocol.CardRecord(
            controller = serial,
            cardNumber = 10058400L,
            startDate = UhppoteProtocol.UDate(2025, 1, 1, true),
            endDate = UhppoteProtocol.UDate(2099, 12, 31, true),
            doors = listOf(1, 1, 1, 1),
            pin = 0,
            firstCardMask = 0
        )
    )

    private val doors = mutableMapOf(
        1 to (UhppoteProtocol.DOOR_CONTROLLED to 5),
        2 to (UhppoteProtocol.DOOR_CONTROLLED to 5),
        3 to (UhppoteProtocol.DOOR_CONTROLLED to 5),
        4 to (UhppoteProtocol.DOOR_CONTROLLED to 5)
    )

    private var listenerIp = byteArrayOf(0, 0, 0, 0)
    private var listenerPort = 0
    private var listenerInterval = 0
    private var antipassback = 0
    private var specialEvents = false
    private var eventIndex = 1L
    private var timeOffsetMs = 0L

    private val events = mutableListOf(
        UhppoteProtocol.AccessEvent(
            controller = serial,
            index = 1L,
            eventType = 1,
            granted = true,
            door = 1,
            direction = 1,
            card = 8165538L,
            timestamp = nowDateTime(),
            reason = 1
        )
    )

    private fun nowDateTime(): UhppoteProtocol.UDateTime {
        val cal = Calendar.getInstance()
        cal.timeInMillis = System.currentTimeMillis() + timeOffsetMs
        return UhppoteProtocol.UDateTime(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            second = cal.get(Calendar.SECOND),
            valid = true
        )
    }

    @Synchronized
    fun handlePacket(pkt: ByteArray): ByteArray? {
        if (pkt.size != UhppoteProtocol.PACKET_SIZE || pkt[0] != UhppoteProtocol.SOM) return null
        val cmd = pkt[1].toInt() and 0xFF
        val target = UhppoteProtocol.unpackU32Le(pkt, 4)
        if (cmd != UhppoteProtocol.CMD_GET_CONTROLLER && target != serial) return null
        if (cmd == UhppoteProtocol.CMD_GET_CONTROLLER && target != 0L && target != serial) return null

        val rsp = ByteArray(UhppoteProtocol.PACKET_SIZE)
        rsp[0] = UhppoteProtocol.SOM
        rsp[1] = cmd.toByte()
        packU32(rsp, 4, serial)

        when (cmd) {
            UhppoteProtocol.CMD_GET_CONTROLLER -> {
                System.arraycopy(ipBytes, 0, rsp, 8, 4)
                System.arraycopy(maskBytes, 0, rsp, 12, 4)
                System.arraycopy(gwBytes, 0, rsp, 16, 4)
                System.arraycopy(macBytes, 0, rsp, 20, 6)
                rsp[26] = 0x08
                rsp[27] = 0x92.toByte() // v8.92
                packDate(rsp, 28, UhppoteProtocol.UDate(2025, 1, 15, true))
                return rsp
            }
            UhppoteProtocol.CMD_SET_IPV4 -> {
                if (UhppoteProtocol.unpackU32Le(pkt, 20) == UhppoteProtocol.MAGIC_WORD) {
                    ipBytes = pkt.copyOfRange(8, 12)
                    maskBytes = pkt.copyOfRange(12, 16)
                    gwBytes = pkt.copyOfRange(16, 20)
                }
                return null // UHPPOTE set-ip sends no reply
            }
            UhppoteProtocol.CMD_GET_STATUS -> {
                val now = nowDateTime()
                val ev = events.lastOrNull()
                if (ev != null) {
                    packU32(rsp, 8, ev.index)
                    rsp[12] = ev.eventType.toByte()
                    rsp[13] = if (ev.granted) 1 else 0
                    rsp[14] = ev.door.toByte()
                    rsp[15] = ev.direction.toByte()
                    packU32(rsp, 16, ev.card)
                    packDateTime(rsp, 20, ev.timestamp)
                    rsp[27] = ev.reason.toByte()
                }
                rsp[37] = UhppoteProtocol.toBcd(now.hour)
                rsp[38] = UhppoteProtocol.toBcd(now.minute)
                rsp[39] = UhppoteProtocol.toBcd(now.second)
                rsp[51] = UhppoteProtocol.toBcd(now.year % 100)
                rsp[52] = UhppoteProtocol.toBcd(now.month)
                rsp[53] = UhppoteProtocol.toBcd(now.day)
                return rsp
            }
            UhppoteProtocol.CMD_GET_TIME -> {
                packDateTime(rsp, 8, nowDateTime())
                return rsp
            }
            UhppoteProtocol.CMD_SET_TIME -> {
                val parsed = UhppoteProtocol.decodeSetTime(pkt)?.second
                if (parsed != null && parsed.valid) {
                    val cal = Calendar.getInstance()
                    cal.set(parsed.year, parsed.month - 1, parsed.day, parsed.hour, parsed.minute, parsed.second)
                    timeOffsetMs = cal.timeInMillis - System.currentTimeMillis()
                }
                packDateTime(rsp, 8, nowDateTime())
                return rsp
            }
            UhppoteProtocol.CMD_OPEN_DOOR -> {
                val door = pkt[8].toInt() and 0xFF
                val ok = door in 1..4
                rsp[8] = if (ok) 1 else 0
                if (ok) {
                    events += UhppoteProtocol.AccessEvent(
                        controller = serial,
                        index = events.size + 1L,
                        eventType = 2,
                        granted = true,
                        door = door,
                        direction = 1,
                        card = 0L,
                        timestamp = nowDateTime(),
                        reason = 44 // Remote Open
                    )
                }
                return rsp
            }
            UhppoteProtocol.CMD_GET_CARDS -> {
                packU32(rsp, 8, cards.size.toLong())
                return rsp
            }
            UhppoteProtocol.CMD_GET_CARD -> {
                val num = UhppoteProtocol.unpackU32Le(pkt, 8)
                cards[num]?.let { fillCard(rsp, it) }
                return rsp
            }
            UhppoteProtocol.CMD_GET_CARD_AT_INDEX -> {
                val idx = UhppoteProtocol.unpackU32Le(pkt, 8).toInt()
                val keys = cards.keys.sorted()
                if (idx in 1..keys.size) {
                    cards[keys[idx - 1]]?.let { fillCard(rsp, it) }
                }
                return rsp
            }
            UhppoteProtocol.CMD_PUT_CARD -> {
                val tmp = pkt.copyOf()
                tmp[1] = UhppoteProtocol.CMD_GET_CARD.toByte()
                val decoded = UhppoteProtocol.decodeGetCard(tmp)
                if (decoded != null) {
                    cards[decoded.cardNumber] = decoded.copy(controller = serial)
                    rsp[8] = 1
                }
                return rsp
            }
            UhppoteProtocol.CMD_DELETE_CARD -> {
                val num = UhppoteProtocol.unpackU32Le(pkt, 8)
                cards.remove(num)
                rsp[8] = 1
                return rsp
            }
            UhppoteProtocol.CMD_DELETE_ALL_CARDS -> {
                if (UhppoteProtocol.unpackU32Le(pkt, 8) == UhppoteProtocol.MAGIC_WORD) {
                    cards.clear()
                    rsp[8] = 1
                }
                return rsp
            }
            UhppoteProtocol.CMD_GET_DOOR -> {
                val door = pkt[8].toInt() and 0xFF
                val (mode, delay) = doors[door] ?: (UhppoteProtocol.DOOR_CONTROLLED to 5)
                rsp[8] = door.toByte()
                rsp[9] = mode.toByte()
                rsp[10] = delay.toByte()
                return rsp
            }
            UhppoteProtocol.CMD_SET_DOOR -> {
                val door = pkt[8].toInt() and 0xFF
                val mode = pkt[9].toInt() and 0xFF
                val delay = pkt[10].toInt() and 0xFF
                if (door in 1..4) doors[door] = mode to delay
                rsp[8] = door.toByte()
                rsp[9] = mode.toByte()
                rsp[10] = delay.toByte()
                return rsp
            }
            UhppoteProtocol.CMD_GET_LISTENER -> {
                System.arraycopy(listenerIp, 0, rsp, 8, 4)
                rsp[12] = (listenerPort and 0xFF).toByte()
                rsp[13] = ((listenerPort ushr 8) and 0xFF).toByte()
                rsp[14] = listenerInterval.toByte()
                return rsp
            }
            UhppoteProtocol.CMD_SET_LISTENER -> {
                listenerIp = pkt.copyOfRange(8, 12)
                listenerPort = UhppoteProtocol.unpackU16Le(pkt, 12)
                listenerInterval = pkt[14].toInt() and 0xFF
                rsp[8] = 1
                return rsp
            }
            UhppoteProtocol.CMD_GET_ANTIPASSBACK -> {
                rsp[8] = antipassback.toByte()
                return rsp
            }
            UhppoteProtocol.CMD_SET_ANTIPASSBACK -> {
                antipassback = pkt[8].toInt() and 0xFF
                rsp[8] = 1
                return rsp
            }
            UhppoteProtocol.CMD_GET_EVENT -> {
                val idx = UhppoteProtocol.unpackU32Le(pkt, 8)
                val ev = when {
                    idx == 0xFFFFFFFFL -> events.lastOrNull()
                    idx == 0L -> events.firstOrNull()
                    else -> events.firstOrNull { it.index == idx }
                }
                if (ev != null) {
                    packU32(rsp, 8, ev.index)
                    rsp[12] = ev.eventType.toByte()
                    rsp[13] = if (ev.granted) 1 else 0
                    rsp[14] = ev.door.toByte()
                    rsp[15] = ev.direction.toByte()
                    packU32(rsp, 16, ev.card)
                    packDateTime(rsp, 20, ev.timestamp)
                    rsp[27] = ev.reason.toByte()
                }
                return rsp
            }
            UhppoteProtocol.CMD_GET_EVENT_INDEX -> {
                packU32(rsp, 8, eventIndex)
                return rsp
            }
            UhppoteProtocol.CMD_SET_EVENT_INDEX -> {
                if (UhppoteProtocol.unpackU32Le(pkt, 12) == UhppoteProtocol.MAGIC_WORD) {
                    eventIndex = UhppoteProtocol.unpackU32Le(pkt, 8)
                    rsp[8] = 1
                }
                return rsp
            }
            UhppoteProtocol.CMD_RECORD_SPECIAL_EVENTS -> {
                specialEvents = pkt[8].toInt() != 0
                rsp[8] = 1
                return rsp
            }
            UhppoteProtocol.CMD_RESTORE_DEFAULTS -> {
                if (UhppoteProtocol.unpackU32Le(pkt, 8) == UhppoteProtocol.MAGIC_WORD) {
                    for (d in 1..4) doors[d] = UhppoteProtocol.DOOR_CONTROLLED to 5
                    antipassback = 0
                    rsp[8] = 1
                }
                return rsp
            }
            else -> {
                rsp[8] = 1
                return rsp
            }
        }
    }

    private fun fillCard(rsp: ByteArray, rec: UhppoteProtocol.CardRecord) {
        packU32(rsp, 8, rec.cardNumber)
        packDate(rsp, 12, rec.startDate)
        packDate(rsp, 16, rec.endDate)
        for (i in 0..3) rsp[20 + i] = rec.doors.getOrElse(i) { 0 }.toByte()
        rsp[24] = (rec.pin and 0xFF).toByte()
        rsp[25] = ((rec.pin ushr 8) and 0xFF).toByte()
        rsp[26] = ((rec.pin ushr 16) and 0xFF).toByte()
        rsp[27] = (rec.firstCardMask and 0x0F).toByte()
    }

    private fun packU32(buf: ByteArray, off: Int, v: Long) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v ushr 8) and 0xFF).toByte()
        buf[off + 2] = ((v ushr 16) and 0xFF).toByte()
        buf[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun packDate(buf: ByteArray, off: Int, d: UhppoteProtocol.UDate) {
        if (!d.valid) return
        buf[off] = UhppoteProtocol.toBcd(d.year / 100)
        buf[off + 1] = UhppoteProtocol.toBcd(d.year % 100)
        buf[off + 2] = UhppoteProtocol.toBcd(d.month)
        buf[off + 3] = UhppoteProtocol.toBcd(d.day)
    }

    private fun packDateTime(buf: ByteArray, off: Int, dt: UhppoteProtocol.UDateTime) {
        if (!dt.valid) return
        buf[off] = UhppoteProtocol.toBcd(dt.year / 100)
        buf[off + 1] = UhppoteProtocol.toBcd(dt.year % 100)
        buf[off + 2] = UhppoteProtocol.toBcd(dt.month)
        buf[off + 3] = UhppoteProtocol.toBcd(dt.day)
        buf[off + 4] = UhppoteProtocol.toBcd(dt.hour)
        buf[off + 5] = UhppoteProtocol.toBcd(dt.minute)
        buf[off + 6] = UhppoteProtocol.toBcd(dt.second)
    }
}
