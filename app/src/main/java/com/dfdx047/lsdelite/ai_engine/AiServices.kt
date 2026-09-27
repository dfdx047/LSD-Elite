package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import com.dfdx047.lsdelite.data.repository.ModelRepository
import com.dfdx047.lsdelite.model.AiModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Instancia os motores. Em Snapdragon, texto usa o GenieX (NPU/GPU, via llama.cpp ou
 * bundles QAIRT) e Imagens usa QNN. Em aparelhos não Snapdragon, a inferência é bloqueada
 * (sem fallback para CPU).
 *
 * Se uma flag de crash persistente existir (crash nativo SIGABRT na sessão anterior), o motor
 * LLM será substituído pelo Simulado — aviso ao usuário nas Configurações.
 */
object EngineFactory {
    private var cpuFallbackEnabled = false

    /** Define se o fallback CPU está forçado (chamado por LsdEliteApp.onCreate). */
    fun setCpuFallbackEnabled(enabled: Boolean) {
        cpuFallbackEnabled = enabled
        if (enabled) {
            android.util.Log.w("EngineFactory", "CPU fallback ativado via flag persistente")
        }
    }

    /** Verifica se o fallback CPU está ativo. */
    fun isCpuFallbackEnabled(): Boolean = cpuFallbackEnabled

    fun createLlm(context: Context): LlmEngine {
        if (cpuFallbackEnabled) {
            return SimulatedLlmEngine()
        }
        if (!HardwareGuard.isSnapdragon) return BlockedLlmEngine()
        return GenieXLlmEngine(context)
    }

    fun createDiffusion(context: Context): DiffusionEngine = when {
        !QnnDiffusionEngine.isAvailable -> SimulatedDiffusionEngine()
        !HardwareGuard.isSnapdragon -> BlockedDiffusionEngine()
        else -> QnnDiffusionEngine(context)
    }
}

/**
 * Serializa o acesso ao motor de texto: todas as conversas dividem a mesma instância, e trocar
 * de modelo (ou ligar/desligar o modo "pensar") recarrega os pesos — 12 GB não comportam
 * dois modelos 7B/8B carregados ao mesmo tempo com folga.
 */
class LlmService(
    private val context: Context,
    val engine: LlmEngine,
    private val models: ModelRepository,
) {
    private val mutex = Mutex()
    private var loadedKey: String? = null

    fun generate(model: AiModel, thinking: Boolean, turns: List<LlmTurn>, systemPrompt: String): Flow<String> = flow {
        mutex.withLock {
            val useThinking = thinking && model.supportsThinking
            val key = "${model.id}#$useThinking"
            if (loadedKey != key) {
                engine.unload()
                loadedKey = null
                engine.load(model, models.dirFor(model), useThinking)
                loadedKey = key
            }
            engine.generate(turns, systemPrompt, model.supportsVision).collect { emit(it) }
        }
    }

    fun stop() = engine.stop()

    /** O modelo (com esse modo de raciocínio) já está na memória? */
    fun isLoaded(model: AiModel, thinking: Boolean): Boolean =
        loadedKey == "${model.id}#${thinking && model.supportsThinking}"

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
    private val models: ModelRepository,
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

private class BlockedLlmEngine : LlmEngine {
    override val backendName = "Bloqueado (SoC não Snapdragon)"
    override val isNative = true
    override val requiresWeights = true
    override suspend fun load(model: AiModel, modelDir: File, thinking: Boolean) = HardwareGuard.requireSnapdragon()
    override fun generate(turns: List<LlmTurn>, systemPrompt: String, supportsVision: Boolean): Flow<String> =
        flow { HardwareGuard.requireSnapdragon() }
    override suspend fun unload() = Unit
}

private class BlockedDiffusionEngine : DiffusionEngine {
    override val backendName = "Bloqueado (SoC não Snapdragon)"
    override val isNative = true
    override val requiresWeights = true
    override suspend fun load(modelDir: File) = HardwareGuard.requireSnapdragon()
    override fun generate(params: DiffusionParams): Flow<DiffusionEvent> =
        flow { HardwareGuard.requireSnapdragon() }
    override suspend fun unload() = Unit
}
