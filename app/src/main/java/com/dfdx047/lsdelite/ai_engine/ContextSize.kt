package com.dfdx047.lsdelite.ai_engine

import com.dfdx047.lsdelite.model.AiModel

/**
 * Tamanho de contexto (nCtx) usado ao carregar um modelo GGUF via GenieX. Extraído pra cá pra
 * ser compartilhado com a lógica de auto-compactação de conversa, que precisa saber o limite
 * real sem duplicar a fórmula. Bundles QAIRT (NPU) têm nCtx fixo em tempo de compilação do
 * bundle (não configurável em runtime) — [QAIRT_FALLBACK] é só uma referência conservadora
 * usada pelo auto-compact nesse caso, não afeta o carregamento real do modelo.
 *
 * O usuario pode fixar o contexto em Ajustes (por chat ou para todos) ([InferenceSettingsStore]); essa
 * escolha vale aqui, entao a barra de status, o auto-compact e o carregamento usam o mesmo numero.
 */
object ContextSize {
    /** Modelo considerado "pesado" quando acima deste limite (> 3 GB). */
    const val HEAVY_THRESHOLD_BYTES = 3_000L * 1024 * 1024

    /** Menor contexto aceito (1k estourava com historico + prompt do sistema). */
    const val MIN_CTX = 2048

    const val QAIRT_FALLBACK = 4096

    /** Padrao automatico do app (sem escolha do usuario). */
    fun defaultForGguf(model: AiModel, thinking: Boolean): Int {
        val large = model.approxSizeBytes > HEAVY_THRESHOLD_BYTES
        return when {
            thinking && large -> 6144
            thinking -> 8192
            large -> 3072
            else -> 4096
        }
    }

    fun forGguf(model: AiModel, thinking: Boolean, conversationId: Long? = null): Int =
        InferenceSettingsStore.contextOverride(model.id, conversationId)?.coerceAtLeast(MIN_CTX) ?: defaultForGguf(model, thinking)
}
