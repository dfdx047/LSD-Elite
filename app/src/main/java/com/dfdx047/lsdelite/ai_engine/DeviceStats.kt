package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File

object DeviceStats {
    private fun readText(path: String): String? =
        runCatching { File(path).readText() }.getOrNull()?.takeIf { it.isNotBlank() }

    fun snapshot(context: Context): DeviceSnapshot {
        val mem = readText("/proc/meminfo")?.let { SysInfoParse.parseMeminfoKb(it) }.orEmpty()
        val rss = readText("/proc/self/status")?.let { SysInfoParse.parseVmRssKb(it) }
        val swapTotal = mem["SwapTotal"]?.takeIf { it > 0 }
        val swapUsed = if (swapTotal != null) mem["SwapFree"]?.let { swapTotal - it } else null

        val bat: Intent? = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val temp = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= 29) runCatching { pm?.currentThermalStatus }.getOrNull() else null
        val headroom = if (Build.VERSION.SDK_INT >= 30) {
            runCatching { pm?.getThermalHeadroom(10) }.getOrNull()?.takeIf { !it.isNaN() && it >= 0f }
        } else null

        val freqs = InferenceMath.readCpuMaxFreqsKhz(Runtime.getRuntime().availableProcessors())
        return DeviceSnapshot(
            ramTotalKb = mem["MemTotal"], ramAvailKb = mem["MemAvailable"],
            swapTotalKb = swapTotal, swapUsedKb = swapUsed, rssKb = rss,
            batteryTempC = temp, batteryPct = pct,
            thermalStatus = thermal, thermalHeadroom = headroom,
            cores = SysInfoParse.groupCores(freqs),
        )
    }
}
