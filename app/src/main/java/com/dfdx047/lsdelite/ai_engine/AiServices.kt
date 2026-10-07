package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import com.dfdx047.lsdelite.data.repository.IModelRepository
import com.dfdx047.lsdelite.model.AiModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

object EngineFactory {
    fun createLlm(context: Context): LlmEngine {
        if (!HardwareGuard.isSnapdragon) return BlockedLlmEngine()
        return EngineFactoryImpl.createLlm(context)
    }

    fun createDiffusion(context: Context): DiffusionEngine = EngineFactoryImpl.createDiffusion(context)
}

/**
 * Serializa o acesso ao motor de texto: todas as conversas dividem a mesma instância, e trocar
 * de modelo (ou ligar/desligar o modo "pensar") recarrega os pesos — 12 GB não comportam
 * dois modelos 7B/8B carregados ao mesmo tempo com folga.
 */
class LlmService(
    private val context: Context,
    val engine: LlmEngine,
    private val models: IModelRepository,
) {
    private val mutex = Mutex()
    private var loadedKey: String? = null

    init {
        InferenceSettingsStore.init(context)
        InferenceStatsStore.init(context)
    }

    fun generate(
        model: AiModel, thinking: Boolean, turns: List<LlmTurn>, systemPrompt: String,
        conversationId: Long? = null,
        /** > 0: limita esta geracao (ex.: resumo curto) sem mexer nos ajustes do usuario. */
        maxTokensOverride: Int = 0,
    ): Flow<String> = flow {
        mutex.withLock {
            val useThinking = thinking && model.supportsThinking
            val prefs = com.dfdx047.lsdelite.data.repository.PreferencesRepository(context).preferences.first()
            // Ajuste do proprio chat (se houver) vence o global.
            val backend = InferenceSettingsStore.chatBackend(conversationId) ?: prefs.computeBackend
            val inf = InferenceSettingsStore.resolve(context, model.id, conversationId)
            engine.configure(if (maxTokensOverride > 0) inf.copy(maxTokens = maxTokensOverride) else inf)
            // Geracao interna (resumo) nao entra na medida de desempenho do chat.
            InferenceStatsHub.activeConversation = if (maxTokensOverride > 0) -1L else (conversationId ?: -1L)
            val key = "${model.id}#$useThinking#${backend.name}#${inf.cacheKey()}"
            if (loadedKey != key) {
                engine.unload()
                loadedKey = null
                engine.load(model, models.dirFor(model), useThinking, backend)
                loadedKey = key
            }
            engine.generate(turns, systemPrompt, model.supportsVision).collect { emit(it) }
        }
    }

    fun stop() = engine.stop()

    /** O modelo (com esse modo de raciocínio) já está na memória? */
    suspend fun isLoaded(model: AiModel, thinking: Boolean, conversationId: Long? = null): Boolean {
        val backend = InferenceSettingsStore.chatBackend(conversationId)
            ?: com.dfdx047.lsdelite.data.repository.PreferencesRepository(context).preferences.first().computeBackend
        val inf = InferenceSettingsStore.resolve(context, model.id, conversationId)
        return loadedKey == "${model.id}#${thinking && model.supportsThinking}#${backend.name}#${inf.cacheKey()}"
    }

    /** Descarrega o modelo para liberar RAM/bateria (não interrompe geração em andamento). */
    suspend fun release() {
        if (!mutex.tryLock()) return
        try {
            engine.unload()
            loadedKey = null
        } finally {
            mutex.unlock()
        }
    }
}

class DiffusionService(
    val engine: DiffusionEngine,
    private val models: IModelRepository,
) {
    private val mutex = Mutex()
    private var loaded = false

    fun generate(model: AiModel, params: DiffusionParams): Flow<DiffusionEvent> = flow {
        mutex.withLock {
            if (!loaded) {
                engine.load(models.dirFor(model))
                loaded = true
            }
            engine.generate(params).collect { emit(it) }
        }
    }

    /** Libera a NPU (ex.: depois que o modelo foi apagado pelo gerenciador). */
    suspend fun release() = mutex.withLock {
        engine.unload()
        loaded = false
    }
}

internal class BlockedLlmEngine : LlmEngine {
    override val backendName = "Bloqueado (SoC não Snapdragon)"
    override val isNative = true
    override val requiresWeights = true
    override suspend fun load(model: AiModel, modelDir: File, thinking: Boolean, backend: ComputeBackend) = HardwareGuard.requireSnapdragon()
    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> =
        flow { HardwareGuard.requireSnapdragon() }
    override suspend fun unload() = Unit
}

internal class BlockedDiffusionEngine : DiffusionEngine {
    override val backendName = "Bloqueado (SoC não Snapdragon)"
    override val isNative = true
    override val requiresWeights = true
    override suspend fun load(modelDir: File) = HardwareGuard.requireSnapdragon()
    override fun generate(params: DiffusionParams): Flow<DiffusionEvent> =
        flow { HardwareGuard.requireSnapdragon() }
    override suspend fun unload() = Unit
}
