package com.dfdx047.lsdelite.ai_engine

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InferenceMathTest {

    @Test
    fun kv_qwen3_8b_4096_f16() {
        // Qwen3-8B: 36 camadas, 8 cabecas KV, dim 128 -> 2*36*8*128*4096*2 = 603.979.776 bytes = 576 MiB
        assertEquals(603_979_776L, InferenceMath.kvBytes(36, 8, 128, 4096))
        assertEquals(576, InferenceMath.kvMiB(36, 8, 128, 4096))
    }

    @Test
    fun kv_qwen25_3b_matches_log() {
        // O log do Odin mostrou 144 MiB para 36 camadas / 4096 celulas (2 cabecas KV, dim 128).
        assertEquals(144, InferenceMath.kvMiB(36, 2, 128, 4096))
    }

    @Test
    fun kv_invalid_inputs_are_zero() {
        assertEquals(0L, InferenceMath.kvBytes(0, 8, 128, 4096))
        assertEquals(0L, InferenceMath.kvBytes(36, 0, 128, 4096))
        assertEquals(0L, InferenceMath.kvBytes(36, 8, 128, 0))
    }

    @Test
    fun formatCtx_labels() {
        assertEquals("1k", InferenceMath.formatCtx(1024))
        assertEquals("4k", InferenceMath.formatCtx(4096))
        assertEquals("32k", InferenceMath.formatCtx(32768))
        assertEquals("3000", InferenceMath.formatCtx(3000))
    }

    @Test
    fun recommendThreads_skips_efficiency_cores() {
        // 2 prime + 3 performance + 3 eficiencia (estilo big.LITTLE)
        val f = listOf(4300L, 4300, 3500, 3500, 3500, 2200, 2200, 2200).map { it * 1000 }
        assertEquals(5, InferenceMath.recommendThreads(f, 8))
    }

    @Test
    fun recommendThreads_all_fast_cores() {
        val f = listOf(4320L, 4320, 3530, 3530, 3530, 3530, 3530, 3530).map { it * 1000 }
        assertEquals(8, InferenceMath.recommendThreads(f, 8))
    }

    @Test
    fun recommendThreads_unreadable_falls_back() {
        assertEquals(4, InferenceMath.recommendThreads(listOf(0L, 0, 0, 0, 0, 0, 0, 0), 8))
        assertEquals(2, InferenceMath.recommendThreads(emptyList(), 2))
        assertEquals(1, InferenceMath.recommendThreads(emptyList(), 0))
    }

    // ---------------- GGUF ----------------
    private fun ByteArrayOutputStream.le(v: Long, n: Int) { for (i in 0 until n) write(((v shr (8 * i)) and 0xFF).toInt()) }
    private fun ByteArrayOutputStream.str(s: String) { le(s.length.toLong(), 8); write(s.toByteArray()) }

    private fun gguf(extra: ByteArrayOutputStream.() -> Unit, kvCount: Long): ByteArray {
        val o = ByteArrayOutputStream()
        o.write("GGUF".toByteArray()); o.le(3, 4); o.le(0, 8); o.le(kvCount, 8)
        o.extra()
        return o.toByteArray()
    }

    @Test
    fun gguf_reads_qwen3_with_key_length() {
        val bytes = gguf({
            str("general.architecture"); le(8, 4); str("qwen3")
            str("qwen3.block_count"); le(4, 4); le(36, 4)
            str("qwen3.context_length"); le(4, 4); le(40960, 4)
            str("qwen3.embedding_length"); le(4, 4); le(2560, 4)
            str("qwen3.attention.head_count"); le(4, 4); le(32, 4)
            str("qwen3.attention.head_count_kv"); le(4, 4); le(8, 4)
            str("qwen3.attention.key_length"); le(4, 4); le(128, 4)
            str("tokenizer.ggml.model"); le(8, 4); str("gpt2")
        }, 8)
        val info = GgufMeta.parse(bytes.inputStream())
        assertNotNull(info)
        assertEquals(36, info!!.layers)
        assertEquals(8, info.kvHeads)
        assertEquals(128, info.headDim) // key_length vence emb/heads (2560/32 = 80)
        assertEquals(40960, info.contextLength)
    }

    @Test
    fun gguf_without_key_length_uses_embedding_over_heads_and_skips_floats() {
        val bytes = gguf({
            str("general.architecture"); le(8, 4); str("qwen2")
            str("qwen2.block_count"); le(4, 4); le(36, 4)
            str("qwen2.rope.freq_base"); le(6, 4); le(0x49742400, 4) // float32
            str("qwen2.embedding_length"); le(4, 4); le(2048, 4)
            str("qwen2.attention.head_count"); le(4, 4); le(16, 4)
            str("qwen2.attention.head_count_kv"); le(4, 4); le(2, 4)
            str("tokenizer.ggml.tokens"); le(9, 4)
        }, 7)
        val info = GgufMeta.parse(bytes.inputStream())
        assertEquals(GgufMeta.Info(36, 2, 128, 0), info)
    }

    @Test
    fun gguf_array_of_kv_heads_takes_max() {
        val bytes = gguf({
            str("general.architecture"); le(8, 4); str("gemma3")
            str("gemma3.block_count"); le(4, 4); le(4, 4)
            str("gemma3.embedding_length"); le(4, 4); le(256, 4)
            str("gemma3.attention.head_count"); le(4, 4); le(4, 4)
            str("gemma3.attention.head_count_kv"); le(9, 4); le(4, 4); le(3, 8); le(1, 4); le(2, 4); le(1, 4)
        }, 5)
        val info = GgufMeta.parse(bytes.inputStream())
        assertEquals(2, info!!.kvHeads)
    }

    @Test
    fun gguf_bad_magic_or_truncated_returns_null() {
        assertNull(GgufMeta.parse("NOPE0000".toByteArray().inputStream()))
        val ok = gguf({ str("general.architecture"); le(8, 4); str("qwen3") }, 3)
        assertNull(runCatching { GgufMeta.parse(ok.inputStream()) }.getOrNull())
    }
}
