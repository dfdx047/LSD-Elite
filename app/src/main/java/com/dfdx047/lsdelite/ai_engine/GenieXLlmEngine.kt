package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import com.geniex.sdk.GenieXSdk
import com.geniex.sdk.LlmWrapper
import com.geniex.sdk.ModelManagerWrapper
import com.geniex.sdk.bean.ChatMessage
import com.geniex.sdk.bean.ComputeUnitValue
import com.geniex.sdk.bean.GenerationConfig
import com.geniex.sdk.bean.LlmCreateInput
import com.geniex.sdk.bean.LlmStreamResult
import com.geniex.sdk.bean.ModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Motor real de Chat/Coder: GenieX, o SDK da própria Qualcomm que roda LLMs em NPU ou GPU
 * (nunca CPU — [ComputeUnitValue.CPU] nunca é usado aqui).
 *
 * Modelos GGUF (`runtime_id = "llama_cpp"`) rodam via GPU Adreno com todas as camadas
 * offloadadas (`nGpuLayers = 999`); bundles QAIRT do Qualcomm AI Hub (`runtime_id = "qairt"`)
 * são NPU-only por natureza. Os pesos não são baixados pelo [com.dfdx047.lsdelite.data.repository.ModelRepository]
 * — o próprio GenieX gerencia o cache via [ModelManagerWrapper], resolvido pelo `model_name`
 * (que é o mesmo valor usado como [AiModel.id] no catálogo).
 */
class GenieXLlmEngine(private val context: Context) : LlmEngine {
    override val isNative = true
    override val requiresWeights = true

    private var wrapper: LlmWrapper? = null
    private var loadedKey: String? = null
    private var loadedCtx = 0
    private var currentBackendName = "GenieX"

    override val backendName: String get() = currentBackendName

    private var inference = InferenceSettings()
    override fun configure(settings: InferenceSettings) { inference = settings }

    override suspend fun load(model: AiModel, modelDir: File, thinking: Boolean, requestedBackend: ComputeBackend) {
        HardwareGuard.requireSnapdragon()
        // Sem NPU Hexagon acessivel (ex.: AYN Odin 3) o app NAO bloqueia: cai para CPU.
        // Antes isso causava SIGABRT no backend ggml-hex, por isso GPU/NPU ficam fora nesses aparelhos.
        val backend = if (!HardwareGuard.cdspAvailable &&
            (requestedBackend == ComputeBackend.AUTO || requestedBackend == ComputeBackend.NPU))
            ComputeBackend.CPU else requestedBackend
        if (!HardwareGuard.cdspAvailable) {
            runCatching { android.system.Os.setenv("GGML_HEXAGON_NDEV", "0", true) }
        }
        ensureSdkInitialized(context)

        val key = "${model.id}#$thinking"
        if (loadedKey == key && wrapper != null) return
        unload()

        val paths = ModelManagerWrapper.getPaths(model.id)
            ?: error("Modelo ${model.id} ainda não foi baixado (Ajustes → Gerenciador de modelos)")

        val isQairt = paths.runtime_id == "qairt"
        if (isQairt && !HardwareGuard.cdspAvailable) {
            throw LlmUnsupportedDeviceException("cdsp_missing")
        }
        val params = mapBackendToParams(isQairt, backend)
        
        val config = if (isQairt) {
            loadedCtx = 0
            ModelConfig(nCtx = 0, nGpuLayers = 0, enable_thinking = thinking)
        } else {
            // O LlmService ja entregou os ajustes certos (do chat ou globais) por configure().
            val ctx = inference.ctx.takeIf { it > 0 }?.coerceAtLeast(ContextSize.MIN_CTX) ?: ContextSize.defaultForGguf(model, thinking)
            loadedCtx = ctx
            ModelConfig(nCtx = ctx, nGpuLayers = params.second, enable_thinking = thinking, nThreads = if (inference.threads > 0) inference.threads else if (backend == ComputeBackend.CPU) 4 else 0)
        }
        val computeUnit = params.first

        val bName = if (isQairt) "NPU(QAIRT)" else when(backend) {
            ComputeBackend.CPU -> "CPU"
            ComputeBackend.NPU -> "NPU"
            else -> "GPU(OpenCL)"
        }
        currentBackendName = bName
        
        android.util.Log.d(TAG, "Load model $key with backend=$bName inference=$inference")
        CrashFallbackManager.markPendingBackend(context, bName)

        try {
            val result = LlmWrapper.builder()
                .llmCreateInput(
                    LlmCreateInput(
                        model_name = paths.model_name,
                        model_path = paths.model_path,
                        tokenizer_path = paths.tokenizer_path,
                        config = config,
                        runtime_id = paths.runtime_id,
                        compute_unit = computeUnit,
                    ),
                ).build()

            wrapper = result.getOrThrow()
            loadedKey = key

            // Sucesso: limpa a flag imediatamente
            CrashFallbackManager.clearPendingBackend(context)
            android.util.Log.d(TAG, "Model $key loaded successfully with backend=$bName")
        } catch (e: Throwable) {
            // Load() lançou exceção (não crashou o processo): também limpa a flag.
            android.util.Log.e(TAG, "Load failed for model $key", e)
            CrashFallbackManager.clearPendingBackend(context)
            if (backend == ComputeBackend.NPU && !isQairt && e.message?.contains("not supported", ignoreCase = true) == true) {
                throw LlmUnsupportedDeviceException("NPU não suportada para este modelo neste aparelho.")
            }
            throw e
        }
    }

    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> = flow {
        val active = wrapper ?: error("Modelo não carregado")

        val messages = buildList {
            if (systemPrompt.isNotBlank()) add(ChatMessage(role = "system", systemPrompt))
            turns.forEach { turn -> add(ChatMessage(role = turn.role.toGenieXRole(), turn.text)) }
        }

        val template = active.applyChatTemplate(messages.toTypedArray(), null, false).getOrThrow()
        val promptTokens = template.formattedText.length / 3
        val autoMaxTokens = if (loadedCtx > 0) (loadedCtx - promptTokens - 32).coerceIn(256, 4096) else 4096
        // Limite escolhido nos Ajustes (0 = automatico); nunca passa do que ainda cabe no contexto.
        val room = if (loadedCtx > 0) (loadedCtx - promptTokens - 32).coerceAtLeast(64) else Int.MAX_VALUE
        val maxTokens = if (inference.maxTokens > 0) inference.maxTokens.coerceAtMost(room) else autoMaxTokens
        android.util.Log.d("AutoCompact", "prompt≈$promptTokens tokens, maxTokens=$maxTokens, nCtx=$loadedCtx")
        val config = GenerationConfig(maxTokens = maxTokens)

        // Instante de cada token (para o grafico/jitter da tela de Desempenho); limitado para nao crescer sem fim.
        val stamps = LongArray(8192)
        var nStamps = 0
        active.generateStreamFlow(template.formattedText, config).collect { streamResult ->
            when (streamResult) {
                is LlmStreamResult.Token -> {
                    if (nStamps < stamps.size) stamps[nStamps++] = System.nanoTime()
                    emit(streamResult.text)
                }
                is LlmStreamResult.Error -> throw streamResult.throwable
                is LlmStreamResult.Completed -> runCatching {
                    val p = streamResult.profile
                    InferenceStatsHub.publish(
                        LastInference.from(
                            backend = currentBackendName, threads = inference.threads, ctx = loadedCtx,
                            ttftMs = p.ttftMs.toDouble(), promptMs = p.promptTimeMs.toDouble(),
                            decodeMs = p.decodeTimeMs.toDouble(),
                            promptTokens = p.promptTokens.toLong(), generatedTokens = p.generatedTokens.toLong(),
                            prefillTps = p.prefillSpeed.toDouble(), decodeTps = p.decodingSpeed.toDouble(),
                            stampsNs = stamps.copyOf(nStamps),
                        ),
                    )
                }
            }
        }
    }

    // stopStream() é suspend no SDK real: dispara num escopo próprio para o "parar" não travar a UI.
    private val stopScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun stop() {
        val active = wrapper ?: return
        stopScope.launch { runCatching { active.stopStream() } }
    }

    override suspend fun unload() {
        wrapper?.let { active ->
            active.stopStream()
            active.destroy()
        }
        wrapper = null
        loadedKey = null
        loadedCtx = 0
    }

    private fun Role.toGenieXRole(): String = when (this) {
        Role.USER -> "user"
        Role.ASSISTANT -> "assistant"
        Role.SYSTEM -> "system"
    }

    companion object {
        const val TAG = "GenieXLlmEngine"

        /** Mapeia a escolha de backend para (ComputeUnitValue, nGpuLayers) (função pura testável) */
        fun mapBackendToParams(isQairt: Boolean, backend: ComputeBackend): Pair<String, Int> {
            if (isQairt) return (ComputeUnitValue.NPU.value ?: "npu") to 0
            return when (backend) {
                ComputeBackend.CPU -> (ComputeUnitValue.CPU.value ?: "cpu") to 0
                ComputeBackend.NPU -> (ComputeUnitValue.NPU.value ?: "npu") to 999
                else -> (ComputeUnitValue.GPU.value ?: "gpu") to 999
            }
        }
        
        @Volatile private var initialized = false
        private val initMutex = Any()

        /** Inicializa o SDK uma única vez por processo (idempotente, thread-safe). */
        suspend fun ensureSdkInitialized(context: Context) {
            if (initialized) return
            synchronized(initMutex) {
                if (initialized) return
            }
            suspendCoroutine { cont ->
                GenieXSdk.getInstance().init(
                    context.applicationContext,
                    object : GenieXSdk.InitCallback {
                        override fun onSuccess() {
                            initialized = true
                            cont.resume(Unit)
                        }

                        override fun onFailure(reason: String) {
                            // Não derruba o app: falhas aparecem quando um load() de verdade
                            // for tentado (getPaths/build vão falhar com uma mensagem clara).
                            cont.resume(Unit)
                        }
                    },
                )
            }
        }
    }
}
