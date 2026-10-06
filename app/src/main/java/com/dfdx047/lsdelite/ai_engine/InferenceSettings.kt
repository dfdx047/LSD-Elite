package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.content.SharedPreferences

/**
 * Ajustes de inferencia (0 = automatico em todos os campos).
 * [threads]: nThreads do llama.cpp. [ctx]: tamanho do contexto. [maxTokens]: limite por resposta.
 */
data class InferenceSettings(
    val threads: Int = 0,
    val ctx: Int = 0,
    val maxTokens: Int = 0,
) {
    /** So o que exige recarregar o modelo (maxTokens vale por geracao, nao recarrega). */
    fun cacheKey(): String = "t$threads-c$ctx"
}

/**
 * Guarda os ajustes em SharedPreferences (leitura sincrona e em cache), para que [ContextSize] e o
 * motor leiam o mesmo valor sem esperar o DataStore.
 *
 * Dois niveis: o "global" (por modelo, vale para todos os chats) e o "por chat" (so aquela conversa,
 * incluindo o processamento Auto/GPU/CPU/NPU). Um chat sem ajuste proprio segue o global.
 */
object InferenceSettingsStore {
    private const val PREFS = "inference_settings"
    @Volatile private var sp: SharedPreferences? = null

    fun init(context: Context) {
        if (sp == null) sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    // ---------------------------------------------------------------- global (por modelo)
    fun get(modelId: String): InferenceSettings {
        val p = sp ?: return InferenceSettings()
        return InferenceSettings(
            threads = p.getInt("$modelId.threads", 0),
            ctx = p.getInt("$modelId.ctx", 0),
            maxTokens = p.getInt("$modelId.max", 0),
        )
    }

    fun get(context: Context, modelId: String): InferenceSettings {
        init(context)
        return get(modelId)
    }

    fun set(context: Context, modelId: String, s: InferenceSettings) {
        init(context)
        sp?.edit()
            ?.putInt("$modelId.threads", s.threads.coerceAtLeast(0))
            ?.putInt("$modelId.ctx", s.ctx.coerceAtLeast(0))
            ?.putInt("$modelId.max", s.maxTokens.coerceAtLeast(0))
            ?.apply()
    }

    // ---------------------------------------------------------------- por chat
    fun hasChat(conversationId: Long?): Boolean =
        conversationId != null && sp?.contains("c$conversationId.set") == true

    /** Ajustes valendo para [conversationId]: os do chat, se existirem, senao os globais do modelo. */
    fun resolve(modelId: String, conversationId: Long?): InferenceSettings {
        val p = sp ?: return InferenceSettings()
        if (conversationId == null || !p.contains("c$conversationId.set")) return get(modelId)
        return InferenceSettings(
            threads = p.getInt("c$conversationId.threads", 0),
            ctx = p.getInt("c$conversationId.ctx", 0),
            maxTokens = p.getInt("c$conversationId.max", 0),
        )
    }

    fun resolve(context: Context, modelId: String, conversationId: Long?): InferenceSettings {
        init(context)
        return resolve(modelId, conversationId)
    }

    /** Processamento escolhido so para este chat, ou null (usa o global das preferencias). */
    fun chatBackend(conversationId: Long?): ComputeBackend? {
        if (conversationId == null) return null
        val name = sp?.getString("c$conversationId.backend", null) ?: return null
        return runCatching { ComputeBackend.valueOf(name) }.getOrNull()
    }

    fun setChat(context: Context, conversationId: Long, s: InferenceSettings, backend: ComputeBackend) {
        init(context)
        sp?.edit()
            ?.putBoolean("c$conversationId.set", true)
            ?.putInt("c$conversationId.threads", s.threads.coerceAtLeast(0))
            ?.putInt("c$conversationId.ctx", s.ctx.coerceAtLeast(0))
            ?.putInt("c$conversationId.max", s.maxTokens.coerceAtLeast(0))
            ?.putString("c$conversationId.backend", backend.name)
            ?.apply()
    }

    /** Volta o chat a seguir o global. */
    fun clearChat(context: Context, conversationId: Long) {
        init(context)
        sp?.edit()
            ?.remove("c$conversationId.set")
            ?.remove("c$conversationId.threads")
            ?.remove("c$conversationId.ctx")
            ?.remove("c$conversationId.max")
            ?.remove("c$conversationId.backend")
            ?.apply()
    }

    /** Contexto escolhido pelo usuario (do chat ou global), ou null quando esta em automatico. */
    fun contextOverride(modelId: String, conversationId: Long? = null): Int? =
        resolve(modelId, conversationId).ctx.takeIf { it > 0 }
}

/** Avisos que so devem aparecer uma vez (lembrados depois que o usuario fecha). */
object NoticeFlags {
    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences("ui_flags", Context.MODE_PRIVATE)

    fun cdspDismissed(context: Context): Boolean = sp(context).getBoolean("cdsp_notice_dismissed", false)

    fun setCdspDismissed(context: Context) {
        sp(context).edit().putBoolean("cdsp_notice_dismissed", true).apply()
    }
}
