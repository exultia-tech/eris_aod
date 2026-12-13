/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.ConsumerIrManager
import android.os.BatteryManager
import com.erisaod.deck.model.NetInterfaceInfo
import com.erisaod.deck.model.TelemetryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SystemTelemetryManager(private val context: Context) {

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    private val dateFmt = SimpleDateFormat("EEE dd MMM", Locale.US)

    suspend fun sample(isDefaultHome: Boolean): TelemetryState = withContext(Dispatchers.IO) {
        val now = Date()
        val battIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = battIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalMb = mi.totalMem / (1024L * 1024L)
        val usedMb = (mi.totalMem - mi.availMem) / (1024L * 1024L)

        val loadAvg = runCatching {
            File("/proc/loadavg").readText().trim().split(" ").firstOrNull() ?: "0.00"
        }.getOrDefault("0.00")

        val hasRoot = RootShell.isRootAvailable()
        val magiskVer = if (hasRoot) {
            RootShell.execRoot("magisk -v 2>/dev/null || echo ROOT", timeoutSeconds = 3)
                .stdout.lineSequence().firstOrNull()?.take(18) ?: "ROOT"
        } else {
            "NO-ROOT"
        }

        val selinux = runCatching {
            val r = RootShell.exec("getenforce 2>/dev/null", timeoutSeconds = 2)
            r.stdout.ifBlank { "Enforcing" }
        }.getOrDefault("Unknown")

        val hasHid = File("/dev/hidg0").exists() ||
            (hasRoot && RootShell.execRoot("[ -c /dev/hidg0 ] && echo 1", 2).stdout.trim() == "1")
        val hasVhci = File("/dev/vhci").exists() ||
            (hasRoot && RootShell.execRoot("[ -c /dev/vhci ] && echo 1", 2).stdout.trim() == "1")
        val hasCdcAcm = File("/dev/ttyACM0").exists() ||
            (hasRoot && RootShell.execRoot("ls /dev/ttyACM* 2>/dev/null | head -n1", 2).stdout.isNotBlank())

        val irMgr = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        val hasIr = runCatching { irMgr?.hasIrEmitter() == true }.getOrDefault(false)

        val ifaces = readNetworkInterfaces()
        val primaryIp = ifaces.firstOrNull { it.name.startsWith("wlan") }?.ipv4
            ?: ifaces.firstOrNull { it.name.startsWith("usb") || it.name.startsWith("rndis") }?.ipv4
            ?: ifaces.firstOrNull { it.name.startsWith("ccmni") || it.name.startsWith("rmnet") }?.ipv4
            ?: ifaces.firstOrNull()?.ipv4
            ?: "127.0.0.1"

        TelemetryState(
            clockText = timeFmt.format(now),
            dateText = dateFmt.format(now).uppercase(Locale.US),
            batteryPercent = pct,
            isCharging = charging,
            batteryTempC = tempTenths / 10f,
            memUsedMb = usedMb,
            memTotalMb = totalMb,
            cpuLoadText = loadAvg,
            hasRoot = hasRoot,
            magiskVersion = magiskVer,
            selinuxMode = selinux,
            hasHidGadget = hasHid,
            hasVhciNode = hasVhci,
            hasCdcAcmNode = hasCdcAcm,
            hasOnboardIr = hasIr,
            interfaces = ifaces,
            primaryIp = primaryIp,
            isDefaultHome = isDefaultHome
        )
    }

    private fun readNetworkInterfaces(): List<NetInterfaceInfo> {
        val out = mutableListOf<NetInterfaceInfo>()
        runCatching {
            val nis = NetworkInterface.getNetworkInterfaces() ?: return out
            while (nis.hasMoreElements()) {
                val ni = nis.nextElement()
                if (ni.isLoopback || !ni.isUp) continue
                val ipv4 = ni.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress }
                    ?.hostAddress ?: continue
                val isWifi = ni.name.startsWith("wlan") || ni.name.startsWith("wl")
                out += NetInterfaceInfo(
                    name = ni.name,
                    ipv4 = ipv4,
                    isUp = ni.isUp,
                    isWireless = isWifi,
                    isMonitorMode = ni.name.endsWith("mon")
                )
            }
        }
        return out.sortedBy { it.name }
    }
}
