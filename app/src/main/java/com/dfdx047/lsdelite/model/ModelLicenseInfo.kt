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
                attribution = "TODO(copyright): confirm — Qwen Team (Apache-2.0)",
            ),
            "Qwen/Qwen3-4B-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "TODO(copyright): confirm — Qwen Team (Apache-2.0)",
            ),
            "Qwen/Qwen2.5-7B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "TODO(copyright): confirm — Qwen Team (Apache-2.0)",
            ),
            "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Apache License 2.0",
                licenseUrl = "https://opensource.org/licenses/Apache-2.0",
                attribution = "TODO(copyright): confirm — Qwen Team (Apache-2.0)",
            ),
            // ---------- Chat / Coder (non-commercial / Qwen Research) ----------
            "Qwen/Qwen2.5-3B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Qwen Research License (personal edition only)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct/blob/main/LICENSE",
                attribution = "TODO(copyright): confirm — Qwen Team",
            ),
            "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF" to ModelLicenseInfo(
                licenseName = "Qwen Research License (personal edition only)",
                licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-3B-Instruct/blob/main/LICENSE",
                attribution = "TODO(copyright): confirm — Qwen Team",
            ),
            // ---------- Diffusion (non-commercial) ----------
            "stable_diffusion_v2_1-w8a16-8elite" to ModelLicenseInfo(
                licenseName = "CreativeML Open RAIL++-M + Qualcomm AI Hub terms",
                licenseUrl = "https://huggingface.co/stabilityai/stable-diffusion-2-1/blob/main/LICENSE.md",
                attribution = "TODO(copyright): confirm — Stability AI; binários: TODO(copyright): confirm Qualcomm copyright",
            ),
        )

        /** Look up by model id; returns null when the entry is missing (useful in tests). */
        fun forModel(id: String): ModelLicenseInfo? = all[id]

        /** All entries, keyed by model id. */
        val entries: Map<String, ModelLicenseInfo> = all
    }
}
