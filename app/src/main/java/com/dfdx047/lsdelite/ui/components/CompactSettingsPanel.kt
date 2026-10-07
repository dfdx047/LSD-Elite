package com.dfdx047.lsdelite.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.CompactSettings
import com.dfdx047.lsdelite.ai_engine.SummarySize

/**
 * Auto-compact (dentro dos Ajustes do modelo): liga/desliga, quando compactar, quantas mensagens
 * recentes ficam sem resumir e o tamanho do resumo. A gravacao e feita pelo "Aplicar" do dialogo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompactSettingsPanel(cfg: CompactSettings, onChange: (CompactSettings) -> Unit) {
    fun update(n: CompactSettings) = onChange(n.coerced())

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.compact_enable), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.compact_enable_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = cfg.enabled, onCheckedChange = { update(cfg.copy(enabled = it)) })
        }
        if (cfg.enabled) {
            Text(
                stringResource(R.string.compact_threshold, cfg.thresholdPct),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Slider(
                value = cfg.thresholdPct.toFloat(),
                onValueChange = { update(cfg.copy(thresholdPct = Math.round(it / 5f) * 5)) },
                valueRange = CompactSettings.THRESHOLD_MIN.toFloat()..CompactSettings.THRESHOLD_MAX.toFloat(),
            )
            Text(stringResource(R.string.compact_keep, cfg.keepRecent), style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.keepRecent.toFloat(),
                onValueChange = { update(cfg.copy(keepRecent = Math.round(it))) },
                valueRange = CompactSettings.KEEP_MIN.toFloat()..CompactSettings.KEEP_MAX.toFloat(),
            )
            Text(
                stringResource(R.string.compact_size_title),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummarySize.values().forEach { s ->
                    FilterChip(
                        selected = cfg.size == s,
                        onClick = { update(cfg.copy(size = s)) },
                        label = {
                            Text(
                                stringResource(
                                    when (s) {
                                        SummarySize.SHORT -> R.string.compact_size_short
                                        SummarySize.MEDIUM -> R.string.compact_size_medium
                                        SummarySize.LONG -> R.string.compact_size_long
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            Text(
                stringResource(R.string.compact_size_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Text(
            stringResource(R.string.compact_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
