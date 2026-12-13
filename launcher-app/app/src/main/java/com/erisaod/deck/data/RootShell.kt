/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
    val combined: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trimEnd())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(stderr.trimEnd())
            }
        }
}

object RootShell {

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    suspend fun isRootAvailable(forceRecheck: Boolean = false): Boolean {
        if (!forceRecheck) {
            cachedRootAvailable?.let { return it }
        }
        val result = execRoot("id", timeoutSeconds = 4)
        val ok = result.isSuccess && result.stdout.contains("uid=0")
        cachedRootAvailable = ok
        return ok
    }

    suspend fun exec(command: String, timeoutSeconds: Long = 15): ShellResult =
        runProcess(arrayOf("/system/bin/sh", "-c", command), timeoutSeconds)

    suspend fun execRoot(command: String, timeoutSeconds: Long = 20): ShellResult =
        runProcess(arrayOf("su", "-c", command), timeoutSeconds)

    suspend fun execRootGlobalNs(command: String, timeoutSeconds: Long = 25): ShellResult {
        val mm = runProcess(arrayOf("su", "--mount-master", "-c", command), timeoutSeconds)
        if (mm.isSuccess || !mm.stderr.contains("mount-master", ignoreCase = true)) {
            return mm
        }
        return execRoot(command, timeoutSeconds)
    }

    suspend fun execKali(
        kaliCommand: String,
        chrootPath: String = "/data/local/nhsystem/kali-arm64",
        timeoutSeconds: Long = 45
    ): ShellResult {
        val escaped = kaliCommand.replace("'", "'\"'\"'")
        val script = """
            if command -v bootkali_bash >/dev/null 2>&1; then
                bootkali_bash -c '$escaped'
            elif [ -d "$chrootPath/bin" ]; then
                export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                export HOME=/root
                export TERM=xterm-256color
                chroot "$chrootPath" /bin/bash -lc '$escaped'
            else
                echo "ERR: Kali chroot not found at $chrootPath" >&2
                exit 127
            fi
        """.trimIndent()
        return execRootGlobalNs(script, timeoutSeconds)
    }

    suspend fun execRootStreaming(
        command: String,
        onLine: (String) -> Unit,
        timeoutSeconds: Long = 60
    ): Int = withContext(Dispatchers.IO) {
        try {
            val pb = ProcessBuilder("su", "-c", command)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    line?.let { onLine(stripAnsi(it)) }
                }
            }
            if (!proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                onLine("[TIMEOUT after ${timeoutSeconds}s]")
                return@withContext 124
            }
            proc.exitValue()
        } catch (e: Exception) {
            onLine("[EXEC ERROR: ${e.message}]")
            -1
        }
    }

    private suspend fun runProcess(cmd: Array<String>, timeoutSeconds: Long): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                val proc = ProcessBuilder(*cmd).start()
                val outBuf = StringBuilder()
                val errBuf = StringBuilder()

                val tOut = Thread {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { r ->
                        var line: String?
                        while (r.readLine().also { line = it } != null) {
                            outBuf.append(line).append('\n')
                        }
                    }
                }
                val tErr = Thread {
                    BufferedReader(InputStreamReader(proc.errorStream)).use { r ->
                        var line: String?
                        while (r.readLine().also { line = it } != null) {
                            errBuf.append(line).append('\n')
                        }
                    }
                }
                tOut.start()
                tErr.start()

                val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    return@withContext ShellResult(124, outBuf.toString(), "Timed out after ${timeoutSeconds}s")
                }
                tOut.join(1000)
                tErr.join(1000)
                ShellResult(proc.exitValue(), outBuf.toString().trimEnd(), errBuf.toString().trimEnd())
            } catch (e: Exception) {
                ShellResult(-1, "", e.message ?: "Process failed")
            }
        }

    fun stripAnsi(input: String): String =
        input.replace(Regex("\u001B\\[[;\\d]*[ -/]*[@-~]"), "")
}
