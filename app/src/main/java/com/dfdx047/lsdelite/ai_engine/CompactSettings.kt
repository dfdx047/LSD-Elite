package com.dfdx047.lsdelite.ai_engine

/** Tamanho do resumo do auto-compact: mais curto = mais rapido e libera mais contexto. */
enum class SummarySize(val maxTokens: Int, val maxChars: Int, val words: Int) {
    SHORT(250, 900, 100),
    MEDIUM(400, 1500, 150),
    LONG(700, 2600, 260),
}

/** Ajustes do auto-compact (valem para todos os chats). */
data class CompactSettings(
    val enabled: Boolean = true,
    /** Compacta quando o contexto passa desta porcentagem. */
    val thresholdPct: Int = 50,
    /** Quantas mensagens recentes ficam sem resumir. */
    val keepRecent: Int = 6,
    val size: SummarySize = SummarySize.MEDIUM,
) {
    val thresholdRatio: Double get() = thresholdPct.coerceIn(THRESHOLD_MIN, THRESHOLD_MAX) / 100.0
    val summaryMaxTokens: Int get() = size.maxTokens
    val summaryMaxChars: Int get() = size.maxChars
    val summaryWords: Int get() = size.words

    /** Mesmos ajustes com os numeros dentro dos limites aceitos. */
    fun coerced(): CompactSettings = copy(
        thresholdPct = thresholdPct.coerceIn(THRESHOLD_MIN, THRESHOLD_MAX),
        keepRecent = keepRecent.coerceIn(KEEP_MIN, KEEP_MAX),
    )

    companion object {
        const val THRESHOLD_MIN = 20
        const val THRESHOLD_MAX = 90
        const val KEEP_MIN = 2
        const val KEEP_MAX = 20
    }
}
