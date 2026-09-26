package com.dfdx047.lsdelite.ai_engine

import android.app.ActivityManager
import android.content.Context
import com.dfdx047.lsdelite.model.AiModel
import kotlin.math.ceil

/**
 * Checagens de memória: evitam que o Android mate o app (crash) ao carregar um modelo que não
 * cabe na RAM. Pesos de um 7B/8B Q4 ≈ 5 GB, mais o cache da conversa na GPU.
 */
object DeviceMemory {
    private const val GB = 1_000_000_000.0

    private fun info(context: Context): ActivityManager.MemoryInfo {
        val am = context.getSystemService(ActivityManager::class.java)
        return ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
    }

    /** RAM total "de caixa" (o Android reporta um pouco menos: 11,4 → 12 GB). */
    fun totalGb(context: Context): Int = ceil(info(context).totalMem / GB).toInt()

    fun availableBytes(context: Context): Long = info(context).availMem

    /**
     * Aviso (NÃO bloqueia): devolve uma mensagem se a memória livre agora parece pouca para
     * carregar o modelo, ou null se está tudo bem. O usuário decide seguir por conta e risco —
     * o Android costuma liberar RAM de apps em segundo plano, então a medição é conservadora.
     */
    fun lowMemoryWarning(context: Context, model: AiModel): String? {
        val available = availableBytes(context)
        val needed = model.approxSizeBytes + HEADROOM_BYTES
        if (available >= needed) return null
        return "Pouca memória livre para o ${model.shortName} (%.1f GB livres, ideal ~%.1f GB). "
            .format(available / GB, needed / GB) +
            "Vou tentar mesmo assim — se o app fechar, feche outros apps ou use um modelo menor."
    }

    private const val HEADROOM_BYTES = 700L * 1024 * 1024
}
