package com.dfdx047.lsdelite.ai_engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InferenceStatsTest {

    private fun stamps(vararg deltasMs: Double): LongArray {
        val out = LongArray(deltasMs.size + 1)
        var t = 1_000_000_000L
        out[0] = t
        deltasMs.forEachIndexed { i, d -> t += (d * 1_000_000).toLong(); out[i + 1] = t }
        return out
    }

    @Test
    fun series_needs_two_tokens() {
        assertNull(InferenceStats.series(LongArray(0)))
        assertNull(InferenceStats.series(longArrayOf(5)))
    }

    @Test
    fun series_two_tokens() {
        val s = InferenceStats.series(stamps(25.0))!!
        assertEquals(1, s.count)
        assertEquals(40f, s.peak, 0.01f)
        assertEquals(40f, s.min, 0.01f)
        assertEquals(40f, s.median, 0.01f)
        assertEquals(0f, s.jitterMs, 0.001f)
        assertEquals(25f, s.msPerToken, 0.01f)
    }

    @Test
    fun series_peak_min_median_and_indexes() {
        // intervalos (ms): 20, 25, 50, 25 -> tok/s: 50, 40, 20, 40
        val s = InferenceStats.series(stamps(20.0, 25.0, 50.0, 25.0))!!
        assertEquals(50f, s.peak, 0.01f); assertEquals(1, s.peakIndex)
        assertEquals(20f, s.min, 0.01f); assertEquals(3, s.minIndex)
        assertEquals(40f, s.median, 0.01f)
        assertEquals(30f, s.msPerToken, 0.01f)
        assertTrue(s.jitterMs > 10f && s.jitterMs < 14f) // desvio-padrao de 20,25,50,25 ~ 11.2
    }

    @Test
    fun series_zero_interval_does_not_blow_up() {
        val s = InferenceStats.series(longArrayOf(10, 10, 20))
        assertNotNull(s)
        assertTrue(s!!.peak.isFinite())
    }

    @Test
    fun downsample_keeps_short_lists_and_averages_long_ones() {
        assertEquals(listOf(1f, 2f, 3f), InferenceStats.downsample(listOf(1f, 2f, 3f), 256))
        val long = List(1000) { it.toFloat() }
        val d = InferenceStats.downsample(long, 100)
        assertEquals(100, d.size)
        assertTrue(d.first() < d.last())
    }

    @Test
    fun lastInference_falls_back_when_sdk_speeds_are_zero() {
        val l = LastInference.from(
            "CPU", 0, 4096, ttftMs = 117.0, promptMs = 117.0, decodeMs = 12_690.0,
            promptTokens = 20, generatedTokens = 512, prefillTps = 0.0, decodeTps = 0.0,
            stampsNs = LongArray(0),
        )
        assertEquals(40.3, l.decodeTps, 0.1)
        assertEquals(171.0, l.prefillTps, 0.5)
        assertEquals(40.0, l.overallTps, 0.2)
        assertNull(l.series)
    }

    @Test
    fun parseMeminfo_and_vmrss() {
        val mem = SysInfoParse.parseMeminfoKb("MemTotal:       11893564 kB\nMemAvailable:    2112000 kB\nSwapTotal: 12582908 kB\nSwapFree:  8000000 kB\nHugePages_Total:       0\n")
        assertEquals(11893564L, mem["MemTotal"])
        assertEquals(2112000L, mem["MemAvailable"])
        assertEquals(0L, mem["HugePages_Total"])
        assertEquals(307200L, SysInfoParse.parseVmRssKb("Name:\tapp\nVmRSS:\t  307200 kB\nThreads:\t80\n"))
        assertNull(SysInfoParse.parseVmRssKb("Name:\tapp\n"))
    }

    @Test
    fun groupCores_sorted_desc_ignoring_zero() {
        val g = SysInfoParse.groupCores(listOf(3_530_000L, 4_320_000, 3_530_000, 0, 3_530_000, 4_320_000))
        assertEquals(listOf(4_320_000L to 2, 3_530_000L to 3), g)
        assertTrue(SysInfoParse.groupCores(emptyList()).isEmpty())
    }

    private fun sample(tps: Double) = LastInference.from(
        backend = "CPU", threads = 4, ctx = 4096, ttftMs = 100.0, promptMs = 100.0, decodeMs = 1000.0,
        promptTokens = 10, generatedTokens = 10, prefillTps = 0.0, decodeTps = tps, stampsNs = LongArray(0),
    )

    @Test
    fun hub_keeps_one_measurement_per_conversation() {
        InferenceStatsHub.activeConversation = 7
        InferenceStatsHub.publish(sample(10.0))
        InferenceStatsHub.activeConversation = 8
        InferenceStatsHub.publish(sample(20.0))
        val m = InferenceStatsHub.byConversation.value
        assertEquals(10.0, m[7]!!.decodeTps, 0.001)
        assertEquals(20.0, m[8]!!.decodeTps, 0.001)
        InferenceStatsHub.forget(7)
        assertNull(InferenceStatsHub.byConversation.value[7])
        InferenceStatsHub.forget(8)
        InferenceStatsHub.activeConversation = -1
    }

    @Test
    fun hub_without_conversation_only_updates_last() {
        InferenceStatsHub.activeConversation = -1
        val before = InferenceStatsHub.byConversation.value.size
        InferenceStatsHub.publish(sample(33.0))
        assertEquals(before, InferenceStatsHub.byConversation.value.size)
        assertEquals(33.0, InferenceStatsHub.last.value!!.decodeTps, 0.001)
    }

    @Test
    fun seed_does_not_overwrite_newer() {
        InferenceStatsHub.activeConversation = 99
        InferenceStatsHub.publish(sample(50.0))
        InferenceStatsHub.seed(mapOf(99L to sample(1.0), 98L to sample(2.0)))
        val m = InferenceStatsHub.byConversation.value
        assertEquals(50.0, m[99]!!.decodeTps, 0.001)
        assertEquals(2.0, m[98]!!.decodeTps, 0.001)
        InferenceStatsHub.forget(99); InferenceStatsHub.forget(98)
        InferenceStatsHub.activeConversation = -1
    }
}
