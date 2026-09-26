package com.dfdx047.lsdelite.background

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dfdx047.lsdelite.LsdEliteApp
import com.dfdx047.lsdelite.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Serviço em primeiro plano que mantém o processo vivo enquanto existe geração rodando
 * (texto ou imagem), para o Android não matar a inferência quando o app vai para segundo
 * plano. Ele mesmo se encerra quando o [GenerationManager] fica sem tarefas — assim o
 * startForeground() sempre acontece antes de qualquer parada (evita o crash do Android
 * quando um serviço iniciado com startForegroundService é parado antes disso).
 */
class GenerationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as LsdEliteApp).container
        val notifier = container.notifier
        val manager = container.generation

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this, GenerationNotifier.ONGOING_ID,
                notifier.ongoing(manager.ongoingText.value.ifBlank { getString(R.string.notif_generating) }),
                type,
            )
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (watchJob?.isActive != true) {
            watchJob = scope.launch {
                launch { manager.ongoingText.drop(1).collect { if (it.isNotBlank()) notifier.updateOngoing(it) } }
                manager.activeCount.first { it == 0 }
                ServiceCompat.stopForeground(this@GenerationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, GenerationService::class.java))
            }
        }
    }
}
