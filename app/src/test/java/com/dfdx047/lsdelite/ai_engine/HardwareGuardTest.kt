package com.dfdx047.lsdelite.ai_engine

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse

class HardwareGuardTest {

    /** Store edition must never return a non-commercial model id. */
    @Test
    fun storeEdition_neverReturnsNonCommercialModel() {
        val commercialIds = setOf(
            "Qwen/Qwen3-8B-GGUF", "Qwen/Qwen3-4B-GGUF",
            "Qwen/Qwen2.5-7B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
        )
        val nonCommercialIds = setOf(
            "Qwen/Qwen2.5-3B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF",
        )

        for (tier in ChipTier.entries) {
            for (ramGb in listOf(4, 6, 8, 12, 16)) {
                val result = recommendCoderModelId(tier, ramGb, commercialEdition = true)
                assertFalse("Store edition must not return non-commercial model $result for tier=$tier ram=${ramGb}GB",
                    nonCommercialIds.contains(result))
            }
        }
    }

    /** Store edition returns Qwen3-4B on non-TOP chips regardless of RAM. */
    @Test
    fun storeEdition_nonTopChips_returnsQwen3_4B() {
        for (tier in listOf(ChipTier.HIGH, ChipTier.MID)) {
            for (ramGb in listOf(8, 12, 16)) {
                val result = recommendCoderModelId(tier, ramGb, commercialEdition = true)
                assertEquals("Store edition on $tier with ${ramGb}GB RAM must return Qwen3-4B",
                    "Qwen/Qwen3-4B-GGUF", result)
            }
        }
    }

    /** Store edition TOP chip >= 12GB returns the 7B coder. */
    @Test
    fun storeEdition_topChip_12GB_returnsCoder7B() {
        val result = recommendCoderModelId(ChipTier.TOP, 12, commercialEdition = true)
        assertEquals("Store edition on TOP chip with 12GB must return Coder-7B",
            "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", result)
    }

    /** Personal edition returns the 3B coder on non-TOP chips. */
    @Test
    fun personalEdition_nonTopChips_returnsCoder3B() {
        for (tier in listOf(ChipTier.HIGH, ChipTier.MID)) {
            for (ramGb in listOf(4, 6, 8)) {
                val result = recommendCoderModelId(tier, ramGb, commercialEdition = false)
                assertEquals("Personal edition on $tier with ${ramGb}GB RAM must return Coder-3B",
                    "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", result)
            }
        }
    }

    /** Personal edition TOP chip >= 12GB returns the 7B coder (same as store). */
    @Test
    fun personalEdition_topChip_12GB_returnsCoder7B() {
        val result = recommendCoderModelId(ChipTier.TOP, 12, commercialEdition = false)
        assertEquals("Personal edition on TOP chip with 12GB must return Coder-7B",
            "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", result)
    }

    /** Personal edition TOP chip < 12GB returns the 3B coder. */
    @Test
    fun personalEdition_topChip_lessThan12GB_returnsCoder3B() {
        val result = recommendCoderModelId(ChipTier.TOP, 8, commercialEdition = false)
        assertEquals("Personal edition on TOP chip with 8GB must return Coder-3B",
            "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", result)
    }
}
