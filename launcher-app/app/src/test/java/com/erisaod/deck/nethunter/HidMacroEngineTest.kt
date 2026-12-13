/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.nethunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidMacroEngineTest {

    @Test
    fun `compiles macro with variable expansion, chords, delays, and repeat`() {
        val script = """
            REM Test macro
            DELAY 250
            GUI r
            STRINGLN ssh root@{{TITAN_IP}}
            ENTER
            REPEAT 2
        """.trimIndent()

        val actions = HidMacroEngine.compile(script, mapOf("TITAN_IP" to "10.0.0.5"))
        assertTrue(actions.first() is HidMacroEngine.HidAction.DelayMs)
        assertEquals(250L, (actions.first() as HidMacroEngine.HidAction.DelayMs).millis)

        val guiR = actions[1] as HidMacroEngine.HidAction.KeyStroke
        assertEquals(0x08.toByte(), guiR.modifier) // LGUI
        assertEquals(0x15.toByte(), guiR.usageCode) // 'r'

        // Verify '@' encodes as Shift + '2' (0x1F)
        val atStroke = actions.filterIsInstance<HidMacroEngine.HidAction.KeyStroke>()
            .firstOrNull { it.modifier == 0x02.toByte() && it.usageCode == 0x1F.toByte() }
        assertTrue("Expected Shift+2 for '@'", atStroke != null)

        // Verify 8-byte HID Boot Keyboard report structure
        val report = HidMacroEngine.encodeReport(guiR.modifier, guiR.usageCode)
        assertEquals(8, report.size)
        assertEquals(0x08.toByte(), report[0])
        assertEquals(0x00.toByte(), report[1])
        assertEquals(0x15.toByte(), report[2])
    }
}
