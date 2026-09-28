package com.dfdx047.lsdelite.ai_engine

import android.content.Context

/** Implementação stub para o flavor store — GenieX/QNN SDK indisponível. */
object EngineFactoryImpl {
    fun createLlm(context: Context): LlmEngine = BlockedLlmEngine()
    fun createDiffusion(context: Context): DiffusionEngine = BlockedDiffusionEngine()
}