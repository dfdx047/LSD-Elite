package com.dfdx047.lsdelite.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import java.util.Locale

/** Fracao do contexto usada (0..1). */
fun contextProgress(used: Int, max: Int): Float =
    if (max <= 0) 0f else (used.toFloat() / max).coerceIn(0f, 1f)

/** Quantos tokens faltam para o auto-compact entrar (nunca negativo). */
fun tokensUntilCompact(used: Int, compactAt: Int): Int = (compactAt - used).coerceAtLeast(0)

/** 850 -> "850", 1800 -> "1,8k", 12000 -> "12k". */
fun formatTokens(n: Int): String = when {
    n < 1000 -> n.coerceAtLeast(0).toString()
    n < 10_000 -> String.format(Locale.getDefault(), "%.1fk", n / 1000f)
    else -> "${n / 1000}k"
}

/** Mesma estimativa do auto-compact: caracteres / CHARS_PER_TOKEN. */
fun estimateContextTokens(summaryChars: Int, messageChars: Int, charsPerToken: Int): Int =
    (summaryChars + messageChars) / charsPerToken.coerceAtLeast(1)

/** "GPU(OpenCL)" -> "GPU", "NPU(QAIRT)" -> "NPU", vazio -> "—". */
fun engineLabel(raw: String): String = when {
    raw.isBlank() -> "—"
    raw.contains("NPU") -> "NPU"
    raw.contains("CPU") -> "CPU"
    raw.contains("GPU") -> "GPU"
    else -> raw
}

@Composable
fun ChatStatusBar(
    used: Int,
    max: Int,
    compactAt: Int,
    compacting: Boolean,
    tokensPerSecond: Float?,
    engine: String,
    modifier: Modifier = Modifier,
    compactMessages: Int = 0,
    compactBefore: Int = 0,
    compactAfter: Int = -1,
) {
    // Segundos desde que a compactacao comecou (o modelo esta lendo e resumindo; pode levar um pouco).
    val elapsedSec by androidx.compose.runtime.produceState(0, compacting) {
        value = 0
        while (compacting) {
            kotlinx.coroutines.delay(1000)
            value += 1
        }
    }
    val progress by animateFloatAsState(contextProgress(used, max), label = "ctxProgress")
    val scheme = MaterialTheme.colorScheme
    val barColor = if (used >= compactAt) scheme.tertiary else scheme.primary
    val trackColor = scheme.surfaceVariant
    val markerColor = scheme.onSurface
    val label = engineLabel(engine)
    val speed = tokensPerSecond?.let { String.format(Locale.getDefault(), "%.1f tok/s", it) } ?: "— tok/s"
    val contextText = "${formatTokens(used)} / ${formatTokens(max)} tokens"
    val (chipBg, chipFg) = when (label) {
        "GPU" -> scheme.primaryContainer to scheme.onPrimaryContainer
        "CPU" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        "NPU" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    val description = "$contextText, $speed, $label"

    Surface(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = description },
        shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceContainer,
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    contextText,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Text(speed, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                Surface(shape = RoundedCornerShape(50), color = chipBg) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = chipFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
            }
            if (compacting) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
            } else {
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(trackColor, size = size, cornerRadius = radius)
                    if (progress > 0f) {
                        drawRoundRect(barColor, size = Size(size.width * progress, size.height), cornerRadius = radius)
                    }
                    if (max > 0) {
                        val x = size.width * (compactAt.toFloat() / max).coerceIn(0f, 1f)
                        val w = 2.dp.toPx()
                        drawRect(markerColor, topLeft = Offset(x - w / 2f, 0f), size = Size(w, size.height))
                    }
                }
            }
            Text(
                when {
                    compacting && compactMessages > 0 -> stringResource(
                        R.string.chat_compacting_detail, compactMessages, formatTokens(compactBefore), elapsedSec,
                    )
                    compacting -> stringResource(R.string.chat_status_compacting)
                    compactAfter >= 0 -> stringResource(
                        R.string.chat_compacted_result, compactMessages, formatTokens(compactBefore), formatTokens(compactAfter),
                    )
                    else -> stringResource(R.string.chat_status_until_compact, formatTokens(tokensUntilCompact(used, compactAt)))
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
