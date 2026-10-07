package com.dfdx047.lsdelite.ui.components

import android.app.ActivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.ComputeBackend
import com.dfdx047.lsdelite.ai_engine.ContextSize
import com.dfdx047.lsdelite.ai_engine.GenieXLlmEngine
import com.dfdx047.lsdelite.ai_engine.GgufMeta
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.InferenceMath
import com.dfdx047.lsdelite.ai_engine.InferenceSettings
import com.dfdx047.lsdelite.ai_engine.InferenceSettingsStore
import com.dfdx047.lsdelite.data.repository.PreferencesRepository
import com.dfdx047.lsdelite.model.AiModel
import com.geniex.sdk.ModelManagerWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ajustes de inferencia do modelo atual: motor (Auto/GPU/CPU/NPU), threads, tamanho do contexto
 * (com a memoria do KV cache de cada opcao) e limite de tokens por resposta.
 * Threads/contexto/motor recarregam o modelo na proxima resposta; o limite de tokens vale ja.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InferenceDialog(
    model: AiModel,
    thinking: Boolean,
    conversationId: Long?,
    onDismiss: () -> Unit,
    onApplied: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember { PreferencesRepository(context.applicationContext) }
    val initial = remember(model.id, conversationId) { InferenceSettingsStore.resolve(context, model.id, conversationId) }

    var backend by remember { mutableStateOf(ComputeBackend.AUTO) }
    var threads by remember { mutableStateOf(initial.threads) }
    var ctx by remember { mutableStateOf(initial.ctx) }
    var maxText by remember { mutableStateOf(if (initial.maxTokens > 0) initial.maxTokens.toString() else "") }
    var meta by remember { mutableStateOf<GgufMeta.Info?>(null) }
    var compactCfg by remember { mutableStateOf(com.dfdx047.lsdelite.ai_engine.CompactSettingsStore.get(context)) }

    // Sem chat ainda (conversa nova), so existe o global; com chat, o padrao e ajustar so este chat.
    var applyAll by remember { mutableStateOf(conversationId == null) }
    LaunchedEffect(conversationId) {
        backend = InferenceSettingsStore.chatBackend(conversationId) ?: prefsRepo.preferences.first().computeBackend
    }
    LaunchedEffect(model.id) {
        meta = withContext(Dispatchers.IO) {
            runCatching {
                GenieXLlmEngine.ensureSdkInitialized(context)
                ModelManagerWrapper.getPaths(model.id)?.model_path?.let { GgufMeta.read(it) }
            }.getOrNull()
        }
    }

    val cpuCount = remember { Runtime.getRuntime().availableProcessors() }
    val suggested = remember { InferenceMath.recommendThreads(InferenceMath.readCpuMaxFreqsKhz(cpuCount), cpuCount) }
    val availBytes = remember {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        info.availMem
    }
    val defaultCtx = ContextSize.defaultForGguf(model, thinking)

    fun kvFor(c: Int): Int? = meta?.let { InferenceMath.kvMiB(it.layers, it.kvHeads, it.headDim, c) }
    fun fits(c: Int): Boolean {
        val m = meta ?: return true
        if (m.contextLength > 0 && c > m.contextLength) return false
        return InferenceMath.kvBytes(m.layers, m.kvHeads, m.headDim, c) <= availBytes * 0.35
    }

    val backends = buildList {
        add(ComputeBackend.AUTO); add(ComputeBackend.GPU); add(ComputeBackend.CPU)
        if (HardwareGuard.cdspAvailable) add(ComputeBackend.NPU)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.inf_title))
                Text(
                    model.shortName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // ---- Processamento
                InfSectionTitle(stringResource(R.string.inf_section_engine), first = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    backends.forEach { b ->
                        FilterChip(
                            selected = backend == b,
                            onClick = { backend = b },
                            label = {
                                Text(if (b == ComputeBackend.AUTO) stringResource(R.string.inf_auto) else b.name)
                            },
                        )
                    }
                }
                InfNote(stringResource(R.string.inf_qairt_note))

                // ---- Threads
                InfSectionTitle(stringResource(R.string.inf_section_threads))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(0) + (1..cpuCount.coerceIn(1, 12))).forEach { n ->
                        FilterChip(
                            selected = threads == n,
                            onClick = { threads = n },
                            label = { Text(if (n == 0) stringResource(R.string.inf_auto) else n.toString()) },
                        )
                    }
                }
                InfNote(stringResource(R.string.inf_threads_suggested, suggested))
                InfNote(stringResource(R.string.inf_threads_note))

                // ---- Contexto
                InfSectionTitle(stringResource(R.string.inf_section_context))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(0) + InferenceMath.CONTEXT_STEPS.filter { it >= ContextSize.MIN_CTX }).forEach { c ->
                        val value = if (c == 0) defaultCtx else c
                        FilterChip(
                            selected = ctx == c,
                            onClick = { ctx = c },
                            enabled = c == 0 || c == ctx || fits(c),
                            label = {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(if (c == 0) stringResource(R.string.inf_auto) else InferenceMath.formatCtx(c))
                                    val sub = buildString {
                                        if (c == 0) append(InferenceMath.formatCtx(defaultCtx))
                                        kvFor(value)?.let {
                                            if (isNotEmpty()) append(" · ")
                                            append("$it MiB")
                                        }
                                    }
                                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall)
                                }
                            },
                        )
                    }
                }
                InfNote(stringResource(R.string.inf_kv_note))

                // ---- Maximo de tokens
                InfSectionTitle(stringResource(R.string.inf_section_max))
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { v -> maxText = v.filter { it.isDigit() }.take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("0") },
                    supportingText = { Text(stringResource(R.string.inf_max_hint)) },
                )
                // ---- Auto-compact
                InfSectionTitle(stringResource(R.string.compact_section))
                CompactSettingsPanel(compactCfg, onChange = { compactCfg = it })

                InfNote(stringResource(R.string.inf_reload_note))

                if (conversationId != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.inf_apply_all),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = applyAll, onCheckedChange = { applyAll = it })
                    }
                    InfNote(stringResource(R.string.inf_scope_note))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val max = maxText.toIntOrNull() ?: 0
                val chosen = InferenceSettings(threads = threads, ctx = ctx, maxTokens = max)
                com.dfdx047.lsdelite.ai_engine.CompactSettingsStore.set(context, compactCfg)
                scope.launch {
                    if (conversationId != null && !applyAll) {
                        // So este chat: nao mexe no global.
                        InferenceSettingsStore.setChat(context, conversationId, chosen, backend)
                    } else {
                        // Global: vale para todos os chats que nao tem ajuste proprio.
                        InferenceSettingsStore.set(context, model.id, chosen)
                        prefsRepo.setComputeBackend(backend)
                        if (conversationId != null) InferenceSettingsStore.clearChat(context, conversationId)
                    }
                    onApplied()
                    onDismiss()
                }
            }) { Text(stringResource(R.string.inf_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.inf_cancel)) }
        },
    )
}

@Composable
private fun InfSectionTitle(text: String, first: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = if (first) 4.dp else 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun InfNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}
