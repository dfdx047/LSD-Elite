package com.dfdx047.lsdelite.ai_engine

import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

/**
 * Motor de demonstração: não é mais instanciado pelo [EngineFactory] (Chat/Coder sempre usa
 * [GenieXLlmEngine] em Snapdragon), mas fica disponível para testes/preview da UI sem depender
 * de um modelo baixado. Simula o streaming de tokens.
 */
class SimulatedLlmEngine : LlmEngine {
    override val backendName = "Simulado (sem runtime nativo)"
    override val isNative = false
    override val requiresWeights = false

    private var modelName = "Qwen 2.5"

    override suspend fun load(model: AiModel, modelDir: File, thinking: Boolean, backend: ComputeBackend) {
        modelName = model.displayName
        delay(300) // simula o upload dos pesos para a VRAM da Adreno
    }

    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> = flow {
        val last = turns.lastOrNull { it.role == Role.USER }
        val prompt = last?.text.orEmpty()
        val isCoder = systemPrompt.contains(CODER_TAG)
        val reply = if (isCoder) coderReply(prompt) else chatReply(prompt, last)
        // Streaming por "token" (palavras e espaços preservados)
        Regex("\\S+\\s*|\\s+").findAll(reply).forEach {
            emit(it.value)
            delay(18)
        }
    }

    override suspend fun unload() = Unit

    private fun chatReply(prompt: String, turn: LlmTurn?): String {
        val attachmentInfo = turn?.parts
            ?.filterIsInstance<ContentPart.Text>()
            ?.firstOrNull { it.text.startsWith("[") }
            ?.text?.lineSequence()?.first()
        return buildString {
            append("**$modelName** (modo demonstração)\n\n")
            if (attachmentInfo != null) append("Recebi o anexo como contexto: $attachmentInfo\n\n")
            append("Você perguntou: \"${prompt.take(200)}\"\n\n")
            append("Esta resposta é simulada (motor de demonstração, não usado no build normal). ")
            append("Em um aparelho Snapdragon com o modelo baixado, a mesma interface recebe tokens reais do GenieX.")
        }
    }

    private fun coderReply(prompt: String): String {
        val lang = when {
            prompt.contains("python", true) -> "python"
            prompt.contains("javascript", true) || prompt.contains(" js", true) -> "javascript"
            else -> "kotlin"
        }
        val code = when (lang) {
            "python" -> """
                |def fibonacci(n: int) -> list[int]:
                |    # Gera os n primeiros números de Fibonacci
                |    seq = [0, 1]
                |    while len(seq) < n:
                |        seq.append(seq[-1] + seq[-2])
                |    return seq[:n]
                |
                |print(fibonacci(10))
            """.trimMargin()
            "javascript" -> """
                |// Debounce: adia a execução até parar de chamar
                |function debounce(fn, ms = 300) {
                |  let timer;
                |  return (...args) => {
                |    clearTimeout(timer);
                |    timer = setTimeout(() => fn(...args), ms);
                |  };
                |}
            """.trimMargin()
            else -> """
                |// Busca paginada com Flow e retry exponencial
                |fun <T> pagedFlow(fetch: suspend (page: Int) -> List<T>): Flow<List<T>> = flow {
                |    var page = 0
                |    while (true) {
                |        val items = retry(times = 3) { fetch(page) }
                |        if (items.isEmpty()) break
                |        emit(items)
                |        page++
                |    }
                |}
                |
                |suspend fun <T> retry(times: Int, block: suspend () -> T): T {
                |    var delayMs = 200L
                |    repeat(times - 1) {
                |        runCatching { return block() }
                |        delay(delayMs)
                |        delayMs *= 2
                |    }
                |    return block()
                |}
            """.trimMargin()
        }
        return "**$modelName** (modo demonstração)\n\nExemplo em $lang para validar a renderização de código:\n\n```$lang\n$code\n```\n\n" +
            "Com o GenieX ativo (Snapdragon + modelo baixado), este espaço recebe o código real gerado a partir do seu pedido."
    }

    companion object {
        const val CODER_TAG = "[LSD-CODER]"
    }
}
