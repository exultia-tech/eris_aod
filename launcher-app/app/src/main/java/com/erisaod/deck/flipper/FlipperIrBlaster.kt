/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import android.content.Context
import android.hardware.ConsumerIrManager
import com.erisaod.deck.model.IrSignalEntry

/**
 * Parses Flipper Zero `.ir` signal files (`Filetype: IR signals file`) and replays either
 * `type: raw` or `type: parsed` (NEC, NECext, Samsung32, SIRC, RC5) directly through the
 * Unihertz Titan Slim's built-in IR blaster via Android [ConsumerIrManager].
 */
object FlipperIrBlaster {

    val BUILTIN_DEMO_IR_FILE: String = """
        Filetype: IR signals file
        Version: 1
        # Standard Universal TV Power & Volume Signals (Flipper .ir format)
        name: NEC_TV_Power
        type: parsed
        protocol: NEC
        address: 04 00 00 00
        command: 08 00 00 00
        #
        name: Samsung_TV_Power
        type: parsed
        protocol: Samsung32
        address: 07 00 00 00
        command: 02 00 00 00
        #
        name: Sony_TV_Power
        type: parsed
        protocol: SIRC
        address: 01 00 00 00
        command: 15 00 00 00
        #
        name: Samsung_Vol_Up
        type: parsed
        protocol: Samsung32
        address: 07 00 00 00
        command: 07 00 00 00
        #
        name: Samsung_Mute
        type: parsed
        protocol: Samsung32
        address: 07 00 00 00
        command: 0F 00 00 00
    """.trimIndent()

    fun parseIrFile(content: String): List<IrSignalEntry> {
        val entries = mutableListOf<IrSignalEntry>()
        var current = mutableMapOf<String, String>()

        fun flush() {
            val name = current["name"] ?: return
            val type = current["type"] ?: return
            when (type.lowercase()) {
                "raw" -> {
                    val freq = current["frequency"]?.toIntOrNull() ?: 38000
                    val pattern = current["data"]
                        ?.trim()
                        ?.split(Regex("\\s+"))
                        ?.mapNotNull { it.toIntOrNull() }
                        ?.filter { it > 0 }
                        ?.toIntArray()
                        ?: intArrayOf()
                    if (pattern.isNotEmpty()) {
                        entries += IrSignalEntry(
                            name = name,
                            type = "raw",
                            frequencyHz = freq,
                            rawPatternUs = pattern
                        )
                    }
                }
                "parsed" -> {
                    val proto = current["protocol"].orEmpty()
                    val addr = current["address"].orEmpty()
                    val cmd = current["command"].orEmpty()
                    val (freq, pattern) = synthesizeParsedProtocol(proto, addr, cmd)
                    entries += IrSignalEntry(
                        name = name,
                        type = "parsed",
                        protocol = proto,
                        address = addr,
                        command = cmd,
                        frequencyHz = freq,
                        rawPatternUs = pattern
                    )
                }
            }
            current = mutableMapOf()
        }

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) {
                if (current.containsKey("name")) flush()
                continue
            }
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            if (key == "name" && current.containsKey("name")) {
                flush()
            }
            if (key != "filetype" && key != "version") {
                current[key] = value
            }
        }
        if (current.containsKey("name")) flush()
        return entries
    }

    fun synthesizeParsedProtocol(protocol: String, addressHex: String, commandHex: String): Pair<Int, IntArray> {
        val addrBytes = parseHexBytes(addressHex)
        val cmdBytes = parseHexBytes(commandHex)
        val a0 = addrBytes.getOrElse(0) { 0 }
        val a1 = addrBytes.getOrElse(1) { 0 }
        val c0 = cmdBytes.getOrElse(0) { 0 }
        val c1 = cmdBytes.getOrElse(1) { 0 }

        return when (protocol.uppercase()) {
            "NEC" -> 38000 to buildNecPattern(a0, a0.inv() and 0xFF, c0, c0.inv() and 0xFF, headerMark = 9000, headerSpace = 4500)
            "NECEXT" -> 38000 to buildNecPattern(a0, a1, c0, c1, headerMark = 9000, headerSpace = 4500)
            "SAMSUNG32" -> 38000 to buildNecPattern(a0, a0, c0, c0.inv() and 0xFF, headerMark = 4500, headerSpace = 4500)
            "SIRC" -> 40000 to buildSircPattern(c0, a0, bits = 12)
            "SIRC15" -> 40000 to buildSircPattern(c0, a0, bits = 15)
            "RC5" -> 36000 to buildRc5Pattern(a0, c0)
            else -> 38000 to intArrayOf()
        }
    }

    private fun buildNecPattern(b0: Int, b1: Int, b2: Int, b3: Int, headerMark: Int, headerSpace: Int): IntArray {
        val pulses = mutableListOf(headerMark, headerSpace)
        for (byteVal in intArrayOf(b0, b1, b2, b3)) {
            for (bit in 0..7) {
                pulses += 562
                pulses += if (((byteVal shr bit) and 1) == 1) 1687 else 562
            }
        }
        pulses += 562
        return pulses.toIntArray()
    }

    private fun buildSircPattern(command: Int, address: Int, bits: Int): IntArray {
        val pulses = mutableListOf(2400, 600)
        val payload = (command and 0x7F) or ((address and 0xFF) shl 7)
        for (bit in 0 until bits) {
            pulses += if (((payload shr bit) and 1) == 1) 1200 else 600
            pulses += 600
        }
        return pulses.toIntArray()
    }

    private fun buildRc5Pattern(address: Int, command: Int): IntArray {
        // Manchester encoded 14-bit RC5 frame (889us half-bit)
        val frame = (1 shl 13) or (1 shl 12) or ((address and 0x1F) shl 6) or (command and 0x3F)
        val raw = mutableListOf<Pair<Boolean, Int>>()
        for (bit in 13 downTo 0) {
            val isOne = ((frame shr bit) and 1) == 1
            if (isOne) {
                raw += false to 889
                raw += true to 889
            } else {
                raw += true to 889
                raw += false to 889
            }
        }
        // Coalesce adjacent identical levels starting from first mark
        val merged = mutableListOf<Int>()
        var started = false
        var lastLevel = false
        for ((lvl, dur) in raw) {
            if (!started) {
                if (!lvl) continue
                started = true
                lastLevel = true
                merged += dur
            } else if (lvl == lastLevel) {
                merged[merged.lastIndex] = merged.last() + dur
            } else {
                lastLevel = lvl
                merged += dur
            }
        }
        return merged.toIntArray()
    }

    private fun parseHexBytes(hex: String): List<Int> =
        hex.trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull(16) }

    fun transmitOnTitanSlim(context: Context, entry: IrSignalEntry): Result<String> {
        if (entry.rawPatternUs.isEmpty()) {
            return Result.failure(IllegalArgumentException("Unsupported or empty IR pattern for ${entry.name} (${entry.protocol})"))
        }
        val irMgr = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
            ?: return Result.failure(IllegalStateException("ConsumerIrManager unavailable"))
        if (!irMgr.hasIrEmitter()) {
            return Result.failure(IllegalStateException("No hardware IR blaster detected on device"))
        }
        return runCatching {
            irMgr.transmit(entry.frequencyHz, entry.rawPatternUs)
            "Transmitted '${entry.name}' (${entry.frequencyHz} Hz, ${entry.rawPatternUs.size} pulses)"
        }
    }
}
