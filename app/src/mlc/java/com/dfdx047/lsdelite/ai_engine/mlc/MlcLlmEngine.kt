package com.dfdx047.lsdelite.ai_engine.mlc

import ai.mlc.mlcllm.MLCEngine
import ai.mlc.mlcllm.OpenAIProtocol
import android.content.Context
import com.dfdx047.lsdelite.ai_engine.ContentPart
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.LlmEngine
import com.dfdx047.lsdelite.ai_engine.LlmTurn
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Motor real: MLC LLM (TVM Unity) executando o Qwen quantizado na GPU Adreno.
 *
 * O runtime do mlc4j é compilado para `android` com OpenCL (Adreno) — a inferência nunca
 * cai para a CPU. O nome da biblioteca do modelo (model_lib) é lido de
 * `assets/mlc-app-config.json`, gerado por `mlc_llm package` a partir de mlc-package-config.json.
 *
 * Instanciada por reflexão em [com.dfdx047.lsdelite.ai_engine.EngineFactory]; este arquivo só é
 * compilado quando `lsd.mlc=true`.
 *
 * Nota: a API do mlc4j segue o protocolo OpenAI. Caso a sua versão do mlc-llm mude assinaturas,
 * ajuste apenas este arquivo.
 */
class MlcLlmEngine(private val context: Context) : LlmEngine {
    override val backendName = "MLC LLM · OpenCL (GPU Adreno)"
    override val isNative = true
    override val requiresWeights = true

    private val engine by lazy { MLCEngine() }

    override suspend fun load(model: AiModel, modelDir: File) = withContext(Dispatchers.IO) {
        HardwareGuard.requireSnapdragon()
        require(File(modelDir, "mlc-chat-config.json").exists()) { "Pesos ausentes em ${modelDir.path}" }
        engine.unload()
        engine.reload(modelDir.absolutePath, modelLibFor(model.id))
    }

    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> = flow {
        val messages = buildList {
            add(OpenAIProtocol.ChatCompletionMessage(role = OpenAIProtocol.ChatCompletionRole.system, content = systemPrompt))
            turns.forEach { add(it.toMlc(supportsVision)) }
        }
        val channel = engine.chat.completions.create(
            messages = messages,
            stream_options = OpenAIProtocol.StreamOptions(include_usage = true),
        )
        for (response in channel) {
            response.choices.forEach { choice ->
                choice.delta.content?.asText()?.takeIf { it.isNotEmpty() }?.let { emit(it) }
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun unload() = withContext(Dispatchers.IO) { engine.unload() }

    private fun LlmTurn.toMlc(vision: Boolean): OpenAIProtocol.ChatCompletionMessage {
        val role = when (role) {
            Role.USER -> OpenAIProtocol.ChatCompletionRole.user
            Role.ASSISTANT -> OpenAIProtocol.ChatCompletionRole.assistant
            Role.SYSTEM -> OpenAIProtocol.ChatCompletionRole.system
        }
        val images = parts.filterIsInstance<ContentPart.Image>()
        if (!vision || images.isEmpty()) return OpenAIProtocol.ChatCompletionMessage(role = role, content = text)

        // Modelo de visão: partes no formato OpenAI (image_url com data URL)
        val mlcParts = buildList {
            images.forEach { add(mapOf("type" to "image_url", "image_url" to "data:image/jpeg;base64,${it.base64Jpeg}")) }
            add(mapOf("type" to "text", "text" to text))
        }
        return OpenAIProtocol.ChatCompletionMessage(
            role = role,
            content = OpenAIProtocol.ChatCompletionMessageContent(parts = mlcParts),
        )
    }

    private fun modelLibFor(modelId: String): String {
        val json = context.assets.open("mlc-app-config.json").bufferedReader().use { it.readText() }
        val list = JSONObject(json).getJSONArray("model_list")
        for (i in 0 until list.length()) {
            val entry = list.getJSONObject(i)
            if (entry.getString("model_id") == modelId) return entry.getString("model_lib")
        }
        error("model_id $modelId não está em mlc-app-config.json. Adicione-o em mlc-package-config.json e rode `mlc_llm package`.")
    }
}
