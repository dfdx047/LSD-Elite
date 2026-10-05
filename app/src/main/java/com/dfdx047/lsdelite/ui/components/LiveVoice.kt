package com.dfdx047.lsdelite.ui.components

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

/** Voz do modo Live. O Android não expõe o gênero da voz, então usamos pistas no nome + tom. */
enum class LiveVoiceGender { FEMALE, MALE }

/**
 * Fala as respostas com o TextToSpeech do sistema (vozes instaladas no aparelho — uso comercial
 * liberado, não embarcamos nenhuma voz). Escolhe uma voz local do idioma configurado que pareça
 * feminina/masculina pelo nome; se não houver pista, ajusta o tom da voz padrão.
 */
class LiveSpeaker(
    context: Context,
    private val onFinished: () -> Unit,
) {
    private var ready = false
    @Volatile private var lastUtteranceId: String? = null
    private var gender = LiveVoiceGender.FEMALE

    /** Locale resolvido. */
    private val locale: Locale get() = getSpeechLocale()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) applyVoice()
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == lastUtteranceId) onFinished()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = onFinished()
        })
    }

    fun setGender(value: LiveVoiceGender) {
        gender = value
        if (ready) applyVoice()
    }

    private fun applyVoice() {
        val loc = locale
        runCatching { tts.language = loc }
        val candidates = runCatching { tts.voices }.getOrNull().orEmpty()
            .filter { it.locale.language == loc.language && !it.isNetworkConnectionRequired }
        val match = candidates.firstOrNull { guessGender(it) == gender }
        if (match != null) {
            tts.voice = match
            tts.setPitch(1.0f)
        } else {
            // Sem pista no nome: mesma voz, tom diferente.
            tts.setPitch(if (gender == LiveVoiceGender.MALE) 0.8f else 1.12f)
        }
        tts.setSpeechRate(1.05f)
    }

    private fun guessGender(voice: Voice): LiveVoiceGender? {
        val name = voice.name.lowercase(Locale.ROOT)
        val features = voice.features.orEmpty().joinToString(" ").lowercase(Locale.ROOT)
        return when {
            "female" in name || "female" in features || Regex("smtf\\d").containsMatchIn(name) -> LiveVoiceGender.FEMALE
            "#male" in name || "_male" in name || " male" in features || Regex("smtm\\d").containsMatchIn(name) -> LiveVoiceGender.MALE
            // Vozes do Google (ex.: pt-br-x-afs, pt-br-x-ptd): terminação costuma indicar o gênero.
            Regex("-x-[a-z]{2}f(-|$)").containsMatchIn(name) -> LiveVoiceGender.FEMALE
            Regex("-x-[a-z]{2}[dm](-|$)").containsMatchIn(name) -> LiveVoiceGender.MALE
            else -> null
        }
    }

    fun speak(text: String) {
        if (!ready || text.isBlank()) {
            onFinished()
            return
        }
        val clean = speakable(text)
        if (clean.isBlank()) {
            onFinished()
            return
        }
        val params = Bundle()
        // O TTS tem limite de caracteres por chamada: fala em blocos.
        val chunks = clean.chunked(TextToSpeech.getMaxSpeechInputLength() - 1)
        val stamp = System.nanoTime()
        lastUtteranceId = "live-$stamp-${chunks.lastIndex}"
        chunks.forEachIndexed { i, chunk ->
            tts.speak(chunk, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, params, "live-$stamp-$i")
        }
    }

    fun stop() = tts.stop()

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    companion object {
        /** Tira Markdown e blocos de código (não faz sentido ler código em voz alta). */
        fun speakable(markdown: String): String = markdown
            .replace(Regex("```[\\s\\S]*?(```|$)"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("[*_#`>|~]"), "")
            .replace(Regex("[\\p{Cc}\\p{Cf}\\p{Cs}\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}]"), " ") // só emojis e controle (mantém ° e ™)
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

/** Escuta uma fala completa (com resultados parciais) usando o reconhecedor do sistema. */
class LiveListener(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onFailure: (Int) -> Unit,
) : RecognitionListener {
    private val TAG = "LiveVoice"
    private var emptyAttempts = 0
    private val plan = SpeechPlan()

    /** Idioma do último pedido (para a mensagem de erro na tela). */
    @Volatile
    var lastTag: String = ""
        private set

    private var recognizer: SpeechRecognizer? = null

    private fun createRecognizer() {
        recognizer?.destroy()
        recognizer = createSmartSpeechRecognizer(context, plan.forceStandard)?.also {
            it.setRecognitionListener(this)
        }
    }

    init {
        createRecognizer()
        Log.i(TAG, "LiveListener criado. Reconhecedor: ${recognizer != null}")
    }

    val isAvailable: Boolean get() = recognizer != null

    fun start() {
        val lang = plan.languageTag(android.content.res.Resources.getSystem().configuration.locales[0])
        lastTag = lang ?: ""
        Log.i(TAG, "start() chamado. Locale: ${lang ?: "sistema"} etapa=${plan.stage} offline=${plan.preferOffline}")
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (lang != null) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, plan.preferOffline)
        }
        recognizer?.startListening(intent)
    }

    fun stop() {
        Log.i(TAG, "stop() chamado")
        recognizer?.stopListening()
    }

    fun destroy() {
        Log.i(TAG, "destroy() chamado")
        recognizer?.destroy()
    }

    private fun first(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    override fun onPartialResults(partialResults: Bundle?) {
        val text = first(partialResults)
        if (!text.isNullOrBlank()) {
            Log.i(TAG, "onPartialResults size: ${text.length}")
            onPartial(text)
        }
    }

    override fun onResults(results: Bundle?) {
        val text = first(results).orEmpty()
        Log.i(TAG, "onResults size: ${text.length}")
        
        if (text.isBlank()) {
            emptyAttempts++
            if (emptyAttempts >= 3) {
                Log.w(TAG, "Too many empty attempts, failing with ERROR_NO_MATCH")
                emptyAttempts = 0
                onFailure(SpeechRecognizer.ERROR_NO_MATCH)
            } else {
                Log.i(TAG, "Empty result, retrying ($emptyAttempts/3)")
                start() // retries
            }
        } else {
            emptyAttempts = 0
            onFinal(text)
        }
    }

    override fun onError(error: Int) {
        Log.e(TAG, "onError: ${speechErrorName(error)} (code=$error) etapa=${plan.stage} idioma=$lastTag")
        val handled = handleRecognitionFallback(context, plan, error) { exhausted ->
            if (exhausted) {
                plan.resetForNextTry()
                onFailure(error)
            } else {
                createRecognizer()
                start()
            }
        }
        if (!handled) onFailure(error)
    }

    override fun onReadyForSpeech(params: Bundle?) {
        Log.i(TAG, "onReadyForSpeech")
        Unit
    }

    override fun onBeginningOfSpeech() {
        Log.i(TAG, "onBeginningOfSpeech")
        Unit
    }

    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
        Log.i(TAG, "onEndOfSpeech")
        Unit
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
