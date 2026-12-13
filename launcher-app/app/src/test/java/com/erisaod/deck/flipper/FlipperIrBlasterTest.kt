/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.flipper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipperIrBlasterTest {

    @Test
    fun `parses builtin Flipper ir file and synthesizes NEC, Samsung32, and SIRC pulses`() {
        val entries = FlipperIrBlaster.parseIrFile(FlipperIrBlaster.BUILTIN_DEMO_IR_FILE)
        assertEquals(5, entries.size)

        val nec = entries.first { it.name == "NEC_TV_Power" }
        assertEquals(38000, nec.frequencyHz)
        assertEquals(67, nec.rawPatternUs.size) // 2 header + 32*2 bits + 1 trailing mark
        assertEquals(9000, nec.rawPatternUs[0])
        assertEquals(4500, nec.rawPatternUs[1])

        val samsung = entries.first { it.name == "Samsung_TV_Power" }
        assertEquals(38000, samsung.frequencyHz)
        assertEquals(4500, samsung.rawPatternUs[0])
        assertEquals(67, samsung.rawPatternUs.size)

        val sony = entries.first { it.name == "Sony_TV_Power" }
        assertEquals(40000, sony.frequencyHz)
        assertEquals(2400, sony.rawPatternUs[0])
    }

    @Test
    fun `parses raw Flipper ir timing arrays accurately`() {
        val rawFile = """
            Filetype: IR signals file
            Version: 1
            name: Custom_Raw_AC
            type: raw
            frequency: 38000
            duty_cycle: 0.330000
            data: 9000 4500 560 560 560 1680 560
        """.trimIndent()
        val entries = FlipperIrBlaster.parseIrFile(rawFile)
        assertEquals(1, entries.size)
        assertEquals("raw", entries[0].type)
        assertEquals(7, entries[0].rawPatternUs.size)
        assertTrue(entries[0].rawPatternUs[0] == 9000 && entries[0].rawPatternUs[5] == 1680)
    }
}
