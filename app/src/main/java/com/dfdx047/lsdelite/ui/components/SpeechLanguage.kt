package com.dfdx047.lsdelite.ui.components

import java.util.Locale

/**
 * Idioma de VOZ (microfone e modo Live), separado do idioma da interface.
 * "auto" = idioma do SISTEMA (quem fala costuma falar o idioma do aparelho, não o da interface).
 */
object SpeechLanguage {
    const val AUTO = "auto"

    /** Tags oferecidas em Configurações > Idioma de voz (além de "auto"). */
    val tags: List<String> = listOf(
        "pt-BR", "pt-PT", "en-US", "en-GB", "es-ES", "es-MX",
        "fr-FR", "de-DE", "it-IT", "ja-JP", "ru-RU", "zh-CN", "hi-IN",
    )

    /** Preferência atual (atualizada pelo DataStore em LsdEliteApp). */
    @Volatile
    var selected: String = AUTO
        private set

    /** Aplica a preferência e zera o estado de tentativas (muda o idioma = recomeça do zero). */
    fun set(tag: String) {
        selected = tag
        SpeechPlan.resetAll()
    }

    /** Função pura: qual locale usar para a voz. */
    fun resolve(choice: String, system: Locale): Locale =
        if (choice == AUTO || choice.isBlank()) system else Locale.forLanguageTag(choice)

    /** Nome do idioma no próprio idioma (ex.: "Português (Brasil)"). */
    fun displayName(tag: String): String {
        val l = Locale.forLanguageTag(tag)
        return l.getDisplayName(l).replaceFirstChar { it.uppercase(l) }
    }

    private fun norm(tag: String) = tag.replace('_', '-').lowercase(Locale.ROOT)

    /**
     * Função pura: dada a tag pedida e os idiomas disponíveis, escolhe a que atende.
     * Mesma tag > mesmo idioma com outra região (ex.: pediu pt-PT, existe pt-BR) > null.
     */
    fun pickTag(wanted: String, available: Collection<String>): String? {
        val w = norm(wanted)
        available.firstOrNull { norm(it) == w }?.let { return it }
        val lang = w.substringBefore('-')
        return available.firstOrNull { norm(it).substringBefore('-') == lang }
    }
}

/**
 * Etapas de tentativa do reconhecedor, compartilhadas pelo ditado e pelo Live.
 * 0 = on-device (offline); 1 = reconhecedor padrão do sistema, preferindo offline;
 * 2 = padrão do sistema, online; 3 = padrão, deixando o sistema escolher o idioma.
 * A etapa que funciona fica guardada enquanto o app vive.
 */
internal class SpeechPlan {
    companion object {
        @Volatile private var stickyStage = 0
        @Volatile private var stickyTag: String? = null
        @Volatile private var stickySearched = false

        fun resetAll() {
            stickyStage = 0
            stickyTag = null
            stickySearched = false
        }
    }

    val stage: Int get() = stickyStage
    var tagOverride: String?
        get() = stickyTag
        set(value) { stickyTag = value }
    var triedTagSearch: Boolean
        get() = stickySearched
        set(value) { stickySearched = value }

    val forceStandard: Boolean get() = stickyStage >= 1
    val preferOffline: Boolean get() = stickyStage <= 1

    /** Tag a enviar em EXTRA_LANGUAGE; null = não enviar (deixa o sistema escolher). */
    fun languageTag(system: Locale): String? =
        if (stickyStage >= 3) null
        else stickyTag ?: SpeechLanguage.resolve(SpeechLanguage.selected, system).toLanguageTag()

    /** Zera tudo para a próxima tentativa do usuário (depois que todas as etapas falharam). */
    fun resetForNextTry() = resetAll()

    /** Avança para a próxima etapa. Devolve false se não há mais. */
    fun advance(): Boolean {
        if (stickyStage >= 3) return false
        stickyStage++
        return true
    }
}
