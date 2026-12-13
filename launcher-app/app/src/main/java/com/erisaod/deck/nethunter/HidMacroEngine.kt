/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.nethunter

import com.erisaod.deck.data.RootShell
import com.erisaod.deck.model.HidMacroScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Compiles standard keyboard macro scripts (STRING, STRINGLN, DELAY, ENTER, CTRL, ALT, SHIFT,
 * GUI, TAB, ESC, arrows, F1-F12, REPEAT) into 8-byte USB HID Boot Keyboard reports for
 * MediaTek ConfigFS `/dev/hidg0` on the Unihertz Titan Slim.
 */
object HidMacroEngine {

    private const val MOD_LCTRL: Byte = 0x01
    private const val MOD_LSHIFT: Byte = 0x02
    private const val MOD_LALT: Byte = 0x04
    private const val MOD_LGUI: Byte = 0x08

    sealed class HidAction {
        data class KeyStroke(val modifier: Byte, val usageCode: Byte) : HidAction()
        data class DelayMs(val millis: Long) : HidAction()
    }

    val DEFAULT_MACROS: List<HidMacroScript> = listOf(
        HidMacroScript(
            id = "sys_diag_linux",
            name = "Linux System Diagnostics",
            description = "Types host kernel, IP, and uptime summary into an open terminal",
            script = """
                REM Authorized workstation diagnostic check
                DELAY 400
                STRINGLN uname -a && ip -br a && uptime
                ENTER
            """.trimIndent()
        ),
        HidMacroScript(
            id = "ssh_connect_deck",
            name = "SSH Back to Titan Slim",
            description = "Types an SSH command pointing at this Titan Slim's live IP",
            script = """
                REM Connect host terminal to Titan Slim Kali SSH
                DELAY 300
                STRINGLN ssh root@{{TITAN_IP}}
            """.trimIndent()
        ),
        HidMacroScript(
            id = "win_net_check",
            name = "Windows Net Info (Run)",
            description = "Opens Run dialog and prints ipconfig /all in PowerShell",
            script = """
                DELAY 400
                GUI r
                DELAY 350
                STRINGLN powershell -NoExit -Command "ipconfig /all"
            """.trimIndent()
        ),
        HidMacroScript(
            id = "flipper_cli_info",
            name = "Serial Host Screen Helper",
            description = "Opens GNU screen on /dev/ttyACM0 at 115200 baud",
            script = """
                DELAY 300
                STRINGLN screen /dev/ttyACM0 115200
            """.trimIndent()
        )
    )

    fun expandVariables(script: String, variables: Map<String, String>): String {
        var result = script
        variables.forEach { (k, v) ->
            result = result.replace("{{$k}}", v)
        }
        return result
    }

    fun compile(script: String, variables: Map<String, String> = emptyMap()): List<HidAction> {
        val expanded = expandVariables(script, variables)
        val actions = mutableListOf<HidAction>()
        var defaultDelayMs = 0L
        var lastLineActions: List<HidAction> = emptyList()

        for (rawLine in expanded.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("REM ", ignoreCase = true) || line.equals("REM", ignoreCase = true) || line.startsWith("#")) {
                continue
            }

            val spaceIdx = line.indexOf(' ')
            val cmd = if (spaceIdx == -1) line.uppercase() else line.substring(0, spaceIdx).uppercase()
            val arg = if (spaceIdx == -1) "" else line.substring(spaceIdx + 1)

            val currentActions = mutableListOf<HidAction>()
            when (cmd) {
                "DEFAULT_DELAY", "DEFAULTDELAY" -> {
                    defaultDelayMs = arg.trim().toLongOrNull()?.coerceIn(0, 5000) ?: 0L
                    continue
                }
                "DELAY" -> {
                    val ms = arg.trim().toLongOrNull()?.coerceIn(0, 30000) ?: 100L
                    currentActions += HidAction.DelayMs(ms)
                }
                "STRING" -> {
                    currentActions += encodeText(arg)
                }
                "STRINGLN" -> {
                    currentActions += encodeText(arg)
                    currentActions += HidAction.KeyStroke(0, 0x28) // Enter
                }
                "REPEAT" -> {
                    val count = arg.trim().toIntOrNull()?.coerceIn(1, 50) ?: 1
                    repeat(count) { actions += lastLineActions }
                    continue
                }
                else -> {
                    parseChord(line)?.let { currentActions += it }
                }
            }

            if (currentActions.isNotEmpty()) {
                actions += currentActions
                lastLineActions = currentActions
                if (defaultDelayMs > 0 && cmd != "DELAY") {
                    actions += HidAction.DelayMs(defaultDelayMs)
                }
            }
        }
        return actions
    }

    fun encodeReport(modifier: Byte, usageCode: Byte): ByteArray =
        byteArrayOf(modifier, 0x00, usageCode, 0x00, 0x00, 0x00, 0x00, 0x00)

    val RELEASE_REPORT: ByteArray = ByteArray(8)

    suspend fun executeOnHidGadget(
        script: String,
        variables: Map<String, String> = emptyMap(),
        hidNode: String = "/dev/hidg0",
        onProgress: (String) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        val actions = compile(script, variables)
        if (actions.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Macro compiled to 0 HID events"))
        }
        val check = RootShell.execRoot("[ -c '$hidNode' ] && chmod 666 '$hidNode' && echo OK", 5)
        if (!check.stdout.contains("OK")) {
            return@withContext Result.failure(IllegalStateException("USB HID node $hidNode not active. Enable HID gadget first."))
        }

        var sent = 0
        for (action in actions) {
            when (action) {
                is HidAction.DelayMs -> delay(action.millis)
                is HidAction.KeyStroke -> {
                    val pressHex = toPrintfEscape(encodeReport(action.modifier, action.usageCode))
                    val relHex = toPrintfEscape(RELEASE_REPORT)
                    val res = RootShell.execRoot(
                        "printf '$pressHex' > '$hidNode' && printf '$relHex' > '$hidNode'",
                        timeoutSeconds = 3
                    )
                    if (!res.isSuccess) {
                        return@withContext Result.failure(IllegalStateException("HID write failed: ${res.combined}"))
                    }
                    sent++
                    delay(12)
                }
            }
        }
        onProgress("Sent $sent HID keystrokes to $hidNode")
        Result.success(sent)
    }

    private fun toPrintfEscape(bytes: ByteArray): String =
        bytes.joinToString("") { b -> "\\x%02x".format(b.toInt() and 0xFF) }

    private fun encodeText(text: String): List<HidAction.KeyStroke> {
        val out = mutableListOf<HidAction.KeyStroke>()
        for (ch in text) {
            charToHid(ch)?.let { (mod, code) ->
                out += HidAction.KeyStroke(mod, code)
            }
        }
        return out
    }

    private fun parseChord(line: String): HidAction.KeyStroke? {
        val tokens = line.trim().split(Regex("\\s+|\\+|-")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        var mod = 0
        var keyCode: Byte = 0
        for (raw in tokens) {
            when (val tok = raw.uppercase()) {
                "CTRL", "CONTROL" -> mod = mod or MOD_LCTRL.toInt()
                "SHIFT" -> mod = mod or MOD_LSHIFT.toInt()
                "ALT" -> mod = mod or MOD_LALT.toInt()
                "GUI", "WINDOWS", "SUPER", "META", "COMMAND" -> mod = mod or MOD_LGUI.toInt()
                else -> {
                    val special = SPECIAL_KEYS[tok]
                    if (special != null) {
                        keyCode = special
                    } else if (tok.length == 1) {
                        val mapped = charToHid(tok[0].lowercaseChar())
                        if (mapped != null) {
                            keyCode = mapped.second
                        }
                    }
                }
            }
        }
        if (mod == 0 && keyCode == 0.toByte()) return null
        return HidAction.KeyStroke(mod.toByte(), keyCode)
    }

    fun charToHid(ch: Char): Pair<Byte, Byte>? = when (ch) {
        in 'a'..'z' -> 0.toByte() to (0x04 + (ch - 'a')).toByte()
        in 'A'..'Z' -> MOD_LSHIFT to (0x04 + (ch - 'A')).toByte()
        in '1'..'9' -> 0.toByte() to (0x1E + (ch - '1')).toByte()
        '0' -> 0.toByte() to 0x27.toByte()
        '\n', '\r' -> 0.toByte() to 0x28.toByte()
        '\t' -> 0.toByte() to 0x2B.toByte()
        ' ' -> 0.toByte() to 0x2C.toByte()
        '-' -> 0.toByte() to 0x2D.toByte()
        '_' -> MOD_LSHIFT to 0x2D.toByte()
        '=' -> 0.toByte() to 0x2E.toByte()
        '+' -> MOD_LSHIFT to 0x2E.toByte()
        '[' -> 0.toByte() to 0x2F.toByte()
        '{' -> MOD_LSHIFT to 0x2F.toByte()
        ']' -> 0.toByte() to 0x30.toByte()
        '}' -> MOD_LSHIFT to 0x30.toByte()
        '\\' -> 0.toByte() to 0x31.toByte()
        '|' -> MOD_LSHIFT to 0x31.toByte()
        ';' -> 0.toByte() to 0x33.toByte()
        ':' -> MOD_LSHIFT to 0x33.toByte()
        '\'' -> 0.toByte() to 0x34.toByte()
        '"' -> MOD_LSHIFT to 0x34.toByte()
        '`' -> 0.toByte() to 0x35.toByte()
        '~' -> MOD_LSHIFT to 0x35.toByte()
        ',' -> 0.toByte() to 0x36.toByte()
        '<' -> MOD_LSHIFT to 0x36.toByte()
        '.' -> 0.toByte() to 0x37.toByte()
        '>' -> MOD_LSHIFT to 0x37.toByte()
        '/' -> 0.toByte() to 0x38.toByte()
        '?' -> MOD_LSHIFT to 0x38.toByte()
        '!' -> MOD_LSHIFT to 0x1E.toByte()
        '@' -> MOD_LSHIFT to 0x1F.toByte()
        '#' -> MOD_LSHIFT to 0x20.toByte()
        '$' -> MOD_LSHIFT to 0x21.toByte()
        '%' -> MOD_LSHIFT to 0x22.toByte()
        '^' -> MOD_LSHIFT to 0x23.toByte()
        '&' -> MOD_LSHIFT to 0x24.toByte()
        '*' -> MOD_LSHIFT to 0x25.toByte()
        '(' -> MOD_LSHIFT to 0x26.toByte()
        ')' -> MOD_LSHIFT to 0x27.toByte()
        else -> null
    }

    private val SPECIAL_KEYS: Map<String, Byte> = mapOf(
        "ENTER" to 0x28.toByte(),
        "RETURN" to 0x28.toByte(),
        "ESC" to 0x29.toByte(),
        "ESCAPE" to 0x29.toByte(),
        "BACKSPACE" to 0x2A.toByte(),
        "TAB" to 0x2B.toByte(),
        "SPACE" to 0x2C.toByte(),
        "CAPSLOCK" to 0x39.toByte(),
        "F1" to 0x3A.toByte(),
        "F2" to 0x3B.toByte(),
        "F3" to 0x3C.toByte(),
        "F4" to 0x3D.toByte(),
        "F5" to 0x3E.toByte(),
        "F6" to 0x3F.toByte(),
        "F7" to 0x40.toByte(),
        "F8" to 0x41.toByte(),
        "F9" to 0x42.toByte(),
        "F10" to 0x43.toByte(),
        "F11" to 0x44.toByte(),
        "F12" to 0x45.toByte(),
        "PRINTSCREEN" to 0x46.toByte(),
        "INSERT" to 0x49.toByte(),
        "HOME" to 0x4A.toByte(),
        "PAGEUP" to 0x4B.toByte(),
        "DELETE" to 0x4C.toByte(),
        "END" to 0x4D.toByte(),
        "PAGEDOWN" to 0x4E.toByte(),
        "RIGHT" to 0x4F.toByte(),
        "RIGHTARROW" to 0x4F.toByte(),
        "LEFT" to 0x50.toByte(),
        "LEFTARROW" to 0x50.toByte(),
        "DOWN" to 0x51.toByte(),
        "DOWNARROW" to 0x51.toByte(),
        "UP" to 0x52.toByte(),
        "UPARROW" to 0x52.toByte()
    )
}
