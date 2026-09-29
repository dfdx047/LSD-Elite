package com.dfdx047.lsdelite.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.ContextSize
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelChannel
import com.dfdx047.lsdelite.model.ModelKind
import com.dfdx047.lsdelite.viewmodel.ModelOption
import kotlinx.coroutines.launch

/**
 * Seletor de modelo do topo do chat (como o do Gemini): todos os modelos de texto, baixados
 * ou não, cada um com seu próprio botão de download — dá para baixar vários ao mesmo tempo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    options: List<ModelOption>,
    selected: AiModel,
    thinking: Boolean,
    onSelect: (AiModel) -> Unit,
    onDownload: (AiModel) -> Unit,
    onCancelDownload: (AiModel) -> Unit,
    onThinkingChange: (Boolean) -> Unit,
    onOpenManager: () -> Unit,
    onDismiss: () -> Unit,
    preferencesRepository: com.dfdx047.lsdelite.data.repository.PreferencesRepository? = null,
    deviceRamGb: Int = 12,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            SectionLabel(stringResource(R.string.picker_section_chat))
            options.filter { it.model.kind == ModelKind.LLM_CHAT }.forEach { option ->
                ModelRow(option, option.model.id == selected.id, onSelect, onDownload, onCancelDownload, preferencesRepository, deviceRamGb)
            }
            SectionLabel(stringResource(R.string.picker_section_code))
            options.filter { it.model.kind == ModelKind.LLM_CODER }.forEach { option ->
                ModelRow(option, option.model.id == selected.id, onSelect, onDownload, onCancelDownload, preferencesRepository, deviceRamGb)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.thinking_mode)) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (selected.supportsThinking) R.string.thinking_mode_desc else R.string.thinking_mode_unavailable,
                        ),
                    )
                },
                leadingContent = { Icon(Icons.Rounded.Lightbulb, null) },
                trailingContent = {
                    Switch(
                        checked = thinking && selected.supportsThinking,
                        onCheckedChange = onThinkingChange,
                        enabled = selected.supportsThinking,
                    )
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_models)) },
                leadingContent = { Icon(Icons.Rounded.Tune, null) },
                modifier = Modifier.clickable(onClick = onOpenManager),
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun ModelRow(
    option: ModelOption,
    isSelected: Boolean,
    onSelect: (AiModel) -> Unit,
    onDownload: (AiModel) -> Unit,
    onCancelDownload: (AiModel) -> Unit,
    preferencesRepository: com.dfdx047.lsdelite.data.repository.PreferencesRepository? = null,
    deviceRamGb: Int = 12,
) {
    val model = option.model

    // Check if model is heavy (non-TOP chip + size exceeds threshold)
    val isHeavy = HardwareGuard.isSnapdragon &&
        !HardwareGuard.isEliteTier &&
        model.approxSizeBytes > ContextSize.HEAVY_THRESHOLD_BYTES

    // Reactive acknowledged state: collect from the Flow so it updates when acked
    val heavyAckedSet by remember(preferencesRepository) {
        preferencesRepository?.heavyAckedFlow ?: kotlinx.coroutines.flow.flowOf(emptySet())
    }.collectAsState(initial = emptySet())
    val hasBeenAcknowledged = model.id in heavyAckedSet

    var showHeavyWarning by remember { mutableStateOf(false) }

    val wrappedOnSelect: (AiModel) -> Unit = { selectedModel ->
        if (isHeavy && !hasBeenAcknowledged) {
            showHeavyWarning = true
        } else {
            onSelect(selectedModel)
        }
    }

    ListItem(
        headlineContent = { Text(model.shortName) },
        supportingContent = {
            Column {
                Text("${model.tagline} · ${modelStatusText(option.status, model)}")
                if (model.channel == ModelChannel.LATEST) {
                    Text(
                        stringResource(R.string.model_channel_latest),
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (option.recommended) {
                    Text(
                        stringResource(R.string.model_recommended),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                // Combined warning: show ONE line when ramWarning is present, even if also heavy.
                // Only show the heavy badge when there's no ramWarning already displayed.
                if (option.ramWarning) {
                    Text(
                        stringResource(R.string.model_ram_warning, model.recommendedRamGb, deviceRamGb),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (isHeavy) {
                    Text(
                        stringResource(R.string.heavy_model_badge),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        },
        leadingContent = { RadioButton(selected = isSelected, onClick = { wrappedOnSelect(model) }) },
        trailingContent = { ModelStatusAction(option.status, { onDownload(model) }, { onCancelDownload(model) }) },
        modifier = Modifier.clickable { wrappedOnSelect(model) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    )

    // Heavy model warning dialog
    if (showHeavyWarning && isHeavy && !hasBeenAcknowledged) {
        val coroutineScope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { showHeavyWarning = false },
            icon = {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text(stringResource(R.string.heavy_model_title)) },
            text = {
                Text(stringResource(R.string.heavy_model_message))
            },
            confirmButton = {
                TextButton(onClick = {
                    showHeavyWarning = false
                    coroutineScope.launch { preferencesRepository?.ackHeavyModel(model.id) }
                    onSelect(model)
                }) {
                    Text(stringResource(R.string.heavy_model_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    // Cancel: only close the dialog, keep the previous model selected
                    showHeavyWarning = false
                }) {
                    Text(stringResource(R.string.heavy_model_cancel))
                }
            },
        )
    }
}

/** Texto de status curto: "Pronto", "Baixando 42%", "4,7 GB" (não baixado)… */
@Composable
fun modelStatusText(status: ModelStatus, model: AiModel): String {
    val context = LocalContext.current
    return when (status) {
        ModelStatus.Ready -> stringResource(R.string.model_ready)
        is ModelStatus.Downloading -> stringResource(R.string.model_downloading, (status.progress * 100).toInt())
        is ModelStatus.Failed -> stringResource(R.string.model_failed_short)
        ModelStatus.NotDownloaded -> Formatter.formatShortFileSize(context, model.approxSizeBytes)
    }
}

/** Botão à direita da linha do modelo: baixar / progresso + cancelar / pronto. */
@Composable
fun ModelStatusAction(status: ModelStatus, onDownload: () -> Unit, onCancel: () -> Unit) {
    when (status) {
        ModelStatus.Ready -> Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = stringResource(R.string.model_ready),
            tint = MaterialTheme.colorScheme.primary,
        )
        is ModelStatus.Downloading -> Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { status.progress },
                modifier = Modifier.size(36.dp),
                strokeWidth = 3.dp,
            )
            IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.model_cancel), modifier = Modifier.size(18.dp))
            }
        }
        else -> IconButton(onClick = onDownload) {
            Icon(Icons.Rounded.Download, stringResource(R.string.model_download))
        }
    }
}
