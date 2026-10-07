package com.dfdx047.lsdelite.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.ContextSize
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelKind
import com.dfdx047.lsdelite.ui.components.ConfirmDialog
import com.dfdx047.lsdelite.viewmodel.ModelsViewModel

/** Gerenciador de modelos: dá para baixar vários ao mesmo tempo, cada um com seu progresso. */
@Composable
fun ModelsScreen(onBack: () -> Unit) {
    val vm: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory)
    val statuses by vm.status.collectAsStateWithLifecycle()
    val storage by vm.storageBytes.collectAsStateWithLifecycle()
    val updates by vm.updates.collectAsStateWithLifecycle()
    val checking by vm.checkingUpdates.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.checkUpdates() }
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf<AiModel?>(null) }
    var confirmHeavyDownload by remember { mutableStateOf<AiModel?>(null) }
    var confirmUpdate by remember { mutableStateOf<AiModel?>(null) }

    SubScreen(stringResource(R.string.models_title), onBack) {
        item {
            Text(
                stringResource(R.string.models_storage, Formatter.formatShortFileSize(context, storage)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        item {
            androidx.compose.material3.TextButton(
                onClick = { vm.checkUpdates(force = true) },
                enabled = !checking,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Text(stringResource(if (checking) R.string.models_checking_updates else R.string.models_check_updates))
            }
        }
        listOf(
            R.string.picker_section_chat to ModelKind.LLM_CHAT,
            R.string.picker_section_code to ModelKind.LLM_CODER,
            R.string.images_title to ModelKind.DIFFUSION,
        ).forEach { (title, kind) ->
            section(title)
            vm.catalog.filter { it.kind == kind }.forEach { model ->
                item(key = model.id) {
                    val isHeavy = HardwareGuard.isSnapdragon &&
                        !HardwareGuard.isEliteTier &&
                        model.approxSizeBytes > ContextSize.HEAVY_THRESHOLD_BYTES
                    ModelCard(
                        model = model,
                        status = statuses[model.id] ?: ModelStatus.NotDownloaded,
                        isHeavy = isHeavy,
                        onDownload = {
                            if (isHeavy) {
                                confirmHeavyDownload = model
                            } else {
                                vm.download(model)
                            }
                        },
                        onCancel = { vm.cancel(model) },
                        onDelete = { confirmDelete = model },
                        updateAvailable = model.id in updates,
                        onUpdate = { confirmUpdate = model },
                    )
                }
            }
        }
    }

    confirmUpdate?.let { model ->
        ConfirmDialog(
            title = stringResource(R.string.model_update_title, model.shortName),
            body = stringResource(R.string.model_update_body),
            confirmLabel = stringResource(R.string.model_update),
            onConfirm = {
                vm.update(model)
                confirmUpdate = null
            },
            onDismiss = { confirmUpdate = null },
        )
    }

    confirmDelete?.let { model ->
        ConfirmDialog(
            title = stringResource(R.string.model_delete_title, model.shortName),
            body = stringResource(R.string.model_delete_body),
            confirmLabel = stringResource(R.string.model_delete),
            onConfirm = {
                vm.delete(model)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }

    // Heavy model download confirmation dialog
    confirmHeavyDownload?.let { model ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmHeavyDownload = null },
            title = { Text(stringResource(R.string.heavy_model_title)) },
            text = { Text(stringResource(R.string.heavy_model_message)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    vm.download(model)
                    confirmHeavyDownload = null
                }) {
                    Text(stringResource(R.string.heavy_model_continue))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmHeavyDownload = null }) {
                    Text(stringResource(R.string.heavy_model_cancel))
                }
            },
        )
    }
}

@Composable
private fun ModelCard(
    model: AiModel,
    status: ModelStatus,
    isHeavy: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    updateAvailable: Boolean,
    onUpdate: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(model.shortName, style = MaterialTheme.typography.titleMedium)
            val sizeStr = Formatter.formatShortFileSize(context, model.approxSizeBytes)
            val taglineWithSize = model.tagline + " · " + sizeStr
            Text(
                taglineWithSize,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isHeavy) {
                Text(
                    stringResource(R.string.heavy_model_badge),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            when (status) {
                is ModelStatus.Downloading -> {
                    LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pct = (status.progress * 100).toInt()
                        val downloadedStr = Formatter.formatShortFileSize(context, status.downloadedBytes)
                        val totalStr = Formatter.formatShortFileSize(context, status.totalBytes)
                        val progressText = stringResource(R.string.model_downloading, pct) + " · " + downloadedStr + " / " + totalStr
                        Text(
                            progressText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.model_cancel)) }
                    }
                }
                ModelStatus.Ready -> {
                    if (updateAvailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.model_update_available),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(onClick = onUpdate) { Text(stringResource(R.string.model_update)) }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.model_ready),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.model_delete)) }
                    }
                }
                is ModelStatus.Failed -> {
                    Text(stringResource(R.string.model_error, status.message), color = MaterialTheme.colorScheme.error)
                    FilledTonalButton(onClick = onDownload) { Text(stringResource(R.string.model_retry)) }
                }
                ModelStatus.NotDownloaded -> FilledTonalButton(onClick = onDownload) {
                    Text(stringResource(R.string.model_download))
                }
            }
        }
    }
}
