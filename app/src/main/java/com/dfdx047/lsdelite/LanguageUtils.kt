package com.dfdx047.lsdelite

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.first
import java.util.Locale

/** Utilitário para gerenciar idiomas do app. */
object LanguageUtils {

    /** Os 10 idiomas suportados pelo app. */
    private val SUPPORTED_TAGS = listOf("pt", "en", "es", "fr", "de", "it", "ru", "ja", "zh", "hi")

    /** Lista de objetos LanguageInfo para exibir no seletor. */
    val availableLanguages: List<LanguageInfo> = listOf(
        LanguageInfo("pt", "Português"),
        LanguageInfo("en", "English"),
        LanguageInfo("es", "Español"),
        LanguageInfo("fr", "Français"),
        LanguageInfo("de", "Deutsch"),
        LanguageInfo("it", "Italiano"),
        LanguageInfo("ru", "Русский"),
        LanguageInfo("ja", "日本語"),
        LanguageInfo("zh", "中文"),
        LanguageInfo("hi", "हिन्दी"),
    )

    data class LanguageInfo(val tag: String, val displayName: String) {
        val locale: Locale get() = Locale.forLanguageTag(tag)
    }

    /** Retorna o idioma do dispositivo que corresponde a um dos suportados, ou null se nenhum. */
    fun detectDeviceLanguage(): String? {
        val deviceLocale = Locale.getDefault()
        val deviceTag = deviceLocale.toLanguageTag()
        // Tenta o tag completo (ex: "pt-BR")
        if (SUPPORTED_TAGS.contains(deviceTag)) return deviceTag
        // Tenta apenas o código de idioma (ex: "pt")
        val twoLetter = deviceLocale.language.lowercase()
        return if (SUPPORTED_TAGS.contains(twoLetter)) twoLetter else null
    }

    /** Se nenhum idioma suportado for encontrado, retorna "en" como fallback. */
    fun resolveLanguage(deviceLang: String?): String {
        return deviceLang ?: "en"
    }

    /** Aplica o idioma no app (via AppCompatDelegate). */
    fun applyLanguage(tag: String) {
        val locales = LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** Verifica se o idioma atual do app é um dos suportados. */
    fun getCurrentLanguageTag(context: Context): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        val tag = locales.toLanguageTags()
        if (tag.isNotEmpty() && SUPPORTED_TAGS.any { tag.startsWith(it) }) return tag.substringBefore('-').lowercase()
        // Fallback para o locale do dispositivo
        return Locale.getDefault().language.lowercase()
    }

    /** Inicializa o idioma na primeira execução: auto-detect + fallback. */
    suspend fun initializeLocaleIfNeeded(context: Context, prefsRepo: com.dfdx047.lsdelite.data.repository.PreferencesRepository) {
        val currentTag = prefsRepo.preferences.first().selectedLanguageTag
        if (currentTag != null) return // Já foi inicializado

        val deviceLang = detectDeviceLanguage()
        val resolved = resolveLanguage(deviceLang)
        applyLanguage(resolved)
        // Salva para não rodar auto-detect de novo
        android.util.Log.d("LanguageUtils", "Auto-detected language: $resolved (device: ${deviceLang ?: "none"})")
    }
}

/** Desembrulha o Context para encontrar a Activity real, atravessando a cadeia de ContextWrapper. */
fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
