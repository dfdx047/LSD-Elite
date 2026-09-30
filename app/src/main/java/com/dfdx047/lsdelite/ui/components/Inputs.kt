package com.dfdx047.lsdelite.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.Attachment
import java.util.Locale

/** Mapeamento errorCode -> @StringRes Int (produo). */
fun speechErrorResId(errorCode: Int): Int =
    when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> R.string.speech_error_audio
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.mic_permission_denied
        SpeechRecognizer.ERROR_NETWORK -> R.string.speech_error_network
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.speech_error_network_timeout
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.speech_error_busy
        SpeechRecognizer.ERROR_SERVER -> R.string.speech_error_server
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.speech_error_speech_timeout
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> R.string.speech_error_too_many_requests
        SpeechRecognizer.ERROR_CLIENT -> R.string.speech_error_client
        SpeechRecognizer.ERROR_NO_MATCH -> R.string.speech_error_no_match
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.live_lang_unavailable
        else -> R.string.speech_error_unknown
    }

/** Resultado de um erro de ditatao que a UI pode observar para exibir guidance. */
sealed class DictationError {
    /** Erro de idioma: mostra dialog com instrucao de baixar o pacote offline nas configuracoes. */
    data class LanguagePackMissing(val resId: Int) : DictationError()
}

/**
 * Voz para texto em tempo real com a API nativa [SpeechRecognizer].
 * Em Android 13+ prefere o reconhecedor on-device (offline), coerente com a proposta do app.
 */
@Stable
class SpeechController(private val context: Context) : RecognitionListener {
    var isListening by mutableStateOf(false)
        private set

    /** Estado de erro observavel pela UI (ex.: dialog de "baixe o pacote de idioma"). */
    var dictationError by mutableStateOf<DictationError?>(null)
        private set

    internal var onText: (String) -> Unit = {}
    private var baseText = ""

    private val recognizer: SpeechRecognizer? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
        else -> null
    }?.also { it.setRecognitionListener(this) }

    val isAvailable: Boolean get() = recognizer != null

    /** Limpa o estado de erro para que a UI remova o dialog. */
    fun clearError() {
        dictationError = null
    }

    fun start(currentText: String) {
        val r = recognizer ?: run {
            // Sem suporte a reconhecimento de voz no dispositivo: exibe guidance.
            Toast.makeText(context, R.string.speech_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        baseText = currentText.trimEnd()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        r.startListening(intent)
        isListening = true
    }

    fun stop() {
        recognizer?.stopListening()
        isListening = false
    }

    fun destroy() {
        recognizer?.destroy()
    }

    private fun deliver(bundle: Bundle?) {
        val heard = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
        onText(if (baseText.isEmpty()) heard else "$baseText $heard")
    }

    override fun onPartialResults(partialResults: Bundle?) = deliver(partialResults)
    override fun onResults(results: Bundle?) {
        deliver(results)
        isListening = false
    }
    override fun onError(error: Int) {
        isListening = false
        val resId = speechErrorResId(error)
        when (error) {
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                // Idioma nao suportado ou pacote offline ausente: mostra dialog com orientacao.
                dictationError = DictationError.LanguagePackMissing(resId)
            }
            else -> {
                // Outros erros: Toast curto e nao alarmante.
                Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
            }
        }
    }
    override fun onEndOfSpeech() {
        isListening = false
    }
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}

/**
 * Retorna um toggle de microfone ja com o pedido de permissao RECORD_AUDIO.
 * [currentText] e o texto atual do campo; [onText] recebe o texto + transcrcao em tempo real.
 */
@Composable
fun rememberVoiceInput(currentText: () -> String, onText: (String) -> Unit): Triple<SpeechController, Boolean, () -> Unit> {
    val context = LocalContext.current
    val controller = remember { SpeechController(context) }
    val latestOnText by rememberUpdatedState(onText)
    controller.onText = { latestOnText(it) }

    DisposableEffect(controller) { onDispose { controller.destroy() } }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) controller.start(currentText())
        else Toast.makeText(context, R.string.mic_permission_denied, Toast.LENGTH_SHORT).show()
    }

    val toggle: () -> Unit = {
        when {
            controller.isListening -> controller.stop()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                controller.start(currentText())
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    return Triple(controller, controller.isListening, toggle)
}

/** Dialogo de erro de ditatao (pacote de idioma ausente). */
@Composable
fun DictationErrorDialog(
    error: DictationError.LanguagePackMissing,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val intent = try {
                    Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                } catch (_: Exception) {
                    try {
                        Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                    } catch (_: Exception) {
                        null
                    }
                }
                intent?.let { context.startActivity(it) }
                onDismiss()
            }) {
                Text(stringResource(R.string.dictation_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
        title = { Text(stringResource(R.string.speech_unavailable)) },
        text = { Text(stringResource(error.resId)) },
    )
}

/** Seletores de anexo: PhotoPicker (imagens/vdeos) e explorador de arquivos (SAF). */
class AttachmentPickers(val pickMedia: () -> Unit, val pickFile: () -> Unit)

@Composable
fun rememberAttachmentPickers(onPicked: (Attachment) -> Unit): AttachmentPickers {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onPicked)

    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { latest(resolveAttachment(context, it, persist = true)) }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { latest(resolveAttachment(context, it, persist = true)) }
    }
    return remember(media, file) {
        AttachmentPickers(
            pickMedia = { media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
            pickFile = { file.launch(arrayOf("*/*")) },
        )
    }
}

private fun resolveAttachment(context: Context, uri: Uri, persist: Boolean): Attachment {
    val resolver = context.contentResolver
    // Mantm acesso ao arquivo aps reiniciar o app (histrico de chats)
    runCatching {
        if (persist) resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()
    return Attachment(uri, mime, name)
}
