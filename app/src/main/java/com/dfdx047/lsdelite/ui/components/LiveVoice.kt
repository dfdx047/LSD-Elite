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
import java.util.Locale

/** Mapeamento de idioma → região padrão quando a tag vem sem país/região. */
private val DEFAULT_REGION_MAP = mapOf(
    "pt" to "PT",
    "en" to "US",
    "es" to "ES",
    "fr" to "FR",
    "de" to "DE",
    "it" to "IT",
    "ru" to "RU",
    "ja" to "JP",
    "zh" to "CN",
    "hi" to "IN",
)

/**
 * Resolve um languageTag (que pode ser apenas o código de idioma, ex: "pt") para uma tag completa
 * com região, adequada para SpeechRecognizer e TextToSpeech.
 *
 * Regras:
 * 1. Se a tag já contém hífen/região (ex: "pt-BR"), retorna direto.
 * 2. Se o idioma da tag bater com Locale.getDefault().language, usa Locale.getDefault() inteiro
 *    (preserva a região real do aparelho quando coincide).
 * 3. Senão, procura a região padrão na tabela DEFAULT_REGION_MAP.
 * 4. Fallback final: Locale.getDefault().
 */
private fun resolveLanguageTag(tag: String?): Locale {
    if (tag == null) return Locale.getDefault()

    // Se já tem região (contém "-"), tenta usar direto.
    if (tag.contains("-")) {
        try { return Locale.forLanguageTag(tag) } catch (_: Exception) { /* falls through */ }
    }

    val idioma = tag.lowercase()

    // Se o idioma bater com o do sistema, usa o locale completo do dispositivo (com região real).
    if (idioma == Locale.getDefault().language) {
        return Locale.getDefault()
    }

    // Região padrão por idioma.
    val regiao = DEFAULT_REGION_MAP[idioma]
    if (regiao != null) {
        try { return Locale(idioma, regiao.lowercase()) } catch (_: Exception) { /* falls through */ }
    }

    // Fallback final.
    return Locale.getDefault()
}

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
    private val languageTag: String? = null,
) {
    private var ready = false
    @Volatile private var lastUtteranceId: String? = null
    private var gender = LiveVoiceGender.FEMALE

    /** Locale resolvido a partir do languageTag (ou Locale.getDefault como fallback). */
    private val locale: Locale get() = resolveLanguageTag(languageTag)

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
            .replace(Regex("```[\\s\\S]*?(```|$)"), " (código omitido) ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\]"), "$1")
            .replace(Regex("[*_#`>|~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

/** Escuta uma fala completa (com resultados parciais) usando o reconhecedor do sistema. */
class LiveListener(
    context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onFailure: (Int) -> Unit,
    private val languageTag: String? = null,
) : RecognitionListener {
    private val recognizer: SpeechRecognizer? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
        else -> null
    }?.also { it.setRecognitionListener(this) }

    val isAvailable: Boolean get() = recognizer != null

    /** Locale resolvido a partir do languageTag (ou Locale.getDefault como fallback). */
    private val locale: Locale get() = resolveLanguageTag(languageTag)

    fun start() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        recognizer?.startListening(intent)
    }

    fun stop() {
        recognizer?.stopListening()
    }

    fun destroy() {
        recognizer?.destroy()
    }

    private fun first(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    override fun onPartialResults(partialResults: Bundle?) {
        first(partialResults)?.let(onPartial)
    }

    override fun onResults(results: Bundle?) = onFinal(first(results).orEmpty())
    override fun onError(error: Int) = onFailure(error)
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
