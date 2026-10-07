package com.dfdx047.lsdelite.ai_engine

import android.content.Context

/** Guarda os ajustes do auto-compact em SharedPreferences (leitura sincrona). */
object CompactSettingsStore {
    private const val PREFS = "compact_settings"

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context): CompactSettings {
        val p = sp(context)
        val size = runCatching { SummarySize.valueOf(p.getString("size", "") ?: "") }.getOrDefault(SummarySize.MEDIUM)
        return CompactSettings(
            enabled = p.getBoolean("enabled", true),
            thresholdPct = p.getInt("threshold", 50),
            keepRecent = p.getInt("keep", 6),
            size = size,
        ).coerced()
    }

    fun set(context: Context, s: CompactSettings) {
        val c = s.coerced()
        sp(context).edit()
            .putBoolean("enabled", c.enabled)
            .putInt("threshold", c.thresholdPct)
            .putInt("keep", c.keepRecent)
            .putString("size", c.size.name)
            .apply()
    }
}
