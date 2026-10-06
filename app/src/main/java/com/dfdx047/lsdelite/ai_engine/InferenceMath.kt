package com.dfdx047.lsdelite.ai_engine

import java.io.File
import kotlin.math.ceil

/** Contas puras dos Ajustes de inferencia (sem Android, testaveis na JVM). */
object InferenceMath {
    /** Opcoes de contexto oferecidas nos Ajustes. */
    val CONTEXT_STEPS = listOf(1024, 2048, 4096, 8192, 16384, 32768)

    /** Bytes por elemento do KV cache em f16. */
    const val KV_F16_BYTES = 2.0

    /** KV cache = 2 (K e V) x camadas x cabecas KV x dimensao da cabeca x bytes x contexto. */
    fun kvBytes(layers: Int, kvHeads: Int, headDim: Int, ctx: Int, bytesPerElement: Double = KV_F16_BYTES): Long {
        if (layers <= 0 || kvHeads <= 0 || headDim <= 0 || ctx <= 0) return 0L
        return (2.0 * layers * kvHeads * headDim * ctx * bytesPerElement).toLong()
    }

    fun kvMiB(layers: Int, kvHeads: Int, headDim: Int, ctx: Int): Int =
        ceil(kvBytes(layers, kvHeads, headDim, ctx) / (1024.0 * 1024.0)).toInt()

    /** "1k", "4k", "16k"; abaixo de 1024 mostra o numero puro. */
    fun formatCtx(n: Int): String = if (n >= 1024 && n % 1024 == 0) "${n / 1024}k" else n.toString()

    /**
     * Threads sugeridos: nucleos "rapidos" = os que chegam a pelo menos 75% da maior frequencia.
     * Nucleos de eficiencia ficam de fora (usar todos costuma piorar o tok/s).
     * Sem leitura de frequencia (SELinux), cai em no maximo 4.
     */
    fun recommendThreads(maxFreqsKhz: List<Long>, cpuCount: Int): Int {
        val cpus = cpuCount.coerceAtLeast(1)
        val freqs = maxFreqsKhz.filter { it > 0 }
        if (freqs.isEmpty()) return minOf(4, cpus)
        val top = freqs.max()
        val fast = freqs.count { it * 4 >= top * 3 }
        return fast.coerceIn(1, cpus)
    }

    /** Frequencia maxima de cada nucleo em kHz (vazio/0 quando o sistema nao deixa ler). */
    fun readCpuMaxFreqsKhz(cpuCount: Int): List<Long> = (0 until cpuCount).map { i ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong()
        }.getOrDefault(0L)
    }
}
