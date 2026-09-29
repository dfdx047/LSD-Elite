package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gerencia o fallback seguro contra crash ao carregar modelos de IA.
 *
 * Mecanismo:
 * 1. Antes de tentar um load() com backend específico (GPU/NPU), salva a flag "pending".
 * 2. Se o load() tiver sucesso, limpa a flag imediatamente.
 * 3. No Application.onCreate, verifica se a flag existe — se sim, força CPU na próxima tentativa.
 */
object CrashFallbackManager {

    private const val PREFS_NAME = "crash_fallback"
    private const val KEY_PENDING_BACKEND = "pending_model_load_backend"

    /** Salva o backend que está prestes a ser tentado. */
    suspend fun markPendingBackend(context: Context, backendName: String) {
        withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_PENDING_BACKEND, backendName).apply()
        }
    }

    /** Limpa a flag de fallback (load() teve sucesso). */
    suspend fun clearPendingBackend(context: Context) {
        withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_PENDING_BACKEND).apply()
        }
    }

    /** Alias mais curto para limpar a flag pendente (para uso no retry). */
    suspend fun clearPending(context: Context) = clearPendingBackend(context)

    /** Verifica se há uma flag pendente de sessão anterior (sinal de crash). */
    suspend fun hasPendingBackendFlag(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_PENDING_BACKEND, null) != null
    }

    /** Obtém o nome do backend que tentou crashar na sessão anterior. */
    suspend fun getPendingBackendName(context: Context): String? = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_PENDING_BACKEND, null)
    }
}