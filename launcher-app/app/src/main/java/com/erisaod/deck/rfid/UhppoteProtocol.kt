/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.rfid

/**
 * Native Kotlin port of `eris_rfid/src/protocol/uhppote_protocol.c` — bit-for-bit compatible
 * 64-byte UHPPOTE UT0311-L0x UDP/60000 codec covering all 34 request/response packet types
 * (including v6.62 `0x19` SOM pushed events).
 */
object UhppoteProtocol {

    const val PACKET_SIZE = 64
    const val DEFAULT_PORT = 60000
    const val SOM: Byte = 0x17
    const val SOM_V6_62: Byte = 0x19
    const val MAGIC_WORD: Long = 0x55AAAA55L

    // Command opcodes (byte 1)
    const val CMD_GET_STATUS = 0x20
    const val CMD_LISTEN_EVENT = 0x20
    const val CMD_SET_TIME = 0x30
    const val CMD_GET_TIME = 0x32
    const val CMD_OPEN_DOOR = 0x40
    const val CMD_PUT_CARD = 0x50
    const val CMD_DELETE_CARD = 0x52
    const val CMD_DELETE_ALL_CARDS = 0x54
    const val CMD_GET_CARDS = 0x58
    const val CMD_GET_CARD = 0x5A
    const val CMD_GET_CARD_AT_INDEX = 0x5C
    const val CMD_SET_DOOR = 0x80
    const val CMD_GET_DOOR = 0x82
    const val CMD_SET_ANTIPASSBACK = 0x84
    const val CMD_GET_ANTIPASSBACK = 0x86
    const val CMD_SET_TIME_PROFILE = 0x88
    const val CMD_CLEAR_TIME_PROFILES = 0x8A
    const val CMD_SET_DOOR_PASSCODES = 0x8C
    const val CMD_RECORD_SPECIAL_EVENTS = 0x8E
    const val CMD_SET_LISTENER = 0x90
    const val CMD_GET_LISTENER = 0x92
    const val CMD_GET_CONTROLLER = 0x94
    const val CMD_SET_IPV4 = 0x96
    const val CMD_GET_TIME_PROFILE = 0x98
    const val CMD_SET_PC_CONTROL = 0xA0
    const val CMD_SET_INTERLOCK = 0xA2
    const val CMD_ACTIVATE_KEYPADS = 0xA4
    const val CMD_CLEAR_TASKLIST = 0xA6
    const val CMD_ADD_TASK = 0xA8
    const val CMD_SET_FIRST_CARD = 0xAA
    const val CMD_REFRESH_TASKLIST = 0xAC
    const val CMD_GET_EVENT = 0xB0
    const val CMD_SET_EVENT_INDEX = 0xB2
    const val CMD_GET_EVENT_INDEX = 0xB4
    const val CMD_RESTORE_DEFAULTS = 0xC8

    // Door modes
    const val DOOR_NORMALLY_OPEN = 1
    const val DOOR_NORMALLY_CLOSED = 2
    const val DOOR_CONTROLLED = 3
    const val DOOR_FIRSTCARD_ONLY = 4

    // Anti-passback modes
    const val APB_DISABLED = 0
    const val APB_12_34 = 1
    const val APB_13_24 = 2
    const val APB_1_23 = 3
    const val APB_1_234 = 4

    // Interlock modes
    const val INTERLOCK_NONE = 0
    const val INTERLOCK_12 = 1
    const val INTERLOCK_34 = 2
    const val INTERLOCK_12_34 = 3
    const val INTERLOCK_123 = 4
    const val INTERLOCK_1234 = 8

    data class UDate(val year: Int = 0, val month: Int = 0, val day: Int = 0, val valid: Boolean = false) {
        fun format(): String = if (!valid) "-" else "%04d-%02d-%02d".format(year, month, day)
    }

    data class UTime(val hour: Int = 0, val minute: Int = 0, val second: Int = 0, val valid: Boolean = false) {
        fun format(): String = if (!valid) "-" else "%02d:%02d:%02d".format(hour, minute, second)
    }

    data class UHHmm(val hour: Int = 0, val minute: Int = 0, val valid: Boolean = false) {
        fun format(): String = if (!valid) "--:--" else "%02d:%02d".format(hour, minute)
    }

    data class UDateTime(
        val year: Int = 0,
        val month: Int = 0,
        val day: Int = 0,
        val hour: Int = 0,
        val minute: Int = 0,
        val second: Int = 0,
        val valid: Boolean = false
    ) {
        fun format(): String =
            if (!valid) "-" else "%04d-%02d-%02d %02d:%02d:%02d".format(year, month, day, hour, minute, second)
    }

    data class ControllerInfo(
        val controller: Long,
        val ip: String,
        val subnetMask: String,
        val gateway: String,
        val mac: String,
        val versionMajor: Int,
        val versionMinor: Int,
        val releaseDate: UDate,
        val sourceIp: String = ip
    ) {
        val versionText: String get() = "v%x.%02x".format(versionMajor, versionMinor)
    }

    data class ControllerStatus(
        val controller: Long,
        val systemDate: UDate,
        val systemTime: UTime,
        val doorOpen: List<Boolean>,
        val doorButton: List<Boolean>,
        val relays: Int,
        val inputs: Int,
        val systemError: Int,
        val specialInfo: Int,
        val sequenceNo: Long,
        val hasEvent: Boolean,
        val eventIndex: Long,
        val eventType: Int,
        val eventGranted: Boolean,
        val eventDoor: Int,
        val eventDirection: Int,
        val eventCard: Long,
        val eventTimestamp: UDateTime,
        val eventReason: Int
    ) {
        fun isRelayUnlocked(door1to4: Int): Boolean = ((relays shr (door1to4 - 1)) and 1) != 0
        val fireAlarm: Boolean get() = (inputs and 0x01) != 0
        val lockForced: Boolean get() = (inputs and 0x02) != 0
    }

    data class ListenerConfig(
        val controller: Long,
        val address: String,
        val port: Int,
        val interval: Int
    )

    data class DoorControl(
        val controller: Long,
        val door: Int,
        val mode: Int,
        val delay: Int
    )

    data class CardRecord(
        val controller: Long,
        val cardNumber: Long,
        val startDate: UDate,
        val endDate: UDate,
        val doors: List<Int>, // 4 entries: 0=none, 1=24/7, 2..254=time profile
        val pin: Int = 0,
        val firstCardMask: Int = 0
    )

    data class AccessEvent(
        val controller: Long,
        val index: Long,
        val eventType: Int,
        val granted: Boolean,
        val door: Int,
        val direction: Int,
        val card: Long,
        val timestamp: UDateTime,
        val reason: Int
    )

    data class TimeProfile(
        val controller: Long,
        val profileId: Int,
        val startDate: UDate,
        val endDate: UDate,
        val weekdays: List<Boolean>, // 7 entries Mon..Sun
        val segmentStart: List<UHHmm>, // 3 entries
        val segmentEnd: List<UHHmm>,   // 3 entries
        val linkedProfileId: Int = 0
    )

    data class ScheduledTask(
        val startDate: UDate,
        val endDate: UDate,
        val weekdays: List<Boolean>,
        val startTime: UHHmm,
        val door: Int,
        val taskType: Int,
        val moreCards: Int = 0
    )

    data class FirstCardConfig(
        val door: Int,
        val startTime: UHHmm,
        val endTime: UHHmm,
        val activeMode: Int,
        val inactiveMode: Int,
        val weekdays: List<Boolean>
    )

    // --- Low-Level Packing / Unpacking ---

    private fun packU8(p: ByteArray, off: Int, v: Int) {
        p[off] = (v and 0xFF).toByte()
    }

    private fun packU16Le(p: ByteArray, off: Int, v: Int) {
        p[off] = (v and 0xFF).toByte()
        p[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun packU24Le(p: ByteArray, off: Int, v: Int) {
        p[off] = (v and 0xFF).toByte()
        p[off + 1] = ((v ushr 8) and 0xFF).toByte()
        p[off + 2] = ((v ushr 16) and 0xFF).toByte()
    }

    private fun packU32Le(p: ByteArray, off: Int, v: Long) {
        p[off] = (v and 0xFF).toByte()
        p[off + 1] = ((v ushr 8) and 0xFF).toByte()
        p[off + 2] = ((v ushr 16) and 0xFF).toByte()
        p[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    fun unpackU16Le(p: ByteArray, off: Int): Int =
        (p[off].toInt() and 0xFF) or ((p[off + 1].toInt() and 0xFF) shl 8)

    fun unpackU24Le(p: ByteArray, off: Int): Int =
        (p[off].toInt() and 0xFF) or
            ((p[off + 1].toInt() and 0xFF) shl 8) or
            ((p[off + 2].toInt() and 0xFF) shl 16)

    fun unpackU32Le(p: ByteArray, off: Int): Long =
        (p[off].toLong() and 0xFFL) or
            ((p[off + 1].toLong() and 0xFFL) shl 8) or
            ((p[off + 2].toLong() and 0xFFL) shl 16) or
            ((p[off + 3].toLong() and 0xFFL) shl 24)

    fun toBcd(v: Int): Byte {
        val c = v.coerceIn(0, 99)
        return (((c / 10) shl 4) or (c % 10)).toByte()
    }

    fun fromBcd(b: Byte): Int? {
        val hi = (b.toInt() ushr 4) and 0x0F
        val lo = b.toInt() and 0x0F
        return if (hi > 9 || lo > 9) null else hi * 10 + lo
    }

    private fun isValidCalendarDate(y: Int, m: Int, d: Int): Boolean {
        if (y !in 1970..2099 || m !in 1..12 || d < 1) return false
        val mdays = intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        var maxD = mdays[m - 1]
        if (m == 2 && ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0)) maxD = 29
        return d <= maxD
    }

    private fun packDateBcd(p: ByteArray, off: Int, d: UDate) {
        if (!d.valid) return
        p[off] = toBcd(d.year / 100)
        p[off + 1] = toBcd(d.year % 100)
        p[off + 2] = toBcd(d.month)
        p[off + 3] = toBcd(d.day)
    }

    private fun packDateTimeBcd(p: ByteArray, off: Int, dt: UDateTime) {
        if (!dt.valid) return
        p[off] = toBcd(dt.year / 100)
        p[off + 1] = toBcd(dt.year % 100)
        p[off + 2] = toBcd(dt.month)
        p[off + 3] = toBcd(dt.day)
        p[off + 4] = toBcd(dt.hour)
        p[off + 5] = toBcd(dt.minute)
        p[off + 6] = toBcd(dt.second)
    }

    private fun packHHmmBcd(p: ByteArray, off: Int, t: UHHmm) {
        if (!t.valid) return
        p[off] = toBcd(t.hour)
        p[off + 1] = toBcd(t.minute)
    }

    private fun unpackDateBcd(p: ByteArray, off: Int): UDate {
        val cc = fromBcd(p[off]) ?: return UDate()
        val yy = fromBcd(p[off + 1]) ?: return UDate()
        val mm = fromBcd(p[off + 2]) ?: return UDate()
        val dd = fromBcd(p[off + 3]) ?: return UDate()
        val year = cc * 100 + yy
        return if (isValidCalendarDate(year, mm, dd)) UDate(year, mm, dd, true) else UDate()
    }

    private fun unpackShortDateBcd(p: ByteArray, off: Int): UDate {
        val yy = fromBcd(p[off]) ?: return UDate()
        val mm = fromBcd(p[off + 1]) ?: return UDate()
        val dd = fromBcd(p[off + 2]) ?: return UDate()
        val year = 2000 + yy
        return if (isValidCalendarDate(year, mm, dd)) UDate(year, mm, dd, true) else UDate()
    }

    private fun unpackTimeBcd(p: ByteArray, off: Int): UTime {
        val hh = fromBcd(p[off]) ?: return UTime()
        val mm = fromBcd(p[off + 1]) ?: return UTime()
        val ss = fromBcd(p[off + 2]) ?: return UTime()
        return if (hh <= 23 && mm <= 59 && ss <= 59) UTime(hh, mm, ss, true) else UTime()
    }

    private fun unpackHHmmBcd(p: ByteArray, off: Int): UHHmm {
        val hh = fromBcd(p[off]) ?: return UHHmm()
        val mm = fromBcd(p[off + 1]) ?: return UHHmm()
        return if (hh <= 23 && mm <= 59) UHHmm(hh, mm, true) else UHHmm()
    }

    private fun unpackDateTimeBcd(p: ByteArray, off: Int): UDateTime {
        val cc = fromBcd(p[off]) ?: return UDateTime()
        val yy = fromBcd(p[off + 1]) ?: return UDateTime()
        val mo = fromBcd(p[off + 2]) ?: return UDateTime()
        val dd = fromBcd(p[off + 3]) ?: return UDateTime()
        val hh = fromBcd(p[off + 4]) ?: return UDateTime()
        val mi = fromBcd(p[off + 5]) ?: return UDateTime()
        val ss = fromBcd(p[off + 6]) ?: return UDateTime()
        val year = cc * 100 + yy
        return if (isValidCalendarDate(year, mo, dd) && hh <= 23 && mi <= 59 && ss <= 59) {
            UDateTime(year, mo, dd, hh, mi, ss, true)
        } else {
            UDateTime()
        }
    }

    fun parseIpv4(ip: String): ByteArray {
        val parts = ip.trim().split('.')
        require(parts.size == 4) { "Invalid IPv4: $ip" }
        return ByteArray(4) { i ->
            val v = parts[i].toIntOrNull() ?: throw IllegalArgumentException("Invalid IPv4 octet: $ip")
            require(v in 0..255) { "IPv4 octet out of range: $ip" }
            v.toByte()
        }
    }

    fun formatIpv4(p: ByteArray, off: Int): String =
        "${p[off].toInt() and 0xFF}.${p[off + 1].toInt() and 0xFF}.${p[off + 2].toInt() and 0xFF}.${p[off + 3].toInt() and 0xFF}"

    fun formatMac(p: ByteArray, off: Int): String =
        (0..5).joinToString(":") { "%02x".format(p[off + it].toInt() and 0xFF) }

    private fun initRequest(cmd: Int, controller: Long): ByteArray = ByteArray(PACKET_SIZE).apply {
        this[0] = SOM
        this[1] = (cmd and 0xFF).toByte()
        packU32Le(this, 4, controller)
    }

    private fun validateHeader(pkt: ByteArray, expectedCmd: Int, allowV662: Boolean = false): Boolean {
        if (pkt.size != PACKET_SIZE) return false
        val somOk = pkt[0] == SOM || (allowV662 && pkt[0] == SOM_V6_62 && expectedCmd == CMD_LISTEN_EVENT)
        return somOk && (pkt[1].toInt() and 0xFF) == expectedCmd
    }

    // --- Request Encoders (all 34 commands, always 64 bytes) ---

    fun encodeGetController(controller: Long = 0L): ByteArray = initRequest(CMD_GET_CONTROLLER, controller)

    fun encodeSetIp(controller: Long, ip: String, netmask: String, gateway: String): ByteArray =
        initRequest(CMD_SET_IPV4, controller).apply {
            System.arraycopy(parseIpv4(ip), 0, this, 8, 4)
            System.arraycopy(parseIpv4(netmask), 0, this, 12, 4)
            System.arraycopy(parseIpv4(gateway), 0, this, 16, 4)
            packU32Le(this, 20, MAGIC_WORD)
        }

    fun encodeGetTime(controller: Long): ByteArray = initRequest(CMD_GET_TIME, controller)

    fun encodeSetTime(controller: Long, dt: UDateTime): ByteArray =
        initRequest(CMD_SET_TIME, controller).apply { packDateTimeBcd(this, 8, dt) }

    fun encodeGetStatus(controller: Long): ByteArray = initRequest(CMD_GET_STATUS, controller)

    fun encodeGetListener(controller: Long): ByteArray = initRequest(CMD_GET_LISTENER, controller)

    fun encodeSetListener(controller: Long, address: String, port: Int, interval: Int = 0): ByteArray =
        initRequest(CMD_SET_LISTENER, controller).apply {
            System.arraycopy(parseIpv4(address), 0, this, 8, 4)
            packU16Le(this, 12, port)
            packU8(this, 14, interval)
        }

    fun encodeGetDoorControl(controller: Long, door: Int): ByteArray =
        initRequest(CMD_GET_DOOR, controller).apply { packU8(this, 8, door) }

    fun encodeSetDoorControl(controller: Long, door: Int, mode: Int, delay: Int): ByteArray =
        initRequest(CMD_SET_DOOR, controller).apply {
            packU8(this, 8, door)
            packU8(this, 9, mode)
            packU8(this, 10, delay)
        }

    fun encodeOpenDoor(controller: Long, door: Int): ByteArray =
        initRequest(CMD_OPEN_DOOR, controller).apply { packU8(this, 8, door) }

    fun encodeGetCards(controller: Long): ByteArray = initRequest(CMD_GET_CARDS, controller)

    fun encodeGetCard(controller: Long, cardNumber: Long): ByteArray =
        initRequest(CMD_GET_CARD, controller).apply { packU32Le(this, 8, cardNumber) }

    fun encodeGetCardByIndex(controller: Long, index: Long): ByteArray =
        initRequest(CMD_GET_CARD_AT_INDEX, controller).apply { packU32Le(this, 8, index) }

    fun encodePutCard(controller: Long, card: CardRecord): ByteArray =
        initRequest(CMD_PUT_CARD, controller).apply {
            packU32Le(this, 8, card.cardNumber)
            packDateBcd(this, 12, card.startDate)
            packDateBcd(this, 16, card.endDate)
            for (i in 0..3) packU8(this, 20 + i, card.doors.getOrElse(i) { 0 })
            packU24Le(this, 24, card.pin)
            packU8(this, 27, card.firstCardMask and 0x0F)
        }

    fun encodeDeleteCard(controller: Long, cardNumber: Long): ByteArray =
        initRequest(CMD_DELETE_CARD, controller).apply { packU32Le(this, 8, cardNumber) }

    fun encodeDeleteAllCards(controller: Long): ByteArray =
        initRequest(CMD_DELETE_ALL_CARDS, controller).apply { packU32Le(this, 8, MAGIC_WORD) }

    fun encodeGetEvent(controller: Long, eventIndex: Long): ByteArray =
        initRequest(CMD_GET_EVENT, controller).apply { packU32Le(this, 8, eventIndex) }

    fun encodeGetEventIndex(controller: Long): ByteArray = initRequest(CMD_GET_EVENT_INDEX, controller)

    fun encodeSetEventIndex(controller: Long, eventIndex: Long): ByteArray =
        initRequest(CMD_SET_EVENT_INDEX, controller).apply {
            packU32Le(this, 8, eventIndex)
            packU32Le(this, 12, MAGIC_WORD)
        }

    fun encodeRecordSpecialEvents(controller: Long, enable: Boolean): ByteArray =
        initRequest(CMD_RECORD_SPECIAL_EVENTS, controller).apply { packU8(this, 8, if (enable) 1 else 0) }

    fun encodeGetTimeProfile(controller: Long, profileId: Int): ByteArray =
        initRequest(CMD_GET_TIME_PROFILE, controller).apply { packU8(this, 8, profileId) }

    fun encodeSetTimeProfile(controller: Long, profile: TimeProfile): ByteArray =
        initRequest(CMD_SET_TIME_PROFILE, controller).apply {
            packU8(this, 8, profile.profileId)
            packDateBcd(this, 9, profile.startDate)
            packDateBcd(this, 13, profile.endDate)
            for (i in 0..6) packU8(this, 17 + i, if (profile.weekdays.getOrElse(i) { false }) 1 else 0)
            for (seg in 0..2) {
                packHHmmBcd(this, 24 + seg * 4, profile.segmentStart.getOrElse(seg) { UHHmm() })
                packHHmmBcd(this, 26 + seg * 4, profile.segmentEnd.getOrElse(seg) { UHHmm() })
            }
            packU8(this, 36, profile.linkedProfileId)
        }

    fun encodeDeleteAllTimeProfiles(controller: Long): ByteArray =
        initRequest(CMD_CLEAR_TIME_PROFILES, controller).apply { packU32Le(this, 8, MAGIC_WORD) }

    fun encodeAddTask(controller: Long, task: ScheduledTask): ByteArray =
        initRequest(CMD_ADD_TASK, controller).apply {
            packDateBcd(this, 8, task.startDate)
            packDateBcd(this, 12, task.endDate)
            for (i in 0..6) packU8(this, 16 + i, if (task.weekdays.getOrElse(i) { false }) 1 else 0)
            packHHmmBcd(this, 23, task.startTime)
            packU8(this, 25, task.door)
            packU8(this, 26, task.taskType)
            packU8(this, 27, task.moreCards)
        }

    fun encodeRefreshTasklist(controller: Long): ByteArray =
        initRequest(CMD_REFRESH_TASKLIST, controller).apply { packU32Le(this, 8, MAGIC_WORD) }

    fun encodeClearTasklist(controller: Long): ByteArray =
        initRequest(CMD_CLEAR_TASKLIST, controller).apply { packU32Le(this, 8, MAGIC_WORD) }

    fun encodeSetPcControl(controller: Long, enable: Boolean): ByteArray =
        initRequest(CMD_SET_PC_CONTROL, controller).apply {
            packU32Le(this, 8, MAGIC_WORD)
            packU8(this, 12, if (enable) 1 else 0)
        }

    fun encodeSetInterlock(controller: Long, interlock: Int): ByteArray =
        initRequest(CMD_SET_INTERLOCK, controller).apply { packU8(this, 8, interlock) }

    fun encodeActivateKeypads(
        controller: Long,
        r1: Boolean,
        r2: Boolean,
        r3: Boolean,
        r4: Boolean
    ): ByteArray = initRequest(CMD_ACTIVATE_KEYPADS, controller).apply {
        packU8(this, 8, if (r1) 1 else 0)
        packU8(this, 9, if (r2) 1 else 0)
        packU8(this, 10, if (r3) 1 else 0)
        packU8(this, 11, if (r4) 1 else 0)
    }

    fun encodeSetDoorPasscodes(controller: Long, door: Int, passcodes: List<Int>): ByteArray =
        initRequest(CMD_SET_DOOR_PASSCODES, controller).apply {
            packU8(this, 8, door)
            for (i in 0..3) {
                val code = passcodes.getOrElse(i) { 0 }
                packU32Le(this, 12 + i * 4, if (code in 0..999999) code.toLong() else 0L)
            }
        }

    fun encodeGetAntiPassback(controller: Long): ByteArray = initRequest(CMD_GET_ANTIPASSBACK, controller)

    fun encodeSetAntiPassback(controller: Long, mode: Int): ByteArray =
        initRequest(CMD_SET_ANTIPASSBACK, controller).apply { packU8(this, 8, mode) }

    fun encodeSetFirstCard(controller: Long, fc: FirstCardConfig): ByteArray? {
        val activeWire = when (fc.activeMode) {
            DOOR_CONTROLLED -> 0
            DOOR_NORMALLY_OPEN -> 1
            DOOR_NORMALLY_CLOSED -> 2
            else -> return null
        }
        val inactiveWire = when (fc.inactiveMode) {
            DOOR_CONTROLLED -> 0
            DOOR_NORMALLY_OPEN -> 1
            DOOR_NORMALLY_CLOSED -> 2
            DOOR_FIRSTCARD_ONLY -> 3
            else -> return null
        }
        return initRequest(CMD_SET_FIRST_CARD, controller).apply {
            packU8(this, 8, fc.door)
            packHHmmBcd(this, 9, fc.startTime)
            packU8(this, 11, activeWire)
            packHHmmBcd(this, 12, fc.endTime)
            packU8(this, 14, inactiveWire)
            for (i in 0..6) packU8(this, 15 + i, if (fc.weekdays.getOrElse(i) { false }) 1 else 0)
        }
    }

    fun encodeRestoreDefaults(controller: Long): ByteArray =
        initRequest(CMD_RESTORE_DEFAULTS, controller).apply { packU32Le(this, 8, MAGIC_WORD) }

    // --- Response Decoders ---

    fun decodeGetController(pkt: ByteArray, sourceIp: String = ""): ControllerInfo? {
        if (!validateHeader(pkt, CMD_GET_CONTROLLER)) return null
        val ip = formatIpv4(pkt, 8)
        return ControllerInfo(
            controller = unpackU32Le(pkt, 4),
            ip = ip,
            subnetMask = formatIpv4(pkt, 12),
            gateway = formatIpv4(pkt, 16),
            mac = formatMac(pkt, 20),
            versionMajor = pkt[26].toInt() and 0xFF,
            versionMinor = pkt[27].toInt() and 0xFF,
            releaseDate = unpackDateBcd(pkt, 28),
            sourceIp = sourceIp.ifBlank { ip }
        )
    }

    fun decodeGetTime(pkt: ByteArray): Pair<Long, UDateTime>? = decodeTimeCommon(pkt, CMD_GET_TIME)
    fun decodeSetTime(pkt: ByteArray): Pair<Long, UDateTime>? = decodeTimeCommon(pkt, CMD_SET_TIME)

    private fun decodeTimeCommon(pkt: ByteArray, cmd: Int): Pair<Long, UDateTime>? {
        if (!validateHeader(pkt, cmd)) return null
        return unpackU32Le(pkt, 4) to unpackDateTimeBcd(pkt, 8)
    }

    fun decodeGetStatus(pkt: ByteArray): ControllerStatus? = decodeStatusCommon(pkt, allowV662 = false)
    fun decodeListenEvent(pkt: ByteArray): ControllerStatus? = decodeStatusCommon(pkt, allowV662 = true)

    private fun decodeStatusCommon(pkt: ByteArray, allowV662: Boolean): ControllerStatus? {
        if (!validateHeader(pkt, CMD_GET_STATUS, allowV662)) return null
        val evIdx = unpackU32Le(pkt, 8)
        val hasEv = evIdx != 0L
        return ControllerStatus(
            controller = unpackU32Le(pkt, 4),
            systemDate = unpackShortDateBcd(pkt, 51),
            systemTime = unpackTimeBcd(pkt, 37),
            doorOpen = (0..3).map { pkt[28 + it].toInt() != 0 },
            doorButton = (0..3).map { pkt[32 + it].toInt() != 0 },
            relays = pkt[49].toInt() and 0xFF,
            inputs = pkt[50].toInt() and 0xFF,
            systemError = pkt[36].toInt() and 0xFF,
            specialInfo = pkt[48].toInt() and 0xFF,
            sequenceNo = unpackU32Le(pkt, 40),
            hasEvent = hasEv,
            eventIndex = evIdx,
            eventType = if (hasEv) pkt[12].toInt() and 0xFF else 0,
            eventGranted = hasEv && pkt[13].toInt() != 0,
            eventDoor = if (hasEv) pkt[14].toInt() and 0xFF else 0,
            eventDirection = if (hasEv) pkt[15].toInt() and 0xFF else 0,
            eventCard = if (hasEv) unpackU32Le(pkt, 16) else 0L,
            eventTimestamp = if (hasEv) unpackDateTimeBcd(pkt, 20) else UDateTime(),
            eventReason = if (hasEv) pkt[27].toInt() and 0xFF else 0
        )
    }

    fun decodeGetListener(pkt: ByteArray): ListenerConfig? {
        if (!validateHeader(pkt, CMD_GET_LISTENER)) return null
        return ListenerConfig(
            controller = unpackU32Le(pkt, 4),
            address = formatIpv4(pkt, 8),
            port = unpackU16Le(pkt, 12),
            interval = pkt[14].toInt() and 0xFF
        )
    }

    fun decodeGetDoorControl(pkt: ByteArray): DoorControl? = decodeDoorCommon(pkt, CMD_GET_DOOR)
    fun decodeSetDoorControl(pkt: ByteArray): DoorControl? = decodeDoorCommon(pkt, CMD_SET_DOOR)

    private fun decodeDoorCommon(pkt: ByteArray, cmd: Int): DoorControl? {
        if (!validateHeader(pkt, cmd)) return null
        return DoorControl(
            controller = unpackU32Le(pkt, 4),
            door = pkt[8].toInt() and 0xFF,
            mode = pkt[9].toInt() and 0xFF,
            delay = pkt[10].toInt() and 0xFF
        )
    }

    fun decodeGetCards(pkt: ByteArray): Pair<Long, Long>? {
        if (!validateHeader(pkt, CMD_GET_CARDS)) return null
        return unpackU32Le(pkt, 4) to unpackU32Le(pkt, 8)
    }

    fun decodeGetCard(pkt: ByteArray): CardRecord? = decodeCardCommon(pkt, CMD_GET_CARD)
    fun decodeGetCardByIndex(pkt: ByteArray): CardRecord? = decodeCardCommon(pkt, CMD_GET_CARD_AT_INDEX)

    private fun decodeCardCommon(pkt: ByteArray, cmd: Int): CardRecord? {
        if (!validateHeader(pkt, cmd)) return null
        return CardRecord(
            controller = unpackU32Le(pkt, 4),
            cardNumber = unpackU32Le(pkt, 8),
            startDate = unpackDateBcd(pkt, 12),
            endDate = unpackDateBcd(pkt, 16),
            doors = (0..3).map { pkt[20 + it].toInt() and 0xFF },
            pin = unpackU24Le(pkt, 24),
            firstCardMask = pkt[27].toInt() and 0x0F
        )
    }

    fun decodeGetEvent(pkt: ByteArray): AccessEvent? {
        if (!validateHeader(pkt, CMD_GET_EVENT)) return null
        return AccessEvent(
            controller = unpackU32Le(pkt, 4),
            index = unpackU32Le(pkt, 8),
            eventType = pkt[12].toInt() and 0xFF,
            granted = pkt[13].toInt() != 0,
            door = pkt[14].toInt() and 0xFF,
            direction = pkt[15].toInt() and 0xFF,
            card = unpackU32Le(pkt, 16),
            timestamp = unpackDateTimeBcd(pkt, 20),
            reason = pkt[27].toInt() and 0xFF
        )
    }

    fun decodeGetEventIndex(pkt: ByteArray): Pair<Long, Long>? {
        if (!validateHeader(pkt, CMD_GET_EVENT_INDEX)) return null
        return unpackU32Le(pkt, 4) to unpackU32Le(pkt, 8)
    }

    fun decodeGetTimeProfile(pkt: ByteArray): TimeProfile? {
        if (!validateHeader(pkt, CMD_GET_TIME_PROFILE)) return null
        return TimeProfile(
            controller = unpackU32Le(pkt, 4),
            profileId = pkt[8].toInt() and 0xFF,
            startDate = unpackDateBcd(pkt, 9),
            endDate = unpackDateBcd(pkt, 13),
            weekdays = (0..6).map { pkt[17 + it].toInt() != 0 },
            segmentStart = (0..2).map { unpackHHmmBcd(pkt, 24 + it * 4) },
            segmentEnd = (0..2).map { unpackHHmmBcd(pkt, 26 + it * 4) },
            linkedProfileId = pkt[36].toInt() and 0xFF
        )
    }

    fun decodeGetAntiPassback(pkt: ByteArray): Pair<Long, Int>? {
        if (!validateHeader(pkt, CMD_GET_ANTIPASSBACK)) return null
        return unpackU32Le(pkt, 4) to (pkt[8].toInt() and 0xFF)
    }

    fun decodeBoolReply(pkt: ByteArray, expectedCmd: Int): Pair<Long, Boolean>? {
        if (!validateHeader(pkt, expectedCmd)) return null
        return unpackU32Le(pkt, 4) to (pkt[8].toInt() != 0)
    }

    // --- Human-Readable String Helpers ---

    fun doorModeStr(mode: Int): String = when (mode) {
        1 -> "Normally Open"
        2 -> "Normally Closed"
        3 -> "Controlled"
        else -> "Unknown ($mode)"
    }

    fun eventTypeStr(type: Int): String = when (type) {
        0 -> "None"
        1 -> "Card Swipe"
        2 -> "Door"
        3 -> "Alarm"
        255 -> "Overwritten"
        else -> "Type($type)"
    }

    fun eventDirectionStr(dir: Int): String = when (dir) {
        1 -> "In"
        2 -> "Out"
        else -> "-"
    }

    fun eventReasonStr(reason: Int): String = when (reason) {
        1 -> "Swipe"
        2 -> "Swipe Open"
        3 -> "Swipe Close"
        5 -> "Denied (System)"
        6 -> "No Access Rights"
        7 -> "Bad Password"
        8 -> "Anti-Passback"
        9 -> "More Cards"
        10 -> "First Card Open"
        11 -> "Door Locked (NC)"
        12 -> "Interlock"
        13 -> "Outside Schedule"
        15 -> "Invalid Timezone"
        18 -> "Access Denied"
        20 -> "Push Button OK"
        23 -> "Door Opened"
        24 -> "Door Closed"
        25 -> "Supervisor Open"
        28 -> "Power On"
        29 -> "Controller Reset"
        31 -> "Btn Invalid (Lock)"
        32 -> "Btn Invalid (Off)"
        33 -> "Btn Invalid (ILK)"
        34 -> "Btn Invalid (Thr)"
        37 -> "Door Open Too Long"
        38 -> "Forced Open"
        39 -> "Fire Alarm"
        40 -> "Forced Closed"
        41 -> "Theft Prevention"
        42 -> "24x7 Zone"
        43 -> "Emergency"
        44 -> "Remote Open"
        45 -> "Remote Open (USB)"
        else -> "Reason($reason)"
    }

    fun antipassbackStr(mode: Int): String = when (mode) {
        0 -> "Disabled"
        1 -> "(1:2);(3:4)"
        2 -> "(1,3):(2,4)"
        3 -> "1:(2,3)"
        4 -> "1:(2,3,4)"
        else -> "Unknown"
    }
}
