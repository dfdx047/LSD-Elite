package com.dfdx047.lsdelite.model

/** Metadata about a model's license, shown on the Licenses screen. */
data class ModelLicenseInfo(
    val licenseName: String,
    val licenseUrl: String?,
    val attribution: String? = null,
) {
    companion object {
        /** One entry per model in [ModelCatalog.fullCatalogForTest]. */
        private val all: Map<String, ModelLicenseInfo> = mapOf(
            // ---------- Chat (commercial / Apache-2.0) ----------
            "Qwen/Qwen3-8B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "Qwen/Qwen3-4B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "Qwen/Qwen2.5-7B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            // ---------- Chat / Coder (non-commercial / Qwen Research) ----------
            "Qwen/Qwen2.5-3B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Qwen Research License (personal edition only)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct/blob/main/LICENSE",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Qwen Research License (personal edition only)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-3B-Instruct/blob/main/LICENSE",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            // ---------- Chat leve / medio (commercial) ----------
            "Qwen/Qwen3-1.7B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "Qwen/Qwen3-0.6B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud",
            ),
            "unsloth/Qwen3.5-2B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Qwen Team, Alibaba Cloud; GGUF: Unsloth",
            ),
            "unsloth/Phi-4-mini-instruct-GGUF" to ModelLicenseInfo(
                licenseName = "MIT License",
                licenseUrl = "https://opensource.org/licenses/MIT",
                attribution = "Microsoft; GGUF: Unsloth",
            ),
            "google/gemma-4-E2B-it-qat-q4_0-gguf" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Google DeepMind",
            ),
            "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "Hugging Face",
            ),
            // ---------- Diffusion (non-commercial) ----------
            "stable_diffusion_v2_1-w8a16-8elite" to ModelLicenseInfo(
                licenseName = "CreativeML Open RAIL++-M + Qualcomm AI Hub terms",
                licenseUrl = "https://huggingface.co/stabilityai/stable-diffusion-2-1",
                attribution = "Stability AI; QNN binaries: Qualcomm",
            ),
        )

        /** Look up by model id; returns null when the entry is missing (useful in tests). */
        fun forModel(id: String): ModelLicenseInfo? = all[id]

        /** All entries, keyed by model id. */
        val entries: Map<String, ModelLicenseInfo> = all
    }
}
