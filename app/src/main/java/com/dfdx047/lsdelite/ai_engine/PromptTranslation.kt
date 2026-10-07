package com.dfdx047.lsdelite.ai_engine

/**
 * Traducao automatica do prompt de imagem para ingles (o Stable Diffusion entende bem melhor ingles).
 * So regras puras aqui (sem Android), para teste unitario; a chamada ao modelo fica no GenerationManager.
 */
object PromptTranslation {
    const val SYSTEM =
        "You translate image-generation prompts into English. Reply with ONLY the English prompt: " +
            "no quotes, no explanations, no notes. Keep names, numbers and style words. " +
            "If the text is already English, repeat it unchanged."

    /** Palavras que quase so existem em ingles (evita as ambiguas: "a", "in", "on", "man", "an"). */
    private val ENGLISH = setOf(
        "the", "and", "with", "of", "is", "are", "from", "wearing", "holding", "style", "photo", "portrait",
        "detailed", "realistic", "background", "lighting", "view", "quality", "beautiful", "cinematic",
        "painting", "illustration", "image", "her", "his", "its", "their", "very", "this", "that", "woman",
        "girl", "boy", "night", "city", "sky", "forest", "mountain", "house", "sitting", "standing", "under",
        "over", "into", "near", "behind", "front", "high", "digital", "art", "fantasy", "sunset", "sunrise",
    )

    private val WORD = Regex("[A-Za-z]+")

    /** Precisa traduzir? Letras fora do ASCII (acento, cirilico, CJK...) ou quase nenhuma palavra inglesa. */
    fun needsTranslation(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (t.any { it.code > 127 && it.isLetter() }) return true
        val words = WORD.findAll(t).map { it.value.lowercase() }.toList()
        if (words.isEmpty()) return false
        val hits = words.count { it in ENGLISH }
        return hits * 4 < words.size
    }

    /** Limite de tokens da traducao: curto, para nao atrasar a geracao da imagem. */
    fun maxTokens(prompt: String): Int = (prompt.length / 2).coerceIn(64, 256)

    /** Limpa a resposta do modelo: tira aspas, "Translation:" e quebras de linha. */
    fun clean(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("^(english\\s+)?(translation|prompt)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
        s = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        s = s.trim().trim('"', '\'', '`', '“', '”').trim()
        return s.take(500)
    }
}
