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
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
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
import java.util.concurrent.Executors

/**
 * Locale usado na voz. "Automático" = idioma do SISTEMA (com região, ex.: pt-PT), não o idioma da
 * interface do app. O usuário pode fixar outro em Configurações > Idioma de voz.
 */
fun getSpeechLocale(): Locale {
    val sys = android.content.res.Resources.getSystem().configuration.locales[0]
    return SpeechLanguage.resolve(SpeechLanguage.selected, sys)
}

private fun systemLocale(): Locale =
    android.content.res.Resources.getSystem().configuration.locales[0]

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
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> R.string.live_lang_unavailable
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.live_lang_unavailable
        else -> R.string.speech_error_unknown
    }

/** Nome legível do código de erro do SpeechRecognizer (para logs). */
fun speechErrorName(errorCode: Int): String = when (errorCode) {
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
    SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
    SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
    SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
    SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
    SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "ERROR_TOO_MANY_REQUESTS"
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ERROR_SERVER_DISCONNECTED"
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "ERROR_LANGUAGE_NOT_SUPPORTED"
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "ERROR_LANGUAGE_UNAVAILABLE"
    else -> "UNKNOWN($errorCode)"
}

/** Resultado de um erro de ditatao que a UI pode observar para exibir guidance. */
sealed class DictationError {
    /** Erro de idioma: mostra dialog com instrucao de baixar o pacote offline nas configuracoes. */
    data class LanguagePackMissing(val resId: Int, val tag: String = "") : DictationError()
    data class PermissionDenied(val resId: Int) : DictationError()
}

/**
 * Cria um reconhecedor inteligente, com suporte a fallback.
 */
fun createSmartSpeechRecognizer(context: Context, forceStandard: Boolean): SpeechRecognizer? {
    return when {
        !forceStandard && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
        else -> null
    }
}

/**
 * Pergunta ao reconhecedor on-device (Android 13+) quais idiomas estão instalados e escolhe o que
 * atende o pedido (mesma tag, ou mesmo idioma com outra região). Se não houver nenhum mas o idioma
 * for baixável, dispara o download do pacote. Devolve o resultado na thread principal.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun queryInstalledSpeechTag(context: Context, wantedTag: String, onResult: (String?) -> Unit) {
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    ) {
        main.post { onResult(null) }
        return
    }
    val probe = try {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } catch (e: Exception) {
        null
    }
    if (probe == null) {
        main.post { onResult(null) }
        return
    }
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, wantedTag)
    }
    val executor = Executors.newSingleThreadExecutor()
    fun finish(result: String?, keepProbeMs: Long = 0L) {
        main.post {
            if (keepProbeMs > 0) {
                main.postDelayed({ runCatching { probe.destroy() } }, keepProbeMs)
            } else {
                runCatching { probe.destroy() }
            }
            executor.shutdown()
            onResult(result)
        }
    }
    try {
        probe.checkRecognitionSupport(intent, executor, object : RecognitionSupportCallback {
            override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                val installed = recognitionSupport.installedOnDeviceLanguages
                val supported = recognitionSupport.supportedOnDeviceLanguages
                Log.i(
                    "LiveVoice",
                    "pedido=$wantedTag instalados=$installed baixaveis=${supported.size} online=${recognitionSupport.onlineLanguages.size}",
                )
                val pick = SpeechLanguage.pickTag(wantedTag, installed)
                if (pick != null) {
                    finish(pick)
                    return
                }
                val downloadable = SpeechLanguage.pickTag(wantedTag, supported)
                if (downloadable != null) {
                    // Não há pacote instalado, mas dá para baixar: dispara o download.
                    val dlIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, downloadable)
                    }
                    main.post {
                        // So dispara se nao ha download em andamento deste idioma (evita o
                        // "muitas solicitacoes" por pedidos repetidos a cada toque no microfone).
                        if (VoicePackDownloads.begin(downloadable)) {
                            Toast.makeText(context, R.string.downloading_voice_pack, Toast.LENGTH_SHORT).show()
                            runCatching { VoicePackDownloads.trigger(context, probe, downloadable, dlIntent) }
                                .onFailure { VoicePackDownloads.failed(downloadable, -2) }
                        }
                    }
                    finish(null, keepProbeMs = 180_000L)
                } else {
                    finish(null)
                }
            }

            override fun onError(error: Int) {
                Log.w("LiveVoice", "checkRecognitionSupport erro=$error")
                finish(null)
            }
        })
    } catch (e: Exception) {
        Log.w("LiveVoice", "checkRecognitionSupport falhou: ${e.javaClass.simpleName}")
        finish(null)
    }
}

/**
 * Trata erros de idioma/serviço: primeiro procura um pacote instalado do mesmo idioma; depois
 * avança nas etapas do [SpeechPlan]. Chama [onNext] com exhausted=true quando acabaram as opções
 * (o chamador mostra o erro) ou exhausted=false para recriar o reconhecedor e tentar de novo.
 * Devolve false se o erro não é de idioma/serviço (o chamador trata).
 */
internal fun handleRecognitionFallback(
    context: Context,
    plan: SpeechPlan,
    error: Int,
    onNext: (exhausted: Boolean) -> Unit,
): Boolean {
    val langError = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
    val serviceError = error == SpeechRecognizer.ERROR_SERVER || error == SpeechRecognizer.ERROR_NETWORK
    if (!langError && !serviceError) return false

    if (langError && !plan.triedTagSearch && plan.stage == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        plan.triedTagSearch = true
        val wanted = plan.languageTag(systemLocale()) ?: systemLocale().toLanguageTag()
        queryInstalledSpeechTag(context, wanted) { found ->
            if (found != null && !found.equals(wanted, ignoreCase = true)) {
                Log.i("LiveVoice", "usando pacote instalado $found no lugar de $wanted")
                plan.tagOverride = found
                onNext(false)
            } else if (plan.advance()) {
                onNext(false)
            } else {
                onNext(true)
            }
        }
        return true
    }
    // Erro de rede/servidor com o reconhecedor online já em uso: não adianta insistir.
    if (serviceError && plan.stage >= 2) {
        onNext(true)
        return true
    }
    if (plan.advance()) onNext(false) else onNext(true)
    return true
}

/**
 * Voz para texto em tempo real com a API nativa [SpeechRecognizer].
 * Tenta o reconhecedor on-device e, se o idioma não existir, procura pacote do mesmo idioma ou
 * recorre ao reconhecedor padrão do sistema (ver [SpeechPlan]).
 */
@Stable
class SpeechController(private val context: Context) : RecognitionListener {
    private val tag = "LiveVoice"
    private val plan = SpeechPlan()

    var isListening by mutableStateOf(false)
        private set

    /** Estado de erro observavel pela UI (ex.: dialog de "baixe o pacote de idioma"). */
    var dictationError by mutableStateOf<DictationError?>(null)
        internal set

    internal var onText: (String) -> Unit = {}
    private var baseText = ""

    private var recognizer: SpeechRecognizer? = null

    private fun createRecognizer() {
        recognizer?.destroy()
        recognizer = createSmartSpeechRecognizer(context, plan.forceStandard)?.also {
            it.setRecognitionListener(this)
        }
    }

    init {
        createRecognizer()
    }

    val isAvailable: Boolean get() = recognizer != null

    /** Limpa o estado de erro para que a UI remova o dialog. */
    fun clearError() {
        dictationError = null
    }

    /** Começa a ouvir. [currentText] é o texto que já está no campo. */
    fun start(currentText: String) {
        if (VoicePackDownloads.isDownloadingAny()) {
            Toast.makeText(context, R.string.voice_pack_wait, Toast.LENGTH_SHORT).show()
            return
        }
        baseText = currentText.trimEnd()
        // Se as configurações de idioma mudaram, a etapa pode ter sido zerada: recria o reconhecedor.
        createRecognizer()
        begin()
    }

    private fun begin() {
        val r = recognizer ?: run {
            // Sem suporte a reconhecimento de voz no dispositivo: exibe guidance.
            Toast.makeText(context, R.string.speech_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val lang = plan.languageTag(systemLocale())
        Log.i(tag, "ditado start: idioma=${lang ?: "sistema"} etapa=${plan.stage} offline=${plan.preferOffline}")
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (lang != null) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, plan.preferOffline)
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
        Log.w(tag, "ditado erro=${speechErrorName(error)} ($error) etapa=${plan.stage} idioma=${plan.languageTag(systemLocale())}")
        val resId = speechErrorResId(error)
        val handled = handleRecognitionFallback(context, plan, error) { exhausted ->
            if (exhausted) {
                val asked = plan.languageTag(systemLocale()) ?: systemLocale().toLanguageTag()
                plan.resetForNextTry()
                val isLang = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                if (isLang) {
                    dictationError = DictationError.LanguagePackMissing(resId, asked)
                } else {
                    Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
                }
            } else {
                createRecognizer()
                begin()
            }
        }
        if (handled) return
        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                dictationError = DictationError.PermissionDenied(resId)
            else -> Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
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
        else {
            controller.dictationError = DictationError.PermissionDenied(R.string.mic_permission_denied)
            Toast.makeText(context, R.string.mic_permission_denied, Toast.LENGTH_SHORT).show()
        }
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

/** Abre o lugar onde o usuário baixa pacotes de voz (app Google), com várias saídas de reserva. */
private fun openVoicePackSettings(context: Context) {
    val pm = context.packageManager
    val google = "com.google.android.googlequicksearchbox"
    val attempts = listOf<() -> Intent?>(
        { pm.getLaunchIntentForPackage(google) },
        { Intent(Settings.ACTION_LOCALE_SETTINGS) },
        { Intent(Settings.ACTION_SETTINGS) },
    )
    for (build in attempts) {
        val intent = runCatching { build() }.getOrNull() ?: continue
        intent.flags = intent.flags or Intent.FLAG_ACTIVITY_NEW_TASK
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (ok) return
    }
}

/** Dialogo de erro de ditado (pacote de idioma ausente ou permissão negada). */
@Composable
fun DictationErrorDialog(
    error: DictationError,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val titleRes = when (error) {
        is DictationError.LanguagePackMissing -> R.string.speech_unavailable
        is DictationError.PermissionDenied -> R.string.permission_denied_title
    }
    val message = when (error) {
        is DictationError.LanguagePackMissing -> {
            val asked = if (error.tag.isBlank()) "" else SpeechLanguage.displayName(error.tag)
            if (asked.isBlank()) stringResource(error.resId)
            else stringResource(R.string.speech_pack_instructions, asked)
        }
        is DictationError.PermissionDenied -> stringResource(error.resId)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                if (error is DictationError.LanguagePackMissing) {
                    openVoicePackSettings(context)
                } else {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    runCatching { context.startActivity(intent) }
                }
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
        title = { Text(stringResource(titleRes)) },
        text = { Text(message) },
    )
}

/** Seletores de anexo: explorador de arquivos (SAF). */
class AttachmentPickers(val pickFile: () -> Unit)

@Composable
fun rememberAttachmentPickers(onPicked: (Attachment) -> Unit): AttachmentPickers {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onPicked)

    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { latest(resolveAttachment(context, it, persist = true)) }
    }
    return remember(file) {
        AttachmentPickers(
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
