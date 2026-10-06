package com.dfdx047.lsdelite.ai_engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/** Velocidade token a token de uma resposta (para o grafico da tela de Desempenho). */
data class TokenSeries(
    /** tok/s por token, reduzido a no maximo ~256 pontos para o grafico. */
    val tps: List<Float>,
    val peak: Float,
    val peakIndex: Int,
    val median: Float,
    val min: Float,
    val minIndex: Int,
    val jitterMs: Float,
    val msPerToken: Float,
    val count: Int,
)

/** Medidas da ultima resposta gerada (do SDK + do ritmo real dos tokens). */
data class LastInference(
    val backend: String,
    val threads: Int,
    val ctx: Int,
    val ttftMs: Double,
    val promptMs: Double,
    val decodeMs: Double,
    val promptTokens: Long,
    val generatedTokens: Long,
    val prefillTps: Double,
    val decodeTps: Double,
    val overallTps: Double,
    val series: TokenSeries?,
) {
    companion object {
        fun from(
            backend: String, threads: Int, ctx: Int,
            ttftMs: Double, promptMs: Double, decodeMs: Double,
            promptTokens: Long, generatedTokens: Long,
            prefillTps: Double, decodeTps: Double,
            stampsNs: LongArray,
        ): LastInference {
            val decode = if (decodeTps > 0.0) decodeTps
            else if (decodeMs > 0.0) generatedTokens * 1000.0 / decodeMs else 0.0
            val prefill = if (prefillTps > 0.0) prefillTps
            else if (promptMs > 0.0) promptTokens * 1000.0 / promptMs else 0.0
            val total = promptMs + decodeMs
            val overall = if (total > 0.0) generatedTokens * 1000.0 / total else 0.0
            return LastInference(
                backend, threads, ctx, ttftMs, promptMs, decodeMs, promptTokens, generatedTokens,
                prefill, decode, overall, InferenceStats.series(stampsNs),
            )
        }
    }
}

object InferenceStats {
    /** [stampsNs]: instante (nanossegundos) em que chegou cada token. Precisa de pelo menos 2. */
    fun series(stampsNs: LongArray, maxPoints: Int = 256): TokenSeries? {
        if (stampsNs.size < 2) return null
        val n = stampsNs.size - 1
        val deltasMs = DoubleArray(n) { ((stampsNs[it + 1] - stampsNs[it]) / 1_000_000.0).coerceAtLeast(0.1) }
        val tps = FloatArray(n) { (1000.0 / deltasMs[it]).toFloat() }
        var peakI = 0
        var minI = 0
        for (i in 1 until n) {
            if (tps[i] > tps[peakI]) peakI = i
            if (tps[i] < tps[minI]) minI = i
        }
        val sorted = tps.sortedArray()
        val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2f
        val mean = deltasMs.average()
        val variance = deltasMs.sumOf { (it - mean) * (it - mean) } / n
        return TokenSeries(
            tps = downsample(tps.toList(), maxPoints),
            peak = tps[peakI], peakIndex = peakI + 1,
            median = median,
            min = tps[minI], minIndex = minI + 1,
            jitterMs = sqrt(variance).toFloat(),
            msPerToken = mean.toFloat(),
            count = n,
        )
    }

    /** Reduz a [maxPoints] tirando a media de cada bloco. */
    fun downsample(values: List<Float>, maxPoints: Int): List<Float> {
        if (maxPoints < 2 || values.size <= maxPoints) return values
        val out = ArrayList<Float>(maxPoints)
        for (b in 0 until maxPoints) {
            val from = (b.toLong() * values.size / maxPoints).toInt()
            val to = ((b + 1).toLong() * values.size / maxPoints).toInt().coerceAtLeast(from + 1)
            var sum = 0f
            for (i in from until to) sum += values[i]
            out.add(sum / (to - from))
        }
        return out
    }
}

/** Leitura instantanea do aparelho (sem root). Campos ilegiveis ficam null e somem da tela. */
data class DeviceSnapshot(
    val ramTotalKb: Long?,
    val ramAvailKb: Long?,
    val swapTotalKb: Long?,
    val swapUsedKb: Long?,
    val rssKb: Long?,
    val batteryTempC: Float?,
    val batteryPct: Int?,
    val thermalStatus: Int?,
    val thermalHeadroom: Float?,
    val cores: List<Pair<Long, Int>>,
)

/** Ponte entre o motor (que mede) e as telas de Desempenho (que mostram), com a medida de cada chat. */
object InferenceStatsHub {
    private val _last = MutableStateFlow<LastInference?>(null)
    val last: StateFlow<LastInference?> = _last.asStateFlow()

    private val _byConversation = MutableStateFlow<Map<Long, LastInference>>(emptyMap())
    val byConversation: StateFlow<Map<Long, LastInference>> = _byConversation.asStateFlow()

    /** Chat que esta gerando agora (definido pelo LlmService dentro do lock); -1 = nenhum. */
    @Volatile var activeConversation: Long = -1L

    /** Gancho para gravar em disco (definido no Android); recebe (chat, medida). */
    @Volatile var persister: ((Long, LastInference) -> Unit)? = null

    fun publish(v: LastInference) {
        _last.value = v
        val id = activeConversation
        if (id >= 0) {
            _byConversation.value = _byConversation.value + (id to v)
            persister?.invoke(id, v)
        }
    }

    /** Carrega o que estava salvo em disco, sem sobrescrever medidas mais novas. */
    fun seed(saved: Map<Long, LastInference>) {
        if (saved.isEmpty()) return
        _byConversation.value = saved + _byConversation.value
    }

    fun forget(conversationId: Long) {
        _byConversation.value = _byConversation.value - conversationId
    }
}

/** Leitura de /proc e /sys em funcoes puras (testaveis). */
object SysInfoParse {
    /** "MemAvailable:   123456 kB" -> {"MemAvailable": 123456}. */
    fun parseMeminfoKb(text: String): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (line in text.lineSequence()) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val num = line.substring(i + 1).trim().split(' ', '\t').firstOrNull()?.toLongOrNull() ?: continue
            out[line.substring(0, i).trim()] = num
        }
        return out
    }

    /** VmRSS de /proc/self/status, em kB. */
    fun parseVmRssKb(text: String): Long? = parseMeminfoKb(text)["VmRSS"]

    /** Agrupa frequencias iguais: [(freqKhz, quantidade)] da maior para a menor. Ignora 0. */
    fun groupCores(freqsKhz: List<Long>): List<Pair<Long, Int>> =
        freqsKhz.filter { it > 0 }.groupingBy { it }.eachCount().toList().sortedByDescending { it.first }
}
