package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.os.PowerManager

/** Temperatura e economia de bateria: avisa (sem bloquear) quando a geração vai sofrer. */
object DeviceThermal {
    private fun pm(context: Context) = context.getSystemService(PowerManager::class.java)

    /** Aparelho quente ou em economia de bateria: o app reduz o trabalho de fundo. */
    fun isConstrained(context: Context): Boolean {
        val pm = pm(context) ?: return false
        return pm.isPowerSaveMode || pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }

    fun warning(context: Context): String? {
        val pm = pm(context) ?: return null
        return when {
            pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE ->
                "O aparelho está muito quente: o sistema vai reduzir a velocidade da IA até esfriar."
            pm.isPowerSaveMode ->
                "Economia de bateria ligada: as respostas podem ficar mais lentas."
            else -> null
        }
    }
}
