package com.dfdx047.lsdelite.ai_engine

import android.graphics.Bitmap
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Parte de conteúdo multimodal enviada ao modelo. */
sealed interface ContentPart {
    data class Text(val text: String) : ContentPart
    /** JPEG em Base64 (já redimensionado para a resolução do encoder de visão). */
    data class Image(val base64Jpeg: String) : ContentPart
}

data class LlmTurn(val role: Role, val parts: List<ContentPart>) {
    val text: String get() = parts.filterIsInstance<ContentPart.Text>().joinToString("\n") { it.text }
}

/** Motor de texto/código (GenieX — NPU ou GPU Snapdragon, nunca CPU). */
interface LlmEngine {
    val backendName: String
    val isNative: Boolean
    /** false = motor de demonstração, não precisa dos pesos baixados. */
    val requiresWeights: Boolean

    /** [thinking] só tem efeito em modelos com [AiModel.supportsThinking] (Qwen3). */
    suspend fun load(model: AiModel, modelDir: File, thinking: Boolean, backend: ComputeBackend = ComputeBackend.AUTO)
    /** Emite os deltas de texto conforme os tokens são gerados. */
    fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String>
    /** Ajustes de inferencia (threads/contexto/limite de tokens); vale na proxima carga/geracao. */
    fun configure(settings: InferenceSettings) = Unit
    /** Pede para o modelo parar de gerar o quanto antes. */
    fun stop() = Unit
    suspend fun unload()
}

sealed interface DiffusionEvent {
    data class Step(val step: Int, val total: Int, val preview: Bitmap?) : DiffusionEvent
    data class Done(val bitmap: Bitmap, val seed: Long) : DiffusionEvent
}

/** Configurações de uma geração de imagem (expostas na tela de Imagens). */
data class DiffusionParams(
    val prompt: String,
    val negativePrompt: String = "",
    val steps: Int = 20,
    val guidanceScale: Float = 7.5f,
    val seed: Long,
    /** Diagnóstico: o modelo prevê "v" (v-prediction) em vez de ruído. */
    val vPrediction: Boolean = false,
    /** Diagnóstico: dividir o latente por 0.18215 antes do VAE. */
    val vaeScaling: Boolean = false,
)

/** Motor de difusão (Stable Diffusion via Qualcomm AI Engine Direct / QNN HTP na NPU Hexagon). */
interface DiffusionEngine {
    val backendName: String
    val isNative: Boolean
    val requiresWeights: Boolean

    suspend fun load(modelDir: File)
    fun generate(params: DiffusionParams): Flow<DiffusionEvent>
    suspend fun unload()
}
