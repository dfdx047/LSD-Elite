package com.dfdx047.lsdelite.ai_engine

import android.os.Build
import com.dfdx047.lsdelite.BuildConfig

/** Pure decision logic for recommendedCoderModelId — testable without Build.SOC_MODEL. */
fun recommendCoderModelId(tier: ChipTier, ramGb: Int, commercialEdition: Boolean): String =
    if (tier == ChipTier.TOP && ramGb >= 12) "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF"
    else if (commercialEdition) "Qwen/Qwen3-4B-GGUF"
    else "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF"


class UnsupportedHardwareException(soc: String) :
    IllegalStateException("SoC não suportado ($soc). O LSD Elite exige Snapdragon (NPU Hexagon + GPU Adreno); inferência em CPU é proibida.")

enum class ChipTier { TOP, HIGH, MID, UNKNOWN }

/**
 * O que o app sabe sobre o chip do aparelho.
 * @param htp geração da NPU Hexagon (79 = 8 Elite). O Stable Diffusion embarcado foi compilado
 *   para HTP v79 — em outras gerações ele pode não carregar.
 * @param tested já validado em aparelho real. Chips não testados recebem um aviso.
 */
data class ChipInfo(
    val name: String,
    val tier: ChipTier,
    val htp: Int?,
    val tested: Boolean,
) {
    val imagesSupported: Boolean get() = htp == 79
}

/**
 * Detecta o Snapdragon do aparelho. A inferência só é liberada em Adreno/Hexagon, nunca há
 * fallback para CPU. Variantes custom (portáteis, carros, IoT) com nomes próprios de SoC são
 * mapeadas para a família equivalente e marcadas como "não testadas".
 */
object HardwareGuard {
    val socManufacturer: String = Build.SOC_MANUFACTURER.orEmpty()
    val socModel: String = Build.SOC_MODEL.orEmpty()

    val isSnapdragon: Boolean =
        socManufacturer.equals("QTI", ignoreCase = true) ||
            socManufacturer.contains("qualcomm", ignoreCase = true) ||
            Build.HARDWARE.contains("qcom", ignoreCase = true)

    private data class Entry(val prefixes: List<String>, val info: ChipInfo)

    private val table = listOf(
        Entry(listOf("SM8850"), ChipInfo("Snapdragon 8 Elite Gen 5", ChipTier.TOP, 81, tested = false)),
        Entry(listOf("SM8750"), ChipInfo("Snapdragon 8 Elite", ChipTier.TOP, 79, tested = true)),
        // Variante do 8 Elite para portáteis (ex.: AYN Odin 3 reporta "CQ8725S").
        Entry(listOf("CQ8725", "QCS8725", "QCM8725"), ChipInfo("Snapdragon 8 Elite (variante para portáteis)", ChipTier.TOP, 79, tested = false)),
        Entry(listOf("SM8735"), ChipInfo("Snapdragon 8s Gen 4", ChipTier.HIGH, 79, tested = false)),
        Entry(listOf("SM8650"), ChipInfo("Snapdragon 8 Gen 3", ChipTier.HIGH, 75, tested = true)),
        Entry(listOf("SM8635"), ChipInfo("Snapdragon 8s Gen 3", ChipTier.HIGH, 75, tested = false)),
        Entry(listOf("SM8550"), ChipInfo("Snapdragon 8 Gen 2", ChipTier.HIGH, 73, tested = false)),
        Entry(listOf("SM8475"), ChipInfo("Snapdragon 8+ Gen 1", ChipTier.MID, 69, tested = false)),
        Entry(listOf("SM8450"), ChipInfo("Snapdragon 8 Gen 1", ChipTier.MID, 69, tested = false)),
        Entry(listOf("SM7675"), ChipInfo("Snapdragon 7+ Gen 3", ChipTier.MID, 73, tested = false)),
        Entry(listOf("SM7750"), ChipInfo("Snapdragon 7 Gen 4", ChipTier.MID, 75, tested = false)),
        Entry(listOf("SM7635"), ChipInfo("Snapdragon 7s Gen 3", ChipTier.MID, 73, tested = false)),
        Entry(listOf("SM7550"), ChipInfo("Snapdragon 7 Gen 3", ChipTier.MID, 73, tested = false)),
        Entry(listOf("SM7475"), ChipInfo("Snapdragon 7+ Gen 2", ChipTier.MID, 69, tested = false)),
        Entry(listOf("SM7450"), ChipInfo("Snapdragon 7 Gen 1", ChipTier.MID, 68, tested = false)),
        Entry(listOf("SM7435"), ChipInfo("Snapdragon 7s Gen 2", ChipTier.MID, 69, tested = false)),
    )

    val chip: ChipInfo = table.firstOrNull { e -> e.prefixes.any { socModel.startsWith(it, ignoreCase = true) } }?.info
        ?: ChipInfo(if (isSnapdragon) "Snapdragon" else socManufacturer.ifBlank { Build.HARDWARE }, ChipTier.UNKNOWN, null, tested = false)

    val isEliteTier: Boolean get() = chip.tier == ChipTier.TOP

    val friendlyName: String
        get() = if (socModel.isNotBlank()) "${chip.name} ($socModel)" else chip.name

    /** Modelo de texto recomendado para este chip + RAM (id do catálogo). */
    fun recommendedTextModelId(ramGb: Int): String = when {
        chip.tier == ChipTier.TOP && ramGb >= 12 -> "Qwen/Qwen3-8B-GGUF"
        chip.tier == ChipTier.HIGH && ramGb >= 16 -> "Qwen/Qwen3-8B-GGUF"
        else -> "Qwen/Qwen3-4B-GGUF"
    }

    /** Modelo de código recomendado (o 3B só existe na edição Pessoal). */
    fun recommendedCoderModelId(ramGb: Int): String = recommendedCoderModelId(ramGb, BuildConfig.COMMERCIAL_EDITION)

    fun recommendedCoderModelId(ramGb: Int, commercialEdition: Boolean): String =
        recommendCoderModelId(chip.tier, ramGb, commercialEdition)

    /** Aviso para chips ainda não validados (null quando já testado). */
    val untestedWarning: String?
        get() = when {
            !isSnapdragon -> null
            !chip.tested -> "Este chip (${friendlyName}) ainda não foi testado no LSD Elite. " +
                "Os modelos devem rodar, mas podem fechar o app. Se acontecer, prefira os modelos menores."
            else -> null
        }

    /** Verifica se o dispositivo de NPU/DSP Hexagon está acessível. */
    val hexagonDspAccessible: Boolean
        get() {
            // Tenta abrir /dev/cdsp — se o arquivo não existir, o SDK nativo crasha com SIGABRT
            return try {
                java.io.RandomAccessFile("/dev/cdsp", "r").use { true }
            } catch (_: Exception) { false }
        }
    /** Verdadeiro quando o CDSP (DSP Hexagon) está acessível — usado para bloquear load antes do crash. */
    val cdspAvailable: Boolean get() = CdspProbe.isAvailable()

    fun requireSnapdragon() {
        if (!isSnapdragon) throw UnsupportedHardwareException(friendlyName)
    }
}
