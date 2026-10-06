package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Guarda a ultima medida de cada chat em disco, para a aba Hardware sobreviver ao fechar o app. */
object InferenceStatsStore {
    private const val PREFS = "inference_stats"
    @Volatile private var started = false

    fun init(context: Context) {
        if (started) return
        started = true
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = HashMap<Long, LastInference>()
        for ((k, v) in sp.all) {
            val id = k.removePrefix("c").toLongOrNull() ?: continue
            val json = v as? String ?: continue
            decode(json)?.let { saved[id] = it }
        }
        InferenceStatsHub.seed(saved)
        InferenceStatsHub.persister = { id, v ->
            runCatching { sp.edit().putString("c$id", encode(v)).apply() }
        }
    }

    fun forget(context: Context, conversationId: Long) {
        init(context)
        InferenceStatsHub.forget(conversationId)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove("c$conversationId").apply()
    }

    private fun encode(v: LastInference): String {
        val o = JSONObject()
        o.put("backend", v.backend); o.put("threads", v.threads); o.put("ctx", v.ctx)
        o.put("ttft", v.ttftMs); o.put("pms", v.promptMs); o.put("dms", v.decodeMs)
        o.put("pt", v.promptTokens); o.put("gt", v.generatedTokens)
        o.put("ptps", v.prefillTps); o.put("dtps", v.decodeTps); o.put("otps", v.overallTps)
        v.series?.let { s ->
            val a = JSONArray(); s.tps.forEach { a.put(it.toDouble()) }
            o.put("tps", a)
            o.put("peak", s.peak.toDouble()); o.put("peakI", s.peakIndex)
            o.put("med", s.median.toDouble()); o.put("min", s.min.toDouble()); o.put("minI", s.minIndex)
            o.put("jit", s.jitterMs.toDouble()); o.put("mpt", s.msPerToken.toDouble()); o.put("n", s.count)
        }
        return o.toString()
    }

    private fun decode(json: String): LastInference? = runCatching {
        val o = JSONObject(json)
        val series = if (o.has("tps")) {
            val a = o.getJSONArray("tps")
            TokenSeries(
                tps = List(a.length()) { a.getDouble(it).toFloat() },
                peak = o.getDouble("peak").toFloat(), peakIndex = o.getInt("peakI"),
                median = o.getDouble("med").toFloat(),
                min = o.getDouble("min").toFloat(), minIndex = o.getInt("minI"),
                jitterMs = o.getDouble("jit").toFloat(), msPerToken = o.getDouble("mpt").toFloat(),
                count = o.getInt("n"),
            )
        } else null
        LastInference(
            backend = o.getString("backend"), threads = o.getInt("threads"), ctx = o.getInt("ctx"),
            ttftMs = o.getDouble("ttft"), promptMs = o.getDouble("pms"), decodeMs = o.getDouble("dms"),
            promptTokens = o.getLong("pt"), generatedTokens = o.getLong("gt"),
            prefillTps = o.getDouble("ptps"), decodeTps = o.getDouble("dtps"), overallTps = o.getDouble("otps"),
            series = series,
        )
    }.getOrNull()
}
