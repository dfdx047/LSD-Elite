package com.dfdx047.lsdelite.ai_engine

import java.io.File
import java.io.InputStream

/**
 * Le so o necessario do cabecalho de um arquivo GGUF (camadas, cabecas KV, dimensao da cabeca,
 * contexto maximo do modelo) para estimar o KV cache. Para de ler ao chegar nas chaves
 * `tokenizer.*`, entao nao percorre os vocabularios gigantes.
 */
object GgufMeta {
    data class Info(val layers: Int, val kvHeads: Int, val headDim: Int, val contextLength: Int)

    fun read(path: String): Info? = runCatching {
        File(path).inputStream().buffered(1 shl 16).use { parse(it) }
    }.getOrNull()

    internal fun parse(input: InputStream): Info? {
        val r = Reader(input)
        if (r.u32() != 0x46554747L) return null // "GGUF"
        if (r.u32() < 2L) return null
        r.u64() // numero de tensores
        val kvCount = r.u64()
        var arch: String? = null
        val ints = HashMap<String, Long>()
        var i = 0L
        while (i < kvCount) {
            i++
            val key = r.string()
            if (key.startsWith("tokenizer.")) break
            val type = r.u32().toInt()
            when (type) {
                8 -> { val s = r.string(); if (key == "general.architecture") arch = s }
                9 -> {
                    val elem = r.u32().toInt()
                    val n = r.u64()
                    var max = 0L
                    var k = 0L
                    while (k < n) {
                        k++
                        if (elem == 8) r.string() else max = maxOf(max, r.scalar(elem))
                    }
                    if (elem != 8) ints[key] = max
                }
                else -> ints[key] = r.scalar(type)
            }
        }
        val a = arch ?: return null
        val layers = ints["$a.block_count"] ?: return null
        val heads = ints["$a.attention.head_count"] ?: return null
        val kvHeads = ints["$a.attention.head_count_kv"] ?: heads
        val emb = ints["$a.embedding_length"]
        val headDim = ints["$a.attention.key_length"] ?: (if (emb != null && heads > 0) emb / heads else return null)
        if (layers <= 0 || kvHeads <= 0 || headDim <= 0) return null
        return Info(layers.toInt(), kvHeads.toInt(), headDim.toInt(), (ints["$a.context_length"] ?: 0L).toInt())
    }

    private class Reader(private val inp: InputStream) {
        private val b = ByteArray(8)
        private fun fill(n: Int) {
            var got = 0
            while (got < n) {
                val c = inp.read(b, got, n - got)
                if (c < 0) throw java.io.EOFException()
                got += c
            }
        }
        private fun le(n: Int): Long {
            fill(n)
            var v = 0L
            for (k in n - 1 downTo 0) v = (v shl 8) or (b[k].toLong() and 0xFF)
            return v
        }
        fun u32(): Long = le(4)
        fun u64(): Long = le(8)
        fun string(): String {
            val len = u64()
            if (len < 0 || len > (1 shl 20)) throw java.io.IOException("string grande demais")
            val bytes = ByteArray(len.toInt())
            var got = 0
            while (got < bytes.size) {
                val c = inp.read(bytes, got, bytes.size - got)
                if (c < 0) throw java.io.EOFException()
                got += c
            }
            return String(bytes, Charsets.UTF_8)
        }
        /** Le um valor escalar; floats viram 0 (nao interessam aqui). */
        fun scalar(type: Int): Long = when (type) {
            0, 1, 7 -> le(1)
            2, 3 -> le(2)
            4, 5 -> le(4)
            6 -> { le(4); 0L }
            10, 11 -> le(8)
            12 -> { le(8); 0L }
            else -> throw java.io.IOException("tipo GGUF desconhecido: $type")
        }
    }
}
