package com.dfdx047.lsdelite.model

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse

class CatalogFilteringTest {

    @Test
    fun allModels_haveCorrectCommercialFlags() {
        val commercialIds = setOf(
            "Qwen/Qwen3-8B-GGUF", "Qwen/Qwen3-4B-GGUF",
            "Qwen/Qwen2.5-7B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
        )
        val nonCommercialIds = setOf(
            "Qwen/Qwen2.5-3B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF",
            "stable_diffusion_v2_1-w8a16-8elite",
        )
        val allModels = listOf(
            AiModel(id = "Qwen/Qwen3-8B-GGUF", displayName = "Qwen3 8B", shortName = "Qwen3 8B",
                tagline = "", kind = ModelKind.LLM_CHAT, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 5_030L * 1024 * 1024, license = "Apache-2.0", commercialUse = true),
            AiModel(id = "Qwen/Qwen3-4B-GGUF", displayName = "Qwen3 4B", shortName = "Qwen3 4B",
                tagline = "", kind = ModelKind.LLM_CHAT, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 2_500L * 1024 * 1024, license = "Apache-2.0", commercialUse = true),
            AiModel(id = "Qwen/Qwen2.5-7B-Instruct-GGUF", displayName = "Qwen 2.5 7B", shortName = "Qwen 2.5 7B",
                tagline = "", kind = ModelKind.LLM_CHAT, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 4_680L * 1024 * 1024, license = "Apache-2.0", commercialUse = true),
            AiModel(id = "Qwen/Qwen2.5-3B-Instruct-GGUF", displayName = "Qwen 2.5 3B", shortName = "Qwen 2.5 3B",
                tagline = "", kind = ModelKind.LLM_CHAT, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 2_000L * 1024 * 1024, license = "Qwen Research", commercialUse = false),
            AiModel(id = "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", displayName = "Qwen Coder 7B", shortName = "Qwen Coder 7B",
                tagline = "", kind = ModelKind.LLM_CODER, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 4_680L * 1024 * 1024, license = "Apache-2.0", commercialUse = true),
            AiModel(id = "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", displayName = "Qwen Coder 3B", shortName = "Qwen Coder 3B",
                tagline = "", kind = ModelKind.LLM_CODER, source = ModelSource.HuggingFace("test"),
                approxSizeBytes = 2_000L * 1024 * 1024, license = "Qwen Research", commercialUse = false),
            AiModel(id = "stable_diffusion_v2_1-w8a16-8elite", displayName = "SD 2.1", shortName = "Stable Diffusion 2.1",
                tagline = "", kind = ModelKind.DIFFUSION, source = ModelSource.ZipUrl("https://example.com/test.zip"),
                approxSizeBytes = 834L * 1024 * 1024, license = "CreativeML", commercialUse = false),
        )
        for (id in commercialIds) {
            assertTrue("Modelo $id deve ter commercialUse=true",
                allModels.first { it.id == id }.commercialUse)
        }
        for (id in nonCommercialIds) {
            assertFalse("Modelo $id deve ter commercialUse=false",
                allModels.first { it.id == id }.commercialUse)
        }
    }

    @Test
    fun filterForEdition_store_has_only_4_text_models_no_diffusion() {
        val storeCatalog = ModelCatalog.filterForEdition(ModelCatalog.fullCatalogForTest, commercialEdition = true)
        assertEquals("Store deve ter exatamente 4 modelos", 4, storeCatalog.size)
        assertTrue("Todos devem ser LLM_CHAT ou LLM_CODER", storeCatalog.all {
            it.kind == ModelKind.LLM_CHAT || it.kind == ModelKind.LLM_CODER
        })
        assertFalse("Nao deve haver DIFFUSION na store", storeCatalog.any { it.kind == ModelKind.DIFFUSION })
        val expectedIds = setOf(
            "Qwen/Qwen3-8B-GGUF", "Qwen/Qwen3-4B-GGUF",
            "Qwen/Qwen2.5-7B-Instruct-GGUF", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
        )
        assertEquals("Store deve ter os 4 comerciais corretos", expectedIds, storeCatalog.map { it.id }.toSet())
    }

    @Test
    fun filterForEdition_personal_has_all_models() {
        val personalCatalog = ModelCatalog.filterForEdition(ModelCatalog.fullCatalogForTest, commercialEdition = false)
        assertEquals("Personal deve ter todos os 7 modelos", 7, personalCatalog.size)
        assertEquals("Personal deve ter 6 textos", 6, personalCatalog.count { it.kind != ModelKind.DIFFUSION })
        assertEquals("Personal deve ter 1 DIFFUSION", 1, personalCatalog.count { it.kind == ModelKind.DIFFUSION })
    }

    @Test
    fun no_diffusion_model_has_commercialUse_true() {
        val diffusion = AiModel(id = "stable_diffusion_v2_1-w8a16-8elite", displayName = "SD 2.1", shortName = "SD 2.1",
            tagline = "", kind = ModelKind.DIFFUSION, source = ModelSource.ZipUrl("https://example.com/test.zip"),
            approxSizeBytes = 834L * 1024 * 1024, license = "CreativeML", commercialUse = false)
        assertFalse("Nenhum DIFFUSION deve ter commercialUse=true", diffusion.commercialUse)
    }
}
