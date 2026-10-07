package com.dfdx047.lsdelite.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dfdx047.lsdelite.model.ChatMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** Configurações de geração de imagem, lembradas entre sessões. */
data class ImageSettings(
    val negativePrompt: String = DEFAULT_NEGATIVE,
    val steps: Int = 20,
    val guidanceScale: Float = 7.5f,
    /** null = seed aleatória a cada geração. */
    val fixedSeed: Long? = null,
    val vPrediction: Boolean = false,
    val vaeScaling: Boolean = false,
    /** Traduz o prompt para ingles (com um modelo de texto baixado) antes de gerar a imagem. */
    val translatePrompt: Boolean = true,
) {
    companion object {
        const val DEFAULT_NEGATIVE = "blurry, low quality, deformed, watermark, text"
    }
}

data class AppPreferences(
    val onboarded: Boolean = false,
    val userName: String = "",
    /** Objetivo principal escolhido nas boas-vindas: define o modelo padrão de novas conversas. */
    val primaryMode: ChatMode = ChatMode.GENERAL,
    val amoled: Boolean = false,
    /** Mantém a geração rodando com o app em segundo plano e avisa por notificação. */
    val backgroundGeneration: Boolean = true,
    val lastChatModelId: String? = null,
    val lastCoderModelId: String? = null,
    /** Modo "pensar mais" (só vale para modelos Qwen3). */
    val thinking: Boolean = false,
    val image: ImageSettings = ImageSettings(),
    /** Voz do modo Live: masculina (true) ou feminina (false). */
    val liveVoiceMale: Boolean = false,
    /** Tag de idioma selecionada pelo usuário (ex: "pt", "en", "es"). Null = ainda não definido. */
    val selectedLanguageTag: String? = null,
    /** Idioma de voz (microfone e Live): "auto" = idioma do sistema, ou uma tag como "pt-BR". */
    val speechLanguage: String = "auto",
    /** IDs dos modelos pesados que já receberam aviso e foram confirmados pelo usuário. */
    val heavyAcked: Set<String> = emptySet(),
    /** Backend de processamento LLM */
    val computeBackend: com.dfdx047.lsdelite.ai_engine.ComputeBackend = com.dfdx047.lsdelite.ai_engine.ComputeBackend.AUTO,
)

class PreferencesRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object Keys {
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val NAME = stringPreferencesKey("user_name")
        val PRIMARY = stringPreferencesKey("primary_mode")
        val AMOLED = booleanPreferencesKey("amoled")
        val BACKGROUND = booleanPreferencesKey("background_generation")
        val LAST_CHAT = stringPreferencesKey("last_chat_model")
        val LAST_CODER = stringPreferencesKey("last_coder_model")
        val THINKING = booleanPreferencesKey("thinking")
        val LIVE_MALE = booleanPreferencesKey("live_voice_male")
        val SELECTED_LANG = stringPreferencesKey("selected_language_tag")
        val SPEECH_LANG = stringPreferencesKey("speech_language")
        val COMPUTE_BACKEND = stringPreferencesKey("compute_backend")
        val IMG_NEGATIVE = stringPreferencesKey("img_negative")
        val IMG_STEPS = intPreferencesKey("img_steps")
        val IMG_GUIDANCE = floatPreferencesKey("img_guidance")
        val IMG_SEED = longPreferencesKey("img_seed")
        val IMG_VPRED = booleanPreferencesKey("img_vpred")
        val IMG_VAESCALE = booleanPreferencesKey("img_vae_scale")
        val IMG_TRANSLATE = booleanPreferencesKey("img_translate")
        val HEAVY_ACKED = stringSetPreferencesKey("heavy_acked")
    }

    val preferences: Flow<AppPreferences> = store.data.map { p ->
        AppPreferences(
            onboarded = p[Keys.ONBOARDED] ?: false,
            userName = p[Keys.NAME].orEmpty(),
            primaryMode = runCatching { ChatMode.valueOf(p[Keys.PRIMARY] ?: "") }.getOrDefault(ChatMode.GENERAL),
            amoled = p[Keys.AMOLED] ?: false,
            backgroundGeneration = p[Keys.BACKGROUND] ?: true,
            lastChatModelId = p[Keys.LAST_CHAT],
            lastCoderModelId = p[Keys.LAST_CODER],
            thinking = p[Keys.THINKING] ?: false,
            liveVoiceMale = p[Keys.LIVE_MALE] ?: false,
            selectedLanguageTag = p[Keys.SELECTED_LANG],
            speechLanguage = p[Keys.SPEECH_LANG] ?: "auto",
            computeBackend = runCatching { com.dfdx047.lsdelite.ai_engine.ComputeBackend.valueOf(p[Keys.COMPUTE_BACKEND] ?: "") }.getOrDefault(com.dfdx047.lsdelite.ai_engine.ComputeBackend.AUTO),
            image = ImageSettings(
                negativePrompt = p[Keys.IMG_NEGATIVE] ?: ImageSettings.DEFAULT_NEGATIVE,
                steps = p[Keys.IMG_STEPS] ?: 20,
                guidanceScale = p[Keys.IMG_GUIDANCE] ?: 7.5f,
                fixedSeed = p[Keys.IMG_SEED],
                vPrediction = p[Keys.IMG_VPRED] ?: false,
                vaeScaling = p[Keys.IMG_VAESCALE] ?: false,
                translatePrompt = p[Keys.IMG_TRANSLATE] ?: true,
            ),
            heavyAcked = p[Keys.HEAVY_ACKED] ?: emptySet(),
        )
    }

    suspend fun completeOnboarding(name: String, primaryMode: ChatMode) = store.edit {
        it[Keys.NAME] = name.trim()
        it[Keys.PRIMARY] = primaryMode.name
        it[Keys.ONBOARDED] = true
    }

    suspend fun setUserName(name: String) = store.edit { it[Keys.NAME] = name.trim() }
    suspend fun setPrimaryMode(mode: ChatMode) = store.edit { it[Keys.PRIMARY] = mode.name }
    suspend fun setAmoled(enabled: Boolean) = store.edit { it[Keys.AMOLED] = enabled }
    suspend fun setBackgroundGeneration(enabled: Boolean) = store.edit { it[Keys.BACKGROUND] = enabled }
    suspend fun setThinking(enabled: Boolean) = store.edit { it[Keys.THINKING] = enabled }
    suspend fun setLiveVoiceMale(male: Boolean) = store.edit { it[Keys.LIVE_MALE] = male }
    suspend fun setSelectedLanguage(tag: String) = store.edit { it[Keys.SELECTED_LANG] = tag.lowercase() }
    suspend fun setSpeechLanguage(tag: String) = store.edit { it[Keys.SPEECH_LANG] = tag }
    suspend fun setComputeBackend(backend: com.dfdx047.lsdelite.ai_engine.ComputeBackend) = store.edit { it[Keys.COMPUTE_BACKEND] = backend.name }

    suspend fun setLastModel(mode: ChatMode, modelId: String) = store.edit {
        if (mode == ChatMode.CODER) it[Keys.LAST_CODER] = modelId else it[Keys.LAST_CHAT] = modelId
    }

    suspend fun setImageSettings(settings: ImageSettings) = store.edit {
        it[Keys.IMG_NEGATIVE] = settings.negativePrompt
        it[Keys.IMG_STEPS] = settings.steps
        it[Keys.IMG_GUIDANCE] = settings.guidanceScale
        it[Keys.IMG_VPRED] = settings.vPrediction
        it[Keys.IMG_VAESCALE] = settings.vaeScaling
        it[Keys.IMG_TRANSLATE] = settings.translatePrompt
        val seed = settings.fixedSeed
        if (seed == null) it.remove(Keys.IMG_SEED) else it[Keys.IMG_SEED] = seed
    }

    suspend fun ackHeavyModel(modelId: String) = store.edit { prefs ->
        val current = prefs[Keys.HEAVY_ACKED] ?: emptySet()
        prefs[Keys.HEAVY_ACKED] = current + modelId
    }

    fun isModelHeavyAcknowledged(modelId: String): Boolean {
        return false  // placeholder — actual check uses preferences flow in UI layer
    }

    /** Reactive stream of acknowledged heavy model IDs. */
    val heavyAckedFlow: Flow<Set<String>> = store.data.map { it[Keys.HEAVY_ACKED] ?: emptySet() }
}
