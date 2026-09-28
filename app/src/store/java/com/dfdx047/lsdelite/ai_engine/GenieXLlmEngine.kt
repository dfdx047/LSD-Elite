package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.File

/**
 * Stub para o flavor "store" (Play Store).
 * O SDK GenieX não é incluído neste build por questões de redistribuição de licença.
 */
class GenieXLlmEngine(private val context: Context) : LlmEngine {
    override val backendName = "GenieX indisponível (versão store)"
    override val isNative = false
    override val requiresWeights = false

    override suspend fun load(model: AiModel, modelDir: File, thinking: Boolean) = Unit

    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> = flowOf()

    override suspend fun unload() = Unit

    companion object {
        const val TAG = "GenieXLlmEngine"

        /** Não faz nada no flavor "store" — SDK GenieX não empacotado. */
        suspend fun ensureSdkInitialized(context: Context) {
            android.util.Log.w(TAG, "ensureSdkInitialized chamado no flavor store — SDK não incluído")
        }
    }
}