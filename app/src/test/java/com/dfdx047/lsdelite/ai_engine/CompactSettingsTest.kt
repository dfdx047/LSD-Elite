package com.dfdx047.lsdelite.ai_engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactSettingsTest {
    @Test
    fun defaults_keep_previous_behaviour() {
        val s = CompactSettings()
        assertTrue(s.enabled)
        assertEquals(0.5, s.thresholdRatio, 0.0001)
        assertEquals(6, s.keepRecent)
        assertEquals(400, s.summaryMaxTokens)
        assertEquals(1500, s.summaryMaxChars)
    }

    @Test
    fun coerced_clamps_numbers() {
        val s = CompactSettings(thresholdPct = 5, keepRecent = 99).coerced()
        assertEquals(CompactSettings.THRESHOLD_MIN, s.thresholdPct)
        assertEquals(CompactSettings.KEEP_MAX, s.keepRecent)
        val t = CompactSettings(thresholdPct = 500, keepRecent = 0).coerced()
        assertEquals(CompactSettings.THRESHOLD_MAX, t.thresholdPct)
        assertEquals(CompactSettings.KEEP_MIN, t.keepRecent)
    }

    @Test
    fun ratio_is_always_inside_limits() {
        assertEquals(0.2, CompactSettings(thresholdPct = 0).thresholdRatio, 0.0001)
        assertEquals(0.9, CompactSettings(thresholdPct = 100).thresholdRatio, 0.0001)
    }

    @Test
    fun longer_summaries_are_bigger() {
        val v = SummarySize.values()
        for (i in 1 until v.size) {
            assertTrue(v[i].maxTokens > v[i - 1].maxTokens)
            assertTrue(v[i].maxChars > v[i - 1].maxChars)
            assertTrue(v[i].words > v[i - 1].words)
        }
    }
}
