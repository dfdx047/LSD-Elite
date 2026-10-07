package com.dfdx047.lsdelite.model

import com.dfdx047.lsdelite.BuildConfig
import com.dfdx047.lsdelite.ai_engine.ContextSize

enum class ModelKind { LLM_CHAT, LLM_CODER, DIFFUSION }

/** Canal do modelo: estável (testado, padrão) ou recente (acabou de sair, via catálogo remoto). */
enum class ModelChannel { STABLE, LATEST }

/** De onde o downloader busca os pesos. */
sealed interface ModelSource {
    /** Repositório HuggingFace: todos os arquivos listados pela API são baixados. */
    data class HuggingFace(val repo: String, val revision: String = "main") : ModelSource

    /** Pacote .zip único (ex.: context binaries QNN do Qualcomm AI Hub), extraído após o download. */
    data class ZipUrl(val url: String) : ModelSource

    /**
     * Modelo gerenciado pelo próprio GenieX (`ModelManagerWrapper`), não pelo downloader OkHttp
     * deste app — nem os pesos passam pela pasta `filesDir/models/<id>`.
     *
     * @param modelName "org/repo" no formato que o hub do GenieX espera (deve bater com [AiModel.id]).
     * @param runtimeId "llama_cpp" (GGUF, roda em NPU/GPU via llama.cpp) ou "qairt" (bundle
     *   pré-compilado do Qualcomm AI Hub, só NPU).
     * @param precision quantização a pedir no pull (ex.: "Q4_K_M"), só relevante para "llama_cpp".
     * @param hub "AUTO" (GenieX decide pelo nome) ou "AIHUB" (força Qualcomm AI Hub).
     * @param chipset obrigatório quando [hub] resolve para AI Hub (ex.: "SM8750" = 8 Elite).
     */
    data class GenieX(
        val modelName: String,
        val runtimeId: String = "llama_cpp",
        val precision: String? = null,
        val hub: String = "AUTO",
        val chipset: String? = null,
    ) : ModelSource
}

data class AiModel(
    /** Para [ModelSource.GenieX], deve ser igual a [ModelSource.GenieX.modelName] — é a chave
     *  usada tanto no catálogo quanto na cache do `ModelManagerWrapper` do GenieX. */
    val id: String,
    val displayName: String,
    /** Nome curto mostrado no topo do chat (seletor de modelo). */
    val shortName: String,
    /** Uma linha explicando para que serve o modelo. */
    val tagline: String,
    val kind: ModelKind,
    val source: ModelSource,
    val approxSizeBytes: Long,
    val supportsVision: Boolean = false,
    /** Qwen3: suporta o modo "pensar mais" (raciocínio em <think> antes da resposta). */
    val supportsThinking: Boolean = false,
    /** Licença dos pesos (ver docs/COMMERCIAL.md). */
    val license: String,
    /** true só quando a licença permite vender o app com o modelo. Define a edição "store". */
    val commercialUse: Boolean,
    val channel: ModelChannel = ModelChannel.STABLE,
) {
    /** RAM total recomendada no aparelho (flag usada nos avisos do seletor/gerenciador). */
    val recommendedRamGb: Int
        get() = if (approxSizeBytes <= 2_700L * 1024 * 1024) 8 else 12

    /** Modelo "pesado" (> 3 GB): usa contexto menor e pode causar lentidão/caleamento em chips abaixo do 8 Elite. */
    val isHeavy: Boolean get() = approxSizeBytes > ContextSize.HEAVY_THRESHOLD_BYTES
}

object ModelCatalog {
    private const val MB = 1024L * 1024

    private val fullCatalog: List<AiModel> = listOf(
        // ---------- Chat ----------
        AiModel(
            id = "Qwen/Qwen3-8B-GGUF",
            displayName = "Qwen3 8B (GGUF Q4_K_M · GenieX)",
            shortName = "Qwen3 8B",
            tagline = "O mais capaz · tem modo pensar",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen3-8B-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 5_030 * MB,
            supportsThinking = true,
        ),
        AiModel(
            id = "Qwen/Qwen3-4B-GGUF",
            displayName = "Qwen3 4B (GGUF Q4_K_M · GenieX)",
            shortName = "Qwen3 4B",
            tagline = "Rápido · tem modo pensar",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen3-4B-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 2_500 * MB,
            supportsThinking = true,
        ),
        AiModel(
            id = "Qwen/Qwen2.5-7B-Instruct-GGUF",
            displayName = "Qwen 2.5 Chat 7B (GGUF Q4_K_M · GenieX)",
            shortName = "Qwen 2.5 7B",
            tagline = "Respostas diretas, sem raciocínio",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen2.5-7B-Instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 4_680 * MB,
        ),
        AiModel(
            id = "Qwen/Qwen2.5-3B-Instruct-GGUF",
            displayName = "Qwen 2.5 Chat 3B (GGUF Q4_K_M · leve)",
            shortName = "Qwen 2.5 3B",
            tagline = "O mais leve e rápido",
            license = "Qwen Research (não comercial)",
            commercialUse = false,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen2.5-3B-Instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 2_000 * MB,
        ),
        AiModel(
            id = "Qwen/Qwen3-1.7B-GGUF",
            displayName = "Qwen3 1.7B (GGUF Q8_0 · leve)",
            shortName = "Qwen3 1.7B",
            tagline = "Leve e rápido · tem modo pensar",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen3-1.7B-GGUF", precision = "Q8_0"),
            approxSizeBytes = 1_760 * MB,
            supportsThinking = true,
        ),
        AiModel(
            id = "Qwen/Qwen3-0.6B-GGUF",
            displayName = "Qwen3 0.6B (GGUF Q8_0 · ultraleve)",
            shortName = "Qwen3 0.6B",
            tagline = "Ultraleve · para aparelhos modestos",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen3-0.6B-GGUF", precision = "Q8_0"),
            approxSizeBytes = 570 * MB,
            supportsThinking = true,
        ),
        AiModel(
            id = "unsloth/Phi-4-mini-instruct-GGUF",
            displayName = "Phi-4 mini 3.8B (GGUF Q4_K_M · médio)",
            shortName = "Phi-4 mini",
            tagline = "Médio · forte em raciocínio e lógica",
            license = "MIT",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "unsloth/Phi-4-mini-instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 2_500 * MB,
            channel = ModelChannel.LATEST,
        ),
        AiModel(
            id = "unsloth/Qwen3.5-2B-GGUF",
            displayName = "Qwen3.5 2B (GGUF Q4_K_M · leve)",
            shortName = "Qwen3.5 2B",
            tagline = "Geração nova · leve e capaz",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "unsloth/Qwen3.5-2B-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 1_795 * MB,
            channel = ModelChannel.LATEST,
        ),
        AiModel(
            id = "google/gemma-4-E2B-it-qat-q4_0-gguf",
            displayName = "Gemma 4 E2B (GGUF Q4_0 · médio)",
            shortName = "Gemma 4 E2B",
            tagline = "Google · bom em vários idiomas",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "google/gemma-4-E2B-it-qat-q4_0-gguf", precision = "Q4_0"),
            approxSizeBytes = 3_350 * MB,
            channel = ModelChannel.LATEST,
        ),
        AiModel(
            id = "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF",
            displayName = "SmolLM2 1.7B (GGUF Q4_K_M · leve)",
            shortName = "SmolLM2 1.7B",
            tagline = "Pequeno e econômico",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CHAT,
            source = ModelSource.GenieX(modelName = "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 1_007 * MB,
            channel = ModelChannel.LATEST,
        ),
        // ---------- Código ----------
        AiModel(
            id = "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF",
            displayName = "Qwen 2.5 Coder 7B (GGUF Q4_K_M · GenieX)",
            shortName = "Qwen Coder 7B",
            tagline = "Especialista em código",
            license = "Apache-2.0",
            commercialUse = true,
            kind = ModelKind.LLM_CODER,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 4_680 * MB,
        ),
        AiModel(
            id = "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF",
            displayName = "Qwen 2.5 Coder 3B (GGUF Q4_K_M · leve)",
            shortName = "Qwen Coder 3B",
            tagline = "Código, mais leve e rápido",
            license = "Qwen Research (não comercial)",
            commercialUse = false,
            kind = ModelKind.LLM_CODER,
            source = ModelSource.GenieX(modelName = "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", precision = "Q4_K_M"),
            approxSizeBytes = 2_000 * MB,
        ),
        // ---------- Imagens ----------
        AiModel(
            id = "stable_diffusion_v2_1-w8a16-8elite",
            displayName = "Stable Diffusion 2.1 (w8a16 · QNN 8 Elite)",
            shortName = "Stable Diffusion 2.1",
            tagline = "Imagens 512×512 na NPU Hexagon",
            license = "CreativeML Open RAIL++-M + Qualcomm AI Hub (other, não confirmada)",
            commercialUse = false,
            kind = ModelKind.DIFFUSION,
            // Context binaries pré-compilados pela Qualcomm para o 8 Elite (NPU Hexagon).
            // A versão muda com os releases do AI Hub: veja release_assets.json em
            // huggingface.co/qualcomm/Stable-Diffusion-v2.1
            source = ModelSource.ZipUrl(
                "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/" +
                    "stable_diffusion_v2_1/releases/v0.62.2/" +
                    "stable_diffusion_v2_1-qnn_context_binary-w8a16-qualcomm_snapdragon_8_elite_for_galaxy.zip",
            ),
            approxSizeBytes = 834 * MB,
        ),
    )

    /**
     * Catálogo visível nesta edição: a edição "store" (Play Store) só mostra modelos com
     * licença comercial; a "personal" mostra tudo.
     */
    /** Modelos vindos do catálogo remoto assinado (ver RemoteCatalog), aplicados ao abrir o app. */
    @Volatile
    private var remote: List<AiModel> = emptyList()

    /**
     * Filtra o catálogo removendo modelos não-comerciais quando [commercialEdition] é true.
     * Função pura (sem dependência de BuildConfig) para teste unitário direto.
     */
    fun filterForEdition(list: List<AiModel>, commercialEdition: Boolean): List<AiModel> =
        list.filter { !commercialEdition || it.commercialUse }

    @Volatile
    private var merged: List<AiModel> = filterForEdition(fullCatalog, BuildConfig.COMMERCIAL_EDITION)

    /** Catálogo completo (sem filtro) para testes unitários. */
    val fullCatalogForTest: List<AiModel> = fullCatalog

    /** Chamado uma vez no início do app, antes de qualquer tela, com o catálogo remoto em cache. */
    fun install(remoteModels: List<AiModel>) {
        remote = remoteModels
        val byId = remoteModels.associateBy { it.id }
        val replaced = fullCatalog.map { byId[it.id] ?: it }
        val extra = remoteModels.filter { r -> fullCatalog.none { it.id == r.id } }
        merged = filterForEdition(replaced + extra, BuildConfig.COMMERCIAL_EDITION)
    }

    val all: List<AiModel> get() = merged

    /** A edição atual tem algum gerador de imagem? (A tela/atalho de Imagens some se não tiver.) */
    val imagesAvailable: Boolean get() = all.any { it.kind == ModelKind.DIFFUSION } && BuildConfig.QNN_ENABLED && BuildConfig.IMAGES_ENABLED

    /** Modelos de texto (chat + código), na ordem do seletor. */
    val textModels: List<AiModel> get() = all.filter { it.kind != ModelKind.DIFFUSION }

    fun byId(id: String): AiModel? = all.firstOrNull { it.id == id }

    fun ofKind(kind: ModelKind): List<AiModel> = all.filter { it.kind == kind }
}
