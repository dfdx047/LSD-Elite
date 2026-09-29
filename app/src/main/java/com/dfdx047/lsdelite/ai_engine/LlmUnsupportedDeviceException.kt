package com.dfdx047.lsdelite.ai_engine

/**
 * Exceção lançada quando o dispositivo não possui o DSP Hexagon (CDSP) necessário
 * para carregar modelos GGUF ou QAIRT via SDK GenieX.
 */
class LlmUnsupportedDeviceException(message: String) : IllegalStateException(message)