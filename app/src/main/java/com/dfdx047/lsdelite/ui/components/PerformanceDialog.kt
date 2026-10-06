package com.dfdx047.lsdelite.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.widget.Toast
import com.dfdx047.lsdelite.ai_engine.InferenceStatsStore
import com.dfdx047.lsdelite.ai_engine.PerfExport
import com.dfdx047.lsdelite.ai_engine.PerfExporter
import com.dfdx047.lsdelite.ai_engine.PerfSection
import com.dfdx047.lsdelite.model.Conversation
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.DeviceSnapshot
import com.dfdx047.lsdelite.ai_engine.DeviceStats
import com.dfdx047.lsdelite.ai_engine.InferenceMath
import com.dfdx047.lsdelite.ai_engine.InferenceStatsHub
import com.dfdx047.lsdelite.ai_engine.LastInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/** Rotulos da tela/relatorio no idioma do usuario (chave usada por [PerfExport]). */
@Composable
private fun perfLabels(): (String) -> String {
    val m = mapOf(
        "decode" to stringResource(R.string.perf_decode), "ms_token" to stringResource(R.string.perf_ms_token),
        "jitter" to stringResource(R.string.perf_jitter), "peak" to stringResource(R.string.perf_peak),
        "median" to stringResource(R.string.perf_median), "min" to stringResource(R.string.perf_min),
        "last" to stringResource(R.string.perf_section_last), "prefill" to stringResource(R.string.perf_section_prefill),
        "ttft" to stringResource(R.string.perf_ttft), "prompt" to stringResource(R.string.perf_prompt),
        "speed" to stringResource(R.string.perf_speed), "totals" to stringResource(R.string.perf_section_totals),
        "total_time" to stringResource(R.string.perf_total_time), "overall" to stringResource(R.string.perf_overall),
        "gen_tokens" to stringResource(R.string.perf_gen_tokens), "engine" to stringResource(R.string.perf_engine),
        "threads" to stringResource(R.string.perf_threads), "ctx" to stringResource(R.string.inf_section_context),
        "auto" to stringResource(R.string.inf_auto), "memory" to stringResource(R.string.perf_section_memory),
        "ram_free" to stringResource(R.string.perf_ram_free), "swap" to stringResource(R.string.perf_swap),
        "rss" to stringResource(R.string.perf_rss), "device" to stringResource(R.string.perf_section_device),
        "battery" to stringResource(R.string.perf_battery), "thermal" to stringResource(R.string.perf_thermal),
        "throttle" to stringResource(R.string.perf_throttle), "headroom" to stringResource(R.string.perf_headroom),
        "cores" to stringResource(R.string.perf_cores),
        "th0" to stringResource(R.string.perf_th_0), "th1" to stringResource(R.string.perf_th_1),
        "th2" to stringResource(R.string.perf_th_2), "th3" to stringResource(R.string.perf_th_3),
        "th4" to stringResource(R.string.perf_th_4),
    )
    return { k -> m[k] ?: k }
}

/**
 * Desempenho de UM chat: medidas da ultima resposta dele (velocidade token a token, prefill) e
 * estado do aparelho (memoria, bateria, termica, nucleos). Sem root: o que nao der para ler some.
 * O aparelho e relido a cada 1 s enquanto o dialogo esta aberto. "Exportar" salva TXT e HTML
 * (com o grafico) em Downloads/LSD Elite.
 *
 * [conversationId] null = ultima resposta de qualquer chat (chat novo, ainda sem id).
 */
@Composable
fun PerformanceDialog(conversationId: Long?, title: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember { InferenceStatsStore.init(context); true }
    val global by InferenceStatsHub.last.collectAsState()
    val perChat by InferenceStatsHub.byConversation.collectAsState()
    val l: LastInference? = if (conversationId != null) perChat[conversationId] else global
    val dev by produceState<DeviceSnapshot?>(null) {
        while (true) {
            value = withContext(Dispatchers.IO) { DeviceStats.snapshot(context) }
            delay(1000)
        }
    }
    val t = perfLabels()
    val sections = PerfExport.sections(l, dev, t)
    val screenTitle = stringResource(R.string.perf_title)
    val chartTitle = stringResource(R.string.perf_chart_title)
    val okMsg = stringResource(R.string.perf_exported)
    val failMsg = stringResource(R.string.perf_export_fail)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(screenTitle)
                if (!title.isNullOrBlank()) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (l == null) PerfNote(stringResource(R.string.perf_empty))
                sections.forEachIndexed { i, s ->
                    PerfTitle(s.title, first = i == 0)
                    s.rows.forEach { (k, v) -> PerfRow(k, v) }
                    s.note?.let { PerfNote(it) }
                    if (l != null && i == 0) l.series?.let { Sparkline(it.tps) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perf_close)) } },
        dismissButton = {
            if (l != null) TextButton(onClick = {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val name = title?.takeIf { it.isNotBlank() } ?: "chat"
                val subtitle = name + " · " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                val txt = PerfExport.toText("$screenTitle — $name", sections)
                val html = PerfExport.toHtml("$screenTitle — $name", subtitle, sections, l.series?.tps, chartTitle)
                val where = PerfExporter.save(context, PerfExport.fileBase(name, stamp), txt, html)
                Toast.makeText(context, if (where != null) "$okMsg ($where)" else failMsg, Toast.LENGTH_LONG).show()
            }) { Text(stringResource(R.string.perf_export)) }
        },
    )
}

/** Aba "Hardware" da lateral: lista os chats com a velocidade da ultima resposta; tocar abre o detalhe. */
@Composable
fun HardwareChatsDialog(conversations: List<Conversation>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember { InferenceStatsStore.init(context); true }
    val perChat by InferenceStatsHub.byConversation.collectAsState()
    var selected by remember { mutableStateOf<Conversation?>(null) }

    selected?.let { c ->
        PerformanceDialog(conversationId = c.id, title = c.title, onDismiss = { selected = null })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_hardware)) },
        text = {
            if (conversations.isEmpty()) {
                PerfNote(stringResource(R.string.perf_chats_empty))
            } else {
                LazyColumn {
                    items(conversations, key = { it.id }) { c ->
                        val m = perChat[c.id]
                        Row(
                            Modifier.fillMaxWidth().clickable { selected = c }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(c.title, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(
                                if (m != null) "%.1f tok/s · %s".format(Locale.US, m.decodeTps, m.backend)
                                else stringResource(R.string.perf_no_stats),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perf_close)) } },
    )
}

@Composable
private fun Sparkline(values: List<Float>) {
    if (values.size < 2) return
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        Modifier.fillMaxWidth().height(72.dp).padding(vertical = 8.dp),
    ) {
        val maxV = values.max().coerceAtLeast(0.1f)
        val step = size.width / (values.size - 1)
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v / maxV) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
private fun PerfRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun PerfTitle(text: String, first: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = if (first) 4.dp else 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun PerfNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}
