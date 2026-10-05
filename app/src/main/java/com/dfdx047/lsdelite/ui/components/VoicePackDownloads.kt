package com.dfdx047.lsdelite.ui.components

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dfdx047.lsdelite.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Estado (do processo todo) dos downloads de pacote de voz. Evita pedir o mesmo download varias
 * vezes (causa do "muitas solicitacoes") e alimenta a barra de progresso.
 */
object VoicePackDownloads {
    sealed interface State {
        data class Downloading(val progress: Int?) : State   // 0..100, null = indeterminado
        data object Done : State
        data class Failed(val code: Int) : State
    }

    data class Entry(val tag: String, val state: State, val at: Long)

    private const val RETRY_AFTER_FAILURE_MS = 10_000L
    private const val POLL_EVERY_MS = 3_000L
    private const val POLL_TIMEOUT_MS = 120_000L

    var nowMillis: () -> Long = { System.currentTimeMillis() }

    private val _entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val entries: StateFlow<Map<String, Entry>> = _entries

    private val _doneEvents = MutableStateFlow(0)
    val doneEvents: StateFlow<Int> = _doneEvents

    fun isDownloadingAny(): Boolean = _entries.value.values.any { it.state is State.Downloading }

    /** true = pode disparar o download agora; false = ja em andamento (ou falhou ha pouco). */
    @Synchronized
    fun begin(tag: String): Boolean {
        val cur = _entries.value[tag]
        if (cur != null && cur.state is State.Downloading) return false
        if (cur != null && cur.state is State.Failed && nowMillis() - cur.at < RETRY_AFTER_FAILURE_MS) return false
        _entries.value = _entries.value + (tag to Entry(tag, State.Downloading(null), nowMillis()))
        return true
    }

    @Synchronized
    fun update(tag: String, progress: Int?) {
        _entries.value = _entries.value + (tag to Entry(tag, State.Downloading(progress), nowMillis()))
    }

    @Synchronized
    fun done(tag: String) {
        _entries.value = _entries.value + (tag to Entry(tag, State.Done, nowMillis()))
        _doneEvents.value = _doneEvents.value + 1
    }

    @Synchronized
    fun failed(tag: String, code: Int) {
        _entries.value = _entries.value + (tag to Entry(tag, State.Failed(code), nowMillis()))
    }

    private fun isDownloading(tag: String) = _entries.value[tag]?.state is State.Downloading

    /** Pede o download e acompanha: com progresso real no Android 14+, por consulta no 13. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun trigger(context: Context, probe: SpeechRecognizer, tag: String, intent: Intent) {
        val executor = ContextCompat.getMainExecutor(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            probe.triggerModelDownload(intent, executor, object : android.speech.ModelDownloadListener {
                override fun onProgress(completedPercent: Int) = update(tag, completedPercent)
                override fun onSuccess() = done(tag)
                override fun onScheduled() = update(tag, null)
                override fun onError(error: Int) = failed(tag, error)
            })
        } else {
            probe.triggerModelDownload(intent)
        }
        // Rede de seguranca (principalmente Android 13): consulta ate o pacote aparecer como instalado.
        val main = Handler(Looper.getMainLooper())
        val deadline = nowMillis() + POLL_TIMEOUT_MS
        lateinit var poll: Runnable
        poll = Runnable {
            if (!isDownloading(tag)) return@Runnable
            if (nowMillis() > deadline) {
                failed(tag, -1)
                return@Runnable
            }
            try {
                probe.checkRecognitionSupport(intent, executor, object : RecognitionSupportCallback {
                    override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                        if (SpeechLanguage.pickTag(tag, recognitionSupport.installedOnDeviceLanguages) != null) {
                            done(tag)
                        } else {
                            main.postDelayed(poll, POLL_EVERY_MS)
                        }
                    }

                    override fun onError(error: Int) {
                        main.postDelayed(poll, POLL_EVERY_MS)
                    }
                })
            } catch (e: Exception) {
                main.postDelayed(poll, POLL_EVERY_MS)
            }
        }
        main.postDelayed(poll, POLL_EVERY_MS)
    }
}

/** Barra "Baixando pacote de voz… 45%" (some sozinha quando termina). */
@Composable
fun VoicePackProgress(modifier: Modifier = Modifier) {
    val entries by VoicePackDownloads.entries.collectAsStateWithLifecycle()
    val doneEvents by VoicePackDownloads.doneEvents.collectAsStateWithLifecycle()
    var seen by remember { mutableIntStateOf(doneEvents) }
    var showReady by remember { mutableStateOf(false) }
    LaunchedEffect(doneEvents) {
        if (doneEvents > seen) {
            seen = doneEvents
            showReady = true
            delay(3000)
            showReady = false
        }
    }
    val active = entries.values.firstOrNull { it.state is VoicePackDownloads.State.Downloading }
    val failed = entries.values.firstOrNull { it.state is VoicePackDownloads.State.Failed }
    when {
        active != null -> {
            val progress = (active.state as VoicePackDownloads.State.Downloading).progress
            val name = SpeechLanguage.displayName(active.tag)
            Column(modifier.fillMaxWidth()) {
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    if (progress != null) stringResource(R.string.voice_pack_downloading, name, progress)
                    else stringResource(R.string.voice_pack_downloading_indeterminate, name),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        showReady -> Text(
            stringResource(R.string.voice_pack_ready),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier,
        )
        failed != null -> Text(
            stringResource(R.string.voice_pack_failed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier,
        )
    }
}
