package com.dfdx047.lsdelite.ai_engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfExportTest {
    private val t: (String) -> String = { it }

    private fun stamps(vararg deltasMs: Double): LongArray {
        val out = LongArray(deltasMs.size + 1)
        var x = 1_000_000_000L
        out[0] = x
        deltasMs.forEachIndexed { i, d -> x += (d * 1_000_000).toLong(); out[i + 1] = x }
        return out
    }

    private val last = LastInference.from(
        backend = "GPU(OpenCL)", threads = 0, ctx = 4096, ttftMs = 250.0, promptMs = 250.0, decodeMs = 2000.0,
        promptTokens = 50, generatedTokens = 20, prefillTps = 200.0, decodeTps = 10.0,
        stampsNs = stamps(100.0, 100.0, 50.0, 200.0),
    )

    @Test
    fun sections_without_data_are_empty() {
        assertTrue(PerfExport.sections(null, null, t).isEmpty())
    }

    @Test
    fun sections_have_last_prefill_totals() {
        val s = PerfExport.sections(last, null, t)
        assertEquals(listOf("last", "prefill", "totals"), s.map { it.title })
        val rows = s[0].rows.toMap()
        assertEquals("10.0 tok/s", rows["decode"])
        assertEquals("20.0 tok/s (#3)", rows["peak"])
        assertEquals("5.0 tok/s (#4)", rows["min"])
        assertEquals("auto", s[2].rows.toMap()["threads"])
        assertEquals("4k", s[2].rows.toMap()["ctx"])
    }

    @Test
    fun device_rows_skip_missing_and_flag_throttle() {
        val d = DeviceSnapshot(null, null, null, null, 2048L * 1024, 41.5f, 80, 3, null, listOf(2_000_000L to 4, 1_000_000L to 2))
        val s = PerfExport.sections(null, d, t)
        assertEquals(listOf("memory", "device"), s.map { it.title })
        assertEquals(listOf("rss" to "2.0 GB"), s[0].rows)
        val dev = s[1]
        assertEquals("41.5 °C · 80%", dev.rows.toMap()["battery"])
        assertEquals("th3", dev.rows.toMap()["thermal"])
        assertEquals("throttle", dev.note)
        assertEquals("4×2.0 GHz + 2×1.0 GHz", dev.rows.toMap()["cores"])
    }

    @Test
    fun text_has_title_sections_and_rows() {
        val txt = PerfExport.toText("Relatorio", PerfExport.sections(last, null, t))
        assertTrue(txt.startsWith("Relatorio\n"))
        assertTrue(txt.contains("decode: 10.0 tok/s"))
    }

    @Test
    fun html_escapes_and_has_chart_after_first_section() {
        val sec = listOf(PerfSection("A<b>", listOf("k&" to "\"v\"")), PerfSection("B", listOf("x" to "y")))
        val html = PerfExport.toHtml("T<>", "sub", sec, listOf(1f, 2f, 3f), "grafico")
        assertFalse(html.contains("<b>"))
        assertTrue(html.contains("A&lt;b&gt;"))
        assertTrue(html.contains("k&amp;"))
        assertTrue(html.contains("&quot;v&quot;"))
        assertTrue(html.indexOf("<polyline") in (html.indexOf("A&lt;b&gt;") + 1) until html.indexOf(">B<"))
    }

    @Test
    fun svg_needs_two_points() {
        assertEquals("", PerfExport.svgChart(listOf(1f)))
        assertTrue(PerfExport.svgChart(listOf(1f, 2f)).contains("<polyline"))
    }

    @Test
    fun file_base_is_safe() {
        assertEquals("lsd-elite-ol-mundo-s", PerfExport.fileBase("Olá, Mundo!", "s"))
        assertEquals("lsd-elite-chat-x", PerfExport.fileBase("???", "x"))
        assertTrue(PerfExport.fileBase("a/b\\c", "s").none { it == '/' || it == '\\' || it == ' ' })
    }
}
