package com.dfdx047.lsdelite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dfdx047.lsdelite.ui.components.ChatStatusBar
import com.dfdx047.lsdelite.ui.components.InferenceDialog
import com.dfdx047.lsdelite.ui.components.PerformanceDialog
import com.dfdx047.lsdelite.ui.components.VoicePackProgress
import com.dfdx047.lsdelite.ui.components.estimateContextTokens
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.model.Attachment
import com.dfdx047.lsdelite.model.ChatMessage
import com.dfdx047.lsdelite.model.Role
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.ui.components.AttachmentPreview
import com.dfdx047.lsdelite.ui.components.ChatBubble
import com.dfdx047.lsdelite.ui.components.Composer
import com.dfdx047.lsdelite.ui.components.ModelPickerSheet
import com.dfdx047.lsdelite.ui.components.rememberAttachmentPickers
import com.dfdx047.lsdelite.ui.components.rememberVoiceInput
import com.dfdx047.lsdelite.ui.components.DictationErrorDialog
import com.dfdx047.lsdelite.ui.components.DictationError
import com.dfdx047.lsdelite.ui.theme.MonoStyle
import com.dfdx047.lsdelite.viewmodel.ChatUiState
import com.dfdx047.lsdelite.viewmodel.ChatViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onOpenDrawer: () -> Unit,
    onNewChat: (folderId: Long?) -> Unit,
    onOpenModels: () -> Unit,
    onActiveConversation: (Long?) -> Unit,
    onOpenLive: (conversationId: Long?, folderId: Long?) -> Unit,
) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }
    var showInference by remember { mutableStateOf(false) }
    var showPerf by remember { mutableStateOf(false) }
    var showSummary by remember { mutableStateOf(false) }
    /** Sobe a cada "Aplicar" nos Ajustes, para a barra de status reler o contexto escolhido. */
    var inferenceVersion by remember { mutableStateOf(0) }

    // Texto do campo: estado LOCAL (não passa pelo ViewModel enquanto digita — era isso que
    // fazia o cursor voltar sozinho para o meio da palavra).
    var draft by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<Attachment?>(null) }
    /** Mensagem sendo editada (o texto dela foi para a caixa; ao enviar, refaz a conversa dali). */
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    val (controller, isListening, toggleMic) = rememberVoiceInput(currentText = { draft }, onText = { draft = it })
    val pickers = rememberAttachmentPickers(onPicked = { attachment = it })

    LaunchedEffect(state.conversationId) { onActiveConversation(state.conversationId) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Lista invertida: o item 0 é a mensagem mais nova, colada no fim da tela. Assim, enquanto a
    // IA escreve, a tela acompanha sozinha; se o usuário rolar para cima, ela para de puxar.
    val atBottom by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 }
    }
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(0)
    }

    if (showSummary) {
        AlertDialog(
            onDismissRequest = { showSummary = false },
            title = { Text(stringResource(R.string.chat_summary_title)) },
            text = {
                androidx.compose.foundation.layout.Column(
                    Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    Text(
                        stringResource(R.string.chat_summary_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        state.summaryText.ifBlank { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showSummary = false }) { Text(stringResource(R.string.perf_close)) } },
        )
    }

    if (showPerf) {
        PerformanceDialog(
            conversationId = state.conversationId,
            title = state.title.ifBlank { null },
            onDismiss = { showPerf = false },
        )
    }

    if (showInference) {
        InferenceDialog(
            model = state.model,
            thinking = state.thinking && state.model.supportsThinking,
            conversationId = state.conversationId,
            onDismiss = { showInference = false },
            onApplied = { inferenceVersion++ },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Rounded.Menu, stringResource(R.string.open_menu)) }
                },
                title = {
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showPicker = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(state.model.shortName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.picker_title))
                        }
                        state.folder?.let {
                            Text(
                                it.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showInference = true }) {
                        Icon(Icons.Rounded.Tune, stringResource(R.string.inf_title))
                    }
                    IconButton(onClick = { onOpenLive(state.conversationId, state.folder?.id) }) {
                        Icon(Icons.Rounded.GraphicEq, stringResource(R.string.live_title))
                    }
                    IconButton(onClick = { onNewChat(state.folder?.id) }) { Icon(Icons.Rounded.EditNote, stringResource(R.string.action_new_chat)) }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .consumeWindowInsets(inner)
                .imePadding(),
        ) {
            val tpsMap by vm.chatTps.collectAsStateWithLifecycle()
            val activeEngine by vm.activeBackend.collectAsStateWithLifecycle()
            val cutId = state.summarizedThroughId
            val ctxMax = remember(inferenceVersion, state.model, state.thinking, state.conversationId) {
                com.dfdx047.lsdelite.ai_engine.ContextSize.forGguf(
                    state.model, state.thinking && state.model.supportsThinking, state.conversationId,
                )
            }
            val ctxUsed = estimateContextTokens(
                state.summaryChars,
                state.messages.sumOf { m -> if (cutId == null || m.id > cutId) m.content.length else 0 },
                com.dfdx047.lsdelite.viewmodel.ChatViewModel.CHARS_PER_TOKEN,
            )
            ChatStatusBar(
                used = ctxUsed,
                max = ctxMax,
                compactAt = com.dfdx047.lsdelite.ai_engine.CompactSettingsStore
                    .get(androidx.compose.ui.platform.LocalContext.current)
                    .let { if (it.enabled) (ctxMax * it.thresholdRatio).toInt() else ctxMax },
                compacting = state.compacting,
                compactMessages = state.compactMessages,
                compactBefore = state.compactBefore,
                compactAfter = state.compactAfter,
                tokensPerSecond = tpsMap[state.conversationId],
                engine = activeEngine,
                modifier = Modifier
                    .clickable { showPerf = true }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.messages.isEmpty()) {
                    EmptyChat(state)
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val reversed = state.messages.asReversed()
                        val compactedId = state.summarizedThroughId
                        itemsIndexed(reversed, key = { _, msg -> msg.id }) { index, msg ->
                            val canEdit = msg.role == Role.USER && msg.id > 0 && !state.isGenerating
                            Column {
                                ChatBubble(
                                    msg,
                                    onEdit = if (canEdit) {
                                        {
                                            editing = msg
                                            draft = msg.content
                                        }
                                    } else {
                                        null
                                    },
                                )
                                if (index == 0 && msg.role == Role.ASSISTANT && !state.isGenerating) {
                                    state.performance[state.conversationId]?.let { perfText ->
                                        Text(
                                            text = perfText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp, start = 8.dp)
                                        )
                                    }
                                }
                            }
                            if (msg.id == compactedId) {
                                // Quantas mensagens o resumo cobre (as originais continuam visiveis aqui).
                                val coveredMsgs = state.messages.filter { it.id in 1..compactedId }
                                val coveredTokens = coveredMsgs.sumOf { it.content.length } /
                                    com.dfdx047.lsdelite.viewmodel.ChatViewModel.CHARS_PER_TOKEN
                                Column(
                                    modifier = Modifier.fillMaxWidth().clickable { showSummary = true },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    HorizontalDivider(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        stringResource(
                                            R.string.chat_compacted_info,
                                            coveredMsgs.size,
                                            com.dfdx047.lsdelite.ui.components.formatTokens(coveredTokens),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                // (Box dentro de Column: o AnimatedVisibility resolveria para o ColumnScope, por isso um if simples.)
                if (!atBottom && state.messages.isNotEmpty()) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.scroll_to_bottom))
                    }
                }
            }

            Column(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.error?.let { ErrorCard(it, onDismiss = vm::dismissError) }
                state.notice?.let { NoticeCard(it, onDismiss = vm::dismissNotice) }
                if (!state.modelReady) {
                    DownloadCard(
                        modelName = state.model.shortName,
                        status = state.modelStatus,
                        onDownload = { vm.downloadModel(state.model) },
                        onCancel = { vm.cancelDownload(state.model) },
                    )
                }
                VoicePackProgress()
                val isCoder = state.mode == ChatMode.CODER
                val pending = attachment
                val editingMsg = editing
                val header: (@Composable () -> Unit)? = when {
                    editingMsg != null -> {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.editing_message),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    editing = null
                                    draft = ""
                                }) { Text(stringResource(R.string.action_cancel)) }
                            }
                        }
                    }
                    pending != null -> {
                        { AttachmentPreview(pending, onRemove = { attachment = null }) }
                    }
                    else -> null
                }
                Composer(
                    text = draft,
                    onTextChange = { draft = it },
                    placeholder = stringResource(if (isCoder) R.string.coder_hint else R.string.chat_hint),
                    onSend = {
                        if (vm.send(draft, attachment, editing?.id)) {
                            draft = ""
                            attachment = null
                            editing = null
                        }
                    },
                    sendEnabled = state.modelReady && (draft.isNotBlank() || attachment != null),
                    isGenerating = state.isGenerating,
                    onStop = vm::stop,
                    isListening = isListening,
                    onMic = toggleMic,
                    onAttachFile = pickers.pickFile,
                    textStyle = if (isCoder) {
                        MonoStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize)
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    header = header,
                )
            }
        }
    }

    if (showPicker) {
        ModelPickerSheet(
            options = state.models,
            selected = state.model,
            thinking = state.thinking,
            onSelect = { model ->
                vm.selectModel(model)
                if (state.models.firstOrNull { it.model.id == model.id }?.status == ModelStatus.Ready) showPicker = false
            },
            onDownload = vm::downloadModel,
            onCancelDownload = vm::cancelDownload,
            onThinkingChange = vm::setThinking,
            onOpenManager = {
                showPicker = false
                onOpenModels()
            },
            onDismiss = { showPicker = false },
        )
    }

    controller.dictationError?.let { error ->
        DictationErrorDialog(
            error = error,
            onDismiss = { controller.clearError() },
        )
    }

    if (state.unsupportedDevice) {
        AlertDialog(
            onDismissRequest = { vm.dismissUnsupportedDevice() },
            confirmButton = {
                TextButton(onClick = vm::dismissUnsupportedDevice) {
                    Text(stringResource(R.string.action_close))
                }
            },
            title = { Text(stringResource(R.string.llm_unsupported_device_title)) },
            text = { Text(stringResource(R.string.llm_unsupported_device_message)) },
        )
    }

    var crashDismissed by rememberSaveable { mutableStateOf(false) }
    val dismissCrash = { crashDismissed = true; vm.clearCrashFlag() }
    val pending = state.crashPendingBackend.takeIf { !crashDismissed }
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { dismissCrash() },
            title = { Text(stringResource(R.string.cpu_fallback_dialog_title)) },
            text = { Text(stringResource(R.string.cpu_fallback_dialog_text, pending)) },
            confirmButton = {
                TextButton(onClick = { crashDismissed = true; vm.setCpuBackend() }) {
                    Text(stringResource(R.string.cpu_fallback_dialog_use_cpu))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        dismissCrash()
                        onOpenModels()
                    }) {
                        Text(stringResource(R.string.cpu_fallback_dialog_change_model))
                    }
                    TextButton(onClick = { dismissCrash() }) {
                        Text(stringResource(R.string.cpu_fallback_dialog_retry))
                    }
                }
            }
        )
    }
}

@Composable
private fun EmptyChat(state: ChatUiState) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val greeting = if (state.userName.isBlank()) {
            stringResource(R.string.greeting_anonymous)
        } else {
            stringResource(R.string.greeting_name, state.userName)
        }
        Text(
            greeting,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(if (state.mode == ChatMode.CODER) R.string.coder_empty_body else R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        state.untestedChip?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (state.isSimulated) {
            Text(
                stringResource(R.string.engine_simulated_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else if (!state.hardwareSupported) {
            Text(
                stringResource(R.string.hw_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
fun ErrorCard(message: String, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.error_generic, message),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, stringResource(R.string.action_close), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/** Aviso que não bloqueia nada (pouca RAM, aparelho quente…). */
@Composable
fun NoticeCard(message: String, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, stringResource(R.string.action_close), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}

/** Aviso acima da caixa de mensagem quando o modelo escolhido ainda não foi baixado. */
@Composable
fun DownloadCard(modelName: String, status: ModelStatus, onDownload: () -> Unit, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                is ModelStatus.Downloading -> {
                    Text(
                        stringResource(R.string.model_downloading_named, modelName, (status.progress * 100).toInt()),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.model_cancel)) }
                    }
                }
                is ModelStatus.Failed -> {
                    Text(stringResource(R.string.model_error, status.message), color = MaterialTheme.colorScheme.onSecondaryContainer)
                    FilledTonalButton(onClick = onDownload) { Text(stringResource(R.string.model_retry)) }
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.model_not_downloaded, modelName),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = onDownload) { Text(stringResource(R.string.model_download)) }
                }
            }
        }
    }
}
