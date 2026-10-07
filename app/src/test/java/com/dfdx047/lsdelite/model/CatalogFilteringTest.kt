package com.dfdx047.lsdelite.model

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse

class CatalogFilteringTest {

    @Test
    fun commercial_models_have_commercialUse_true() {
        val catalog = ModelCatalog.fullCatalogForTest
        val commercialIds = setOf(
            "Qwen/Qwen3-8B-GGUF", "Qwen/Qwen3-4B-GGUF",
            "Qwen/Qwen2.5-7B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
        )
        for (id in commercialIds) {
            val model = catalog.firstOrNull { it.id == id }
            assertTrue("Catalog must contain $id: $catalog", model != null)
            assertTrue("Model $id must have commercialUse=true", model!!.commercialUse)
        }
    }

    @Test
    fun non_commercial_models_have_commercialUse_false() {
        val catalog = ModelCatalog.fullCatalogForTest
        val nonCommercialIds = setOf(
            "Qwen/Qwen2.5-3B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF",
            "stable_diffusion_v2_1-w8a16-8elite",
        )
        for (id in nonCommercialIds) {
            val model = catalog.firstOrNull { it.id == id }
            assertTrue("Catalog must contain $id: $catalog", model != null)
            assertFalse("Model $id must have commercialUse=false", model!!.commercialUse)
        }
    }

    @Test
    fun all_diffusion_models_have_commercialUse_false() {
        val catalog = ModelCatalog.fullCatalogForTest
        val diffusionModels = catalog.filter { it.kind == ModelKind.DIFFUSION }
        assertTrue("Catalog must contain at least one DIFFUSION model", diffusionModels.isNotEmpty())
        for (model in diffusionModels) {
            assertFalse("DIFFUSION model ${model.id} must have commercialUse=false", model.commercialUse)
        }
    }

    @Test
    fun filterForEdition_store_has_only_commercial_text_models_no_diffusion() {
        val storeCatalog = ModelCatalog.filterForEdition(ModelCatalog.fullCatalogForTest, commercialEdition = true)
        assertEquals("Store deve ter exatamente 10 modelos", 10, storeCatalog.size)
        assertTrue("Todos devem ser LLM_CHAT ou LLM_CODER", storeCatalog.all {
            it.kind == ModelKind.LLM_CHAT || it.kind == ModelKind.LLM_CODER
        })
        assertFalse("Nao deve haver DIFFUSION na store", storeCatalog.any { it.kind == ModelKind.DIFFUSION })
        val expectedIds = setOf(
            "Qwen/Qwen3-8B-GGUF", "Qwen/Qwen3-4B-GGUF",
            "Qwen/Qwen2.5-7B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
            "Qwen/Qwen3-1.7B-GGUF", "Qwen/Qwen3-0.6B-GGUF", "unsloth/Phi-4-mini-instruct-GGUF",
            "unsloth/Qwen3.5-2B-GGUF", "google/gemma-4-E2B-it-qat-q4_0-gguf",
            "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF",
        )
        assertEquals("Store deve ter os comerciais corretos", expectedIds, storeCatalog.map { it.id }.toSet())
    }

    @Test
    fun filterForEdition_personal_has_all_models() {
        val personalCatalog = ModelCatalog.filterForEdition(ModelCatalog.fullCatalogForTest, commercialEdition = false)
        assertEquals("Personal deve ter todos os 13 modelos", 13, personalCatalog.size)
        assertEquals("Personal deve ter 12 textos", 12, personalCatalog.count { it.kind != ModelKind.DIFFUSION })
        assertEquals("Personal deve ter 1 DIFFUSION", 1, personalCatalog.count { it.kind == ModelKind.DIFFUSION })
    }
}
