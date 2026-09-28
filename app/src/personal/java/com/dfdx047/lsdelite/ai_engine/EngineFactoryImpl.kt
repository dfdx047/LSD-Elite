package com.dfdx047.lsdelite.ai_engine

import android.content.Context

/** Implementação para o flavor personal — usa GenieX e QNN reais. */
object EngineFactoryImpl {
    fun createLlm(context: Context): LlmEngine = GenieXLlmEngine(context)
    fun createDiffusion(context: Context): DiffusionEngine = when {
        !QnnDiffusionEngine.isAvailable -> SimulatedDiffusionEngine()
        !HardwareGuard.isSnapdragon -> BlockedDiffusionEngine()
        else -> QnnDiffusionEngine(context)
    }
}