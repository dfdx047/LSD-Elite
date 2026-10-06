package com.dfdx047.lsdelite.ai_engine

import java.util.Locale

/** Uma secao do relatorio de desempenho: titulo + linhas (rotulo, valor). */
data class PerfSection(val title: String, val rows: List<Pair<String, String>>, val note: String? = null)

/**
 * Monta o relatorio (usado na tela e na exportacao TXT/HTML) a partir das medidas. Pura:
 * os rotulos chegam por [t] (chave -> texto no idioma do usuario), entao e testavel sem Android.
 */
object PerfExport {
    private fun tps(v: Double) = String.format(Locale.US, "%.1f tok/s", v)
    private fun ms(v: Double) = String.format(Locale.US, "%.0f ms", v)
    private fun mem(kb: Long) =
        if (kb >= 1024L * 1024L) String.format(Locale.US, "%.1f GB", kb / 1024.0 / 1024.0) else "${kb / 1024} MB"

    fun sections(l: LastInference?, d: DeviceSnapshot?, t: (String) -> String): List<PerfSection> {
        val out = ArrayList<PerfSection>()
        if (l != null) {
            val last = ArrayList<Pair<String, String>>()
            last += t("decode") to tps(l.decodeTps)
            l.series?.let { s ->
                last += t("ms_token") to ms(s.msPerToken.toDouble())
                last += t("jitter") to "±" + ms(s.jitterMs.toDouble())
                last += t("peak") to tps(s.peak.toDouble()) + " (#${s.peakIndex})"
                last += t("median") to tps(s.median.toDouble())
                last += t("min") to tps(s.min.toDouble()) + " (#${s.minIndex})"
            }
            out += PerfSection(t("last"), last)
            out += PerfSection(
                t("prefill"),
                listOf(
                    t("ttft") to ms(l.ttftMs),
                    t("prompt") to l.promptTokens.toString(),
                    t("speed") to tps(l.prefillTps),
                ),
            )
            val totals = ArrayList<Pair<String, String>>()
            totals += t("total_time") to String.format(Locale.US, "%.1f s", (l.promptMs + l.decodeMs) / 1000.0)
            totals += t("overall") to tps(l.overallTps)
            totals += t("gen_tokens") to l.generatedTokens.toString()
            totals += t("engine") to l.backend
            totals += t("threads") to (if (l.threads > 0) l.threads.toString() else t("auto"))
            if (l.ctx > 0) totals += t("ctx") to InferenceMath.formatCtx(l.ctx)
            out += PerfSection(t("totals"), totals)
        }
        if (d != null) {
            val m = ArrayList<Pair<String, String>>()
            if (d.ramAvailKb != null && d.ramTotalKb != null) m += t("ram_free") to "${mem(d.ramAvailKb)} / ${mem(d.ramTotalKb)}"
            if (d.swapTotalKb != null && d.swapUsedKb != null) m += t("swap") to "${mem(d.swapUsedKb)} / ${mem(d.swapTotalKb)}"
            d.rssKb?.let { m += t("rss") to mem(it) }
            if (m.isNotEmpty()) out += PerfSection(t("memory"), m)

            val dv = ArrayList<Pair<String, String>>()
            val bat = listOfNotNull(
                d.batteryTempC?.let { String.format(Locale.US, "%.1f °C", it) },
                d.batteryPct?.let { "$it%" },
            )
            if (bat.isNotEmpty()) dv += t("battery") to bat.joinToString(" · ")
            var note: String? = null
            d.thermalStatus?.let { st ->
                dv += t("thermal") to t("th" + st.coerceIn(0, 4))
                if (st >= 2) note = t("throttle")
            }
            d.thermalHeadroom?.let { dv += t("headroom") to String.format(Locale.US, "%.0f%%", it * 100f) }
            if (d.cores.isNotEmpty()) {
                dv += t("cores") to d.cores.joinToString(" + ") { (khz, n) ->
                    n.toString() + "×" + String.format(Locale.US, "%.1f GHz", khz / 1_000_000.0)
                }
            }
            if (dv.isNotEmpty()) out += PerfSection(t("device"), dv, note)
        }
        return out
    }

    fun toText(title: String, sections: List<PerfSection>): String = buildString {
        appendLine(title)
        appendLine("=".repeat(title.length.coerceAtLeast(3)))
        for (s in sections) {
            appendLine()
            appendLine(s.title)
            for ((k, v) in s.rows) appendLine("  $k: $v")
            s.note?.let { appendLine("  ! $it") }
        }
    }

    fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Grafico de linha em SVG puro (sem JavaScript), ou "" quando ha menos de 2 pontos. */
    fun svgChart(values: List<Float>, width: Int = 640, height: Int = 160): String {
        if (values.size < 2) return ""
        val maxV = values.max().coerceAtLeast(0.1f)
        val step = width.toDouble() / (values.size - 1)
        val pts = values.mapIndexed { i, v ->
            String.format(Locale.US, "%.1f,%.1f", i * step, height - (v / maxV) * (height - 8) - 4)
        }.joinToString(" ")
        return "<svg viewBox=\"0 0 $width $height\" width=\"100%\" role=\"img\" aria-label=\"tok/s\">" +
            "<line x1=\"0\" y1=\"${height - 1}\" x2=\"$width\" y2=\"${height - 1}\" stroke=\"#555\"/>" +
            "<polyline fill=\"none\" stroke=\"#8ab4ff\" stroke-width=\"2\" stroke-linejoin=\"round\" points=\"$pts\"/></svg>"
    }

    fun toHtml(title: String, subtitle: String, sections: List<PerfSection>, chart: List<Float>?, chartTitle: String): String =
        buildString {
            appendLine("<!doctype html><html><head><meta charset=\"utf-8\">")
            appendLine("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            appendLine("<title>${escapeHtml(title)}</title><style>")
            appendLine("body{font-family:system-ui,sans-serif;background:#111;color:#eee;max-width:720px;margin:0 auto;padding:16px}")
            appendLine("h1{font-size:1.3rem;margin-bottom:0}h2{font-size:1rem;color:#8ab4ff;margin:24px 0 6px}")
            appendLine(".sub{color:#999;margin:2px 0 12px}table{width:100%;border-collapse:collapse}")
            appendLine("td{padding:5px 0;border-bottom:1px solid #2a2a2a}td+td{text-align:right}.note{color:#e0a050;font-size:.9rem}")
            appendLine("</style></head><body>")
            appendLine("<h1>${escapeHtml(title)}</h1><p class=\"sub\">${escapeHtml(subtitle)}</p>")
            for ((idx, s) in sections.withIndex()) {
                appendLine("<h2>${escapeHtml(s.title)}</h2><table>")
                for ((k, v) in s.rows) appendLine("<tr><td>${escapeHtml(k)}</td><td>${escapeHtml(v)}</td></tr>")
                appendLine("</table>")
                s.note?.let { appendLine("<p class=\"note\">${escapeHtml(it)}</p>") }
                if (idx == 0 && chart != null && chart.size >= 2) {
                    appendLine("<h2>${escapeHtml(chartTitle)}</h2>")
                    appendLine(svgChart(chart))
                }
            }
            appendLine("</body></html>")
        }

    /** Nome de arquivo seguro: letras/numeros/hifen, sem espacos nem acentos, com data. */
    fun fileBase(title: String, stamp: String): String {
        val slug = title.lowercase(Locale.ROOT)
            .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
            .joinToString("").replace(Regex("-+"), "-").trim('-').take(32)
        return "lsd-elite-" + (if (slug.isEmpty()) "chat" else slug) + "-" + stamp
    }
}
