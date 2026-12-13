/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.erisaod.deck.model.AppCategory
import com.erisaod.deck.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppDiscoveryRepository(private val context: Context) {

    companion object {
        const val PKG_NETHUNTER = "com.offsec.nethunter"
        const val PKG_NHTERM = "com.offsec.nhterm"
        const val PKG_KEX = "com.offsec.nethunter.kex"
        const val PKG_NHSTORE = "com.offsec.nethunter.store"
        const val PKG_MAGISK = "com.topjohnwu.magisk"
        const val PKG_TERMUX = "com.termux"
        const val PKG_FLIPPER_OFFICIAL = "com.flipperdevices.app"

        private val TOOL_PREFIXES = listOf(
            "com.offsec.", "com.termux", "com.topjohnwu.magisk",
            "com.flipperdevices.", "com.wireguard", "org.proxydroid",
            "com.vrem.wifianalyzer", "juloo.keyboard2", "io.github.sds100.keymapper"
        )

        private val COMMS_KEYWORDS = listOf(
            "dialer", "phone", "messaging", "mms", "signal", "telegram",
            "whatsapp", "contacts", "mail", "browser", "firefox", "chrome", "jelly"
        )

        private val SYSTEM_KEYWORDS = listOf(
            "settings", "gargoyle", "treble", "camera", "files", "documentsui",
            "clock", "deskclock", "calculator", "gallery", "recorder"
        )

        val DEFAULT_SPEED_DIALS: Map<Char, List<String>> = mapOf(
            'T' to listOf(PKG_NHTERM, PKG_TERMUX),
            'N' to listOf(PKG_NETHUNTER),
            'K' to listOf(PKG_KEX),
            'M' to listOf(PKG_MAGISK),
            'F' to listOf(PKG_FLIPPER_OFFICIAL),
            'S' to listOf("com.android.settings"),
            'B' to listOf("org.mozilla.firefox", "org.lineageos.jelly", "com.android.chrome"),
            'P' to listOf("com.android.dialer", "com.google.android.dialer")
        )
    }

    suspend fun loadLaunchableApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val selfPkg = context.packageName

        val speedDialLookup = mutableMapOf<String, Char>()
        DEFAULT_SPEED_DIALS.forEach { (ch, candidates) ->
            val found = candidates.firstOrNull { cand ->
                activities.any { it.activityInfo.packageName == cand }
            }
            if (found != null) speedDialLookup[found] = ch
        }

        activities
            .asSequence()
            .filter { it.activityInfo.packageName != selfPkg }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val pkg = ri.activityInfo.packageName
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                AppEntry(
                    packageName = pkg,
                    label = label,
                    icon = icon,
                    category = classify(pkg),
                    speedDialKey = speedDialLookup[pkg]
                )
            }
            .sortedWith(compareBy<AppEntry> { it.category.ordinal }.thenBy { it.label.lowercase() })
            .toList()
    }

    fun isPackageInstalled(packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)

    fun launchPackage(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchNetHunterTerminalCommand(command: String): Boolean {
        val directIntent = Intent("com.offsec.nhterm.RUN_SCRIPT_NH").apply {
            setPackage(PKG_NHTERM)
            putExtra("com.offsec.nhterm.iInitialCommand", command)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(directIntent); true }.getOrDefault(false)) {
            return true
        }
        return launchPackage(PKG_NHTERM) || launchPackage(PKG_TERMUX)
    }

    fun openHomeSettings() {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun isDefaultHome(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    private fun classify(pkg: String): AppCategory {
        val low = pkg.lowercase()
        return when {
            TOOL_PREFIXES.any { low.startsWith(it) } -> AppCategory.CYBERDECK
            COMMS_KEYWORDS.any { low.contains(it) } -> AppCategory.COMMS
            SYSTEM_KEYWORDS.any { low.contains(it) } -> AppCategory.SYSTEM
            else -> AppCategory.GENERAL
        }
    }
}
