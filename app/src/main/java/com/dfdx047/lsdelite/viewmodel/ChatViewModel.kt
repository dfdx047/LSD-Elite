package com.dfdx047.lsdelite.viewmodel

import android.util.Log

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dfdx047.lsdelite.ai_engine.ContentPart
import com.dfdx047.lsdelite.ai_engine.ContextSize
import com.dfdx047.lsdelite.ai_engine.DeviceMemory
import com.dfdx047.lsdelite.ai_engine.DeviceThermal
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.LlmTurn
import com.dfdx047.lsdelite.ai_engine.LlmUnsupportedDeviceException
import com.dfdx047.lsdelite.ai_engine.SimulatedLlmEngine
import com.dfdx047.lsdelite.data.repository.AppPreferences
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Attachment
import com.dfdx047.lsdelite.model.ChatMessage
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.model.Folder
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelKind
import com.dfdx047.lsdelite.model.Role
import com.dfdx047.lsdelite.model.splitThinking
import com.dfdx047.lsdelite.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

/** Um modelo no seletor do topo, com o status de download. */
data class ModelOption(
    val model: AiModel,
    val status: ModelStatus,
    val deviceRamGb: Int = 0,
    /** Indicado para o chip + RAM deste aparelho (ver HardwareGuard). */
    val recommended: Boolean = false,
) {
    /** true quando o aparelho tem menos RAM que o recomendado para o modelo. */
    val ramWarning: Boolean get() = deviceRamGb in 1 until model.recommendedRamGb
}

/** Andamento/resultado da compactacao de uma conversa (tokens estimados; after = -1 enquanto trabalha). */
private data class CompactInfo(val convId: Long, val messages: Int, val before: Int, val after: Int)

data class ChatUiState(
    val conversationId: Long? = null,
    val title: String = "",
    val folder: Folder? = null,
    val messages: List<ChatMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val model: AiModel = ModelCatalog.textModels.first(),
    val modelStatus: ModelStatus = ModelStatus.NotDownloaded,
    val models: List<ModelOption> = emptyList(),
    val thinking: Boolean = false,
    val isSimulated: Boolean = false,
    val hardwareSupported: Boolean = true,
    val unsupportedDevice: Boolean = false,
    val userName: String = "",
    val error: String? = null,
    /** Aviso não bloqueante (memória, temperatura…). */
    val notice: String? = null,
    /** Chip ainda não validado (aviso fixo na tela vazia). */
    val untestedChip: String? = null,
    val liveVoiceMale: Boolean = false,
    val compacting: Boolean = false,
    val summarizedThroughId: Long? = null,
    val summaryChars: Int = 0,
    /** Texto do resumo (as mensagens originais continuam na conversa; so o modelo usa o resumo). */
    val summaryText: String = "",
    /** Compactacao em andamento / ultima feita nesta conversa (tokens: estimativa). -1 = ainda trabalhando. */
    val compactMessages: Int = 0,
    val compactBefore: Int = 0,
    val compactAfter: Int = -1,
    val crashPendingBackend: String? = null,
    val performance: Map<Long, String> = emptyMap(),
) {
    val mode: ChatMode get() = model.chatMode
    val modelReady: Boolean get() = modelStatus == ModelStatus.Ready
}

val AiModel.chatMode: ChatMode get() = if (kind == ModelKind.LLM_CODER) ChatMode.CODER else ChatMode.GENERAL

/**
 * Uma conversa = uma sessão, com histórico próprio salvo no Room. A geração em si roda no
 * [com.dfdx047.lsdelite.background.GenerationManager] (escopo do app), então sair da tela ou
 * fechar o app não corta a resposta.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val handle: SavedStateHandle,
    private val container: AppContainer,
) : ViewModel() {

    private val chat = container.chatRepository
    private val models = container.modelRepository
    private val generation = container.generation
    private val llm get() = container.llmService

    init { com.dfdx047.lsdelite.ai_engine.InferenceSettingsStore.init(container.appContext) }

    /** Pasta em que uma conversa NOVA vai ser criada (quando aberta de dentro de uma pasta). */
    private val folderIdArg: Long? = handle.get<Long>(ARG_FOLDER)?.takeIf { it >= 0 }
    private val conversationId = MutableStateFlow(handle.get<Long>(ARG_CONVERSATION)?.takeIf { it >= 0 })
    private val selectedModelId = MutableStateFlow<String?>(null)
    private val localError = MutableStateFlow<String?>(null)
    private val notice = MutableStateFlow<String?>(null)
    private val _compacting = MutableStateFlow(false)
    private val _compactInfo = MutableStateFlow<CompactInfo?>(null)

    private val recommendedIds = setOf(
        HardwareGuard.recommendedTextModelId(container.deviceRamGb),
        HardwareGuard.recommendedCoderModelId(container.deviceRamGb),
    )

    private val prefs: StateFlow<AppPreferences> =
        container.preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    /** Preferências atuais (idioma, modo de voz etc.). */
    val preferences: StateFlow<AppPreferences> = prefs

    private val conversation = conversationId.flatMapLatest { id ->
        if (id == null) flowOf(null) else chat.observeConversation(id)
    }
    private val persisted = conversationId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else chat.messages(id)
    }
    private val folder = combine(conversation, chat.folders) { conv, folders ->
        val fid = conv?.folderId ?: folderIdArg
        folders.firstOrNull { it.id == fid }
    }

    private data class ConversationData(val conv: Conversation?, val messages: List<ChatMessage>, val folder: Folder?)
    private data class Live(val replies: Map<Long, String>, val errors: Map<Long, String>, val isUnsupportedDevice: Boolean, val performance: Map<Long, String>)
    private data class Extras(val selected: String?, val error: String?, val notice: String?, val compacting: Boolean, val compact: CompactInfo?)

    val uiState: StateFlow<ChatUiState> = combine(
        combine(conversation, persisted, folder) { c, m, f -> ConversationData(c, m, f) },
        combine(generation.replies, generation.chatErrors, generation.unsupportedDevice, generation.chatPerformance) { r, e, u, p -> Live(r, e, u, p) },
        models.status,
        prefs,
        combine(selectedModelId, localError, notice, _compacting, _compactInfo) { s, e, n, c, i -> Extras(s, e, n, c, i) },
    ) { data, live, statuses, p, (selected, error, noticeText, isCompacting, compactInfo) ->
        val id = data.conv?.id
        val model = resolveModel(selected, data.conv, p, statuses)
        val reply = id?.let { live.replies[it] }
        val messages = if (reply != null) {
            data.messages + ChatMessage(id = LIVE_ID, role = Role.ASSISTANT, content = reply, isStreaming = true)
        } else {
            data.messages
        }
        val conversationError = id?.let { live.errors[it] }
        ChatUiState(
            conversationId = id,
            title = data.conv?.title.orEmpty(),
            folder = data.folder,
            messages = messages,
            isGenerating = reply != null,
            model = model,
            modelStatus = statuses[model.id] ?: ModelStatus.NotDownloaded,
            models = ModelCatalog.textModels.map {
                ModelOption(it, statuses[it.id] ?: ModelStatus.NotDownloaded, container.deviceRamGb, it.id in recommendedIds)
            },
            untestedChip = HardwareGuard.untestedWarning,
            notice = if (noticeText != null) noticeText.ifBlank { null } else (if (!HardwareGuard.cdspAvailable && !live.isUnsupportedDevice && !com.dfdx047.lsdelite.ai_engine.NoticeFlags.cdspDismissed(container.appContext)) container.appContext.getString(R.string.hw_cdsp_missing) else null),
            liveVoiceMale = p.liveVoiceMale,
            thinking = p.thinking,
            isSimulated = com.dfdx047.lsdelite.BuildConfig.DEBUG && llm.engine is com.dfdx047.lsdelite.ai_engine.SimulatedLlmEngine,
            hardwareSupported = HardwareGuard.isSnapdragon && !live.isUnsupportedDevice,
            unsupportedDevice = live.isUnsupportedDevice,
            userName = p.userName,
            error = conversationError,
            compacting = isCompacting,
            summarizedThroughId = data.conv?.summarizedThroughMessageId,
            summaryChars = data.conv?.summary?.length ?: 0,
            summaryText = data.conv?.summary.orEmpty(),
            compactMessages = compactInfo?.takeIf { it.convId == id }?.messages ?: 0,
            compactBefore = compactInfo?.takeIf { it.convId == id }?.before ?: 0,
            compactAfter = compactInfo?.takeIf { it.convId == id }?.after ?: -1,
            crashPendingBackend = container.pendingCrashBackend,
            performance = live.performance,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    init {
        conversationId.value?.let { container.notifier.cancelReply(it) }
    }

    private fun resolveModel(
        selected: String?,
        conv: Conversation?,
        p: AppPreferences,
        statuses: Map<String, ModelStatus>,
    ): AiModel {
        val explicit = (selected ?: conv?.modelId)?.let { ModelCatalog.byId(it) }
        if (explicit != null) return explicit
        val kind = if (p.primaryMode == ChatMode.CODER) ModelKind.LLM_CODER else ModelKind.LLM_CHAT
        val last = (if (kind == ModelKind.LLM_CODER) p.lastCoderModelId else p.lastChatModelId)?.let { ModelCatalog.byId(it) }
        if (last != null) return last
        val ofKind = ModelCatalog.ofKind(kind)
        return ofKind.firstOrNull { statuses[it.id] == ModelStatus.Ready } ?: ofKind.first()
    }

    fun selectModel(model: AiModel) {
        selectedModelId.value = model.id
        viewModelScope.launch {
            container.preferences.setLastModel(model.chatMode, model.id)
            conversationId.value?.let { chat.setConversationModel(it, model.id, model.chatMode) }
        }
    }

    fun setThinking(enabled: Boolean) = viewModelScope.launch { container.preferences.setThinking(enabled) }

    fun setLiveVoiceMale(male: Boolean) = viewModelScope.launch { container.preferences.setLiveVoiceMale(male) }

    fun downloadModel(model: AiModel) = models.download(model)

    fun cancelDownload(model: AiModel) { models.cancel(model).onFailure { Log.w("ChatViewModel", "Cancel failed", it) } }

    fun dismissError() {
        localError.value = null
        conversationId.value?.let { generation.dismissChatError(it) }
    }

    fun dismissNotice() {
        // "" = dispensado nesta sessao. Se era o aviso fixo de "sem NPU" (nenhum outro aviso ativo),
        // lembra para sempre: ele so aparece na primeira vez.
        if (notice.value == null) com.dfdx047.lsdelite.ai_engine.NoticeFlags.setCdspDismissed(container.appContext)
        notice.value = ""
    }

    fun dismissUnsupportedDevice() {
        generation.dismissUnsupportedDevice()
    }

    fun stop() {
        conversationId.value?.let { generation.stopChat(it) }
    }

    /**
     * Envia a mensagem. O texto do campo fica na tela (não passa por aqui enquanto digita).
     * Com [editingMessageId], a mensagem editada e tudo depois dela são apagados antes — a
     * conversa é refeita a partir dali.
     */
    fun send(text: String, attachment: Attachment?, editingMessageId: Long? = null, overrideThinking: Boolean? = null): Boolean {
        val state = uiState.value
        val clean = text.trim()
        if (state.isGenerating || state.compacting || (clean.isEmpty() && attachment == null)) return false
        val model = state.model
        if (!state.modelReady) {
            localError.value = "Baixe o ${model.shortName} para conversar (toque no nome do modelo lá em cima)."
            return false
        }

        viewModelScope.launch {
            val p = container.preferences.preferences.first()
            val mode = model.chatMode
            val convId = conversationId.value ?: chat.createConversation(
                mode = mode,
                firstPrompt = clean.ifBlank { attachment?.name.orEmpty() },
                folderId = folderIdArg,
                modelId = model.id,
            ).also {
                conversationId.value = it
                handle[ARG_CONVERSATION] = it
            }
            if (editingMessageId != null && editingMessageId > 0) chat.deleteMessagesFrom(convId, editingMessageId)
            chat.addMessage(convId, Role.USER, clean, attachment)

            val conv = chat.conversation(convId)
            val folder = conv?.folderId?.let { chat.folder(it) }
            val thinking = overrideThinking ?: (p.thinking && model.supportsThinking)
            if (!llm.isLoaded(model, thinking, convId) && llm.engine.requiresWeights) {
                notice.value = DeviceMemory.lowMemoryWarning(container.appContext, model)
                    ?: DeviceThermal.warning(container.appContext)
            }
            _compactInfo.value = null
            maybeCompact(convId, model, thinking)
            val turns = buildTurns(convId, clean, attachment, model, thinking)
            generation.startChat(
                conversationId = convId,
                title = conv?.title ?: clean.take(60),
                model = model,
                thinking = thinking,
                turns = turns,
                systemPrompt = systemPrompt(mode, p.userName, folder, model, thinking),
            )
        }
        return true
    }

    /** O que de fato vai pro modelo desta mensagem (sem o raciocínio do Qwen3 nas respostas). */
    private fun promptText(msg: ChatMessage): String =
        if (msg.role == Role.ASSISTANT) splitThinking(msg.content).answer else msg.content

    /** Histórico recente como texto (sem o raciocínio do Qwen3) + a mensagem atual com o anexo. */
    private suspend fun buildTurns(convId: Long, text: String, attachment: Attachment?, model: AiModel, thinking: Boolean): List<LlmTurn> {
        val conv = chat.conversation(convId)
        val fullHistory = chat.history(convId).dropLast(1)
        val afterSummary = conv?.summarizedThroughMessageId?.let { throughId ->
            fullHistory.filter { it.id > throughId }
        } ?: fullHistory

        // Orçamento por tamanho: pega as mais recentes até encher HISTORY_BUDGET_RATIO do contexto.
        val ctxChars = ContextSize.forGguf(model, thinking, convId) * CHARS_PER_TOKEN
        // O resumo nunca ocupa mais que 30% do contexto (com contexto pequeno ele estourava o limite).
        val summaryForPrompt = conv?.summary?.takeIf { it.isNotBlank() }?.take((ctxChars * 0.3).toInt())
        val budgetChars = (ctxChars * HISTORY_BUDGET_RATIO).toInt() - (summaryForPrompt?.length ?: 0)
        var used = 0
        val recent = ArrayList<Pair<ChatMessage, String>>()
        for (msg in afterSummary.asReversed()) {
            if (recent.size >= MAX_HISTORY) break
            var body = promptText(msg)
            if (recent.isNotEmpty() && used + body.length > budgetChars) break
            // A mais recente entra sempre, mas cortada para caber (fica o final, que e o que importa).
            if (recent.isEmpty() && body.length > budgetChars) body = body.takeLast(budgetChars.coerceAtLeast(300))
            used += body.length
            recent.add(msg to body)
        }
        val history = recent.asReversed()

        val past = buildList {
            summaryForPrompt?.let {
                add(LlmTurn(Role.SYSTEM, listOf(ContentPart.Text("Resumo da conversa até aqui (mensagens mais antigas):\n" + it))))
            }
            history.forEach { (msg, body) ->
                val note = msg.attachment?.let { "[anexo anterior: " + it.name + "]\n" }.orEmpty()
                add(LlmTurn(msg.role, listOf(ContentPart.Text(note + body))))
            }
        }
        val current = LlmTurn(Role.USER, container.multimodal.build(text, attachment, model.supportsVision))
        return past + current
    }

    private suspend fun maybeCompact(convId: Long, model: AiModel, thinking: Boolean) {
        if (!llm.engine.requiresWeights) return
        val cfg = com.dfdx047.lsdelite.ai_engine.CompactSettingsStore.get(container.appContext)
        if (!cfg.enabled) return
        val conv = chat.conversation(convId) ?: return
        val fullHistory = chat.history(convId)
        val pending = conv.summarizedThroughMessageId?.let { throughId ->
            fullHistory.filter { it.id > throughId }
        } ?: fullHistory
        if (pending.size <= COMPACT_MIN_KEEP) return

        val ctxLimit = ContextSize.forGguf(model, thinking, convId)
        val estimatedTokens = ((conv.summary?.length ?: 0) + pending.sumOf { promptText(it).length }) / CHARS_PER_TOKEN
        val threshold = (ctxLimit * cfg.thresholdRatio).toInt()
        Log.d(TAG, "check: pending=${pending.size} estTokens=$estimatedTokens threshold=$threshold ctx=$ctxLimit thinking=$thinking")
        if (estimatedTokens < threshold) return

        // Mantém as mais recentes sem resumir: até COMPACT_KEEP_RECENT, mas limitado por tamanho (mínimo COMPACT_MIN_KEEP).
        val keepBudgetChars = (ctxLimit * CHARS_PER_TOKEN * KEEP_RECENT_RATIO).toInt()
        var keepCount = 0
        var keptChars = 0
        for (msg in pending.asReversed()) {
            val len = promptText(msg).length
            if (keepCount >= COMPACT_MIN_KEEP && (keepCount >= cfg.keepRecent || keptChars + len > keepBudgetChars)) break
            keptChars += len
            keepCount++
        }
        val toSummarize = pending.dropLast(keepCount)
        if (toSummarize.isEmpty()) return

        // A transcrição também tem que caber no contexto: corta cada mensagem e para quando enche o orçamento.
        val inputBudget = (ctxLimit * CHARS_PER_TOKEN * SUMMARY_INPUT_RATIO).toInt() - (conv.summary?.length ?: 0)
        val included = ArrayList<ChatMessage>()
        val transcript = buildString {
            conv.summary?.takeIf { it.isNotBlank() }?.let { append("Resumo anterior:\n" + it + "\n\n") }
            var used = 0
            for (msg in toSummarize) {
                val who = if (msg.role == Role.USER) "Usuário" else "Assistente"
                val line = who + ": " + promptText(msg).take(SUMMARY_MSG_MAX_CHARS) + "\n"
                if (included.isNotEmpty() && used + line.length > inputBudget) break
                append(line)
                used += line.length
                included.add(msg)
            }
        }
        if (included.isEmpty()) return

        val summaryPrompt = "Resuma a conversa abaixo em português, de forma objetiva e compacta (no máximo ${cfg.summaryWords} palavras), " +
            "mantendo fatos, decisões, preferências e qualquer contexto que ainda seja relevante para continuar a " +
            "conversa. Não invente informação que não está no texto. Responda só com o resumo, sem introdução " +
            "nem comentários." + (if (model.supportsThinking) "\n/no_think" else "")

        // Estimativas para a barra de status: contexto antes e depois (resumo + o que fica sem resumir).
        val remainingChars = pending.sumOf { promptText(it).length } - included.sumOf { promptText(it).length }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        _compactInfo.value = CompactInfo(convId, included.size, estimatedTokens, -1)
        _compacting.value = true
        val summaryText = try {
            // Passa pelo LlmService: carrega o modelo se preciso e usa o mutex.
            val raw = llm.generate(
                model,
                thinking,
                listOf(LlmTurn(Role.USER, listOf(ContentPart.Text(transcript)))),
                summaryPrompt,
                conversationId = convId,
                maxTokensOverride = cfg.summaryMaxTokens,
            ).toList().joinToString("")
            splitThinking(raw).answer.trim().take(cfg.summaryMaxChars)
        } catch (e: LlmUnsupportedDeviceException) {
            Log.w(TAG, "Dispositivo não suporta LLM local", e)
            generation._unsupportedDevice.value = true
            null
        } catch (e: CancellationException) {
            llm.stop()
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "summary generation failed", e)
            null
        } finally {
            _compacting.value = false
        }

        if (summaryText.isNullOrBlank()) {
            Log.w(TAG, "summary empty, skipping")
            _compactInfo.value = null
            return
        }
        chat.setSummary(convId, summaryText, included.last().id)
        _compactInfo.value = CompactInfo(convId, included.size, estimatedTokens, (summaryText.length + remainingChars) / CHARS_PER_TOKEN)
        Log.d(TAG, "compact took ${android.os.SystemClock.elapsedRealtime() - startedAt} ms")
        Log.d(TAG, "compacted: through=${included.last().id} included=${included.size} summaryChars=${summaryText.length}")
    }

    private fun systemPrompt(mode: ChatMode, userName: String, folder: Folder?, model: AiModel, thinking: Boolean) =
        buildString {
            when (mode) {
                ChatMode.GENERAL -> append(
                    "Você é o LSD Elite, um assistente de IA que roda 100% offline em um Snapdragon. " +
                        "Responda no idioma do usuário, com clareza e objetividade. Use Markdown quando ajudar.",
                )
                ChatMode.CODER -> append(
                    "${SimulatedLlmEngine.CODER_TAG} Você é o LSD Elite Coder, especialista em engenharia de software. " +
                        "Foque em código: escreva, revise e explique. Sempre coloque código em blocos Markdown " +
                        "com a linguagem indicada (ex.: ```kotlin). Seja conciso fora dos blocos de código.",
                )
            }
            if (userName.isNotBlank()) append("\nO usuário se chama $userName.")
            if (folder != null && folder.instructions.isNotBlank()) {
                append("\n\nInstruções do projeto \"${folder.name}\" (valem para toda esta conversa):\n")
                append(folder.instructions)
            }
            // Qwen3: chave suave de raciocínio (reforça o enable_thinking do carregamento).
            if (model.supportsThinking) append(if (thinking) "\n/think" else "\n/no_think")
        }

    companion object {
        const val ARG_CONVERSATION = "conversationId"
        const val ARG_FOLDER = "folderId"
        private const val LIVE_ID = -1L
        private const val MAX_HISTORY = 12
        const val COMPACT_THRESHOLD_RATIO = 0.5
        const val CHARS_PER_TOKEN = 3
        private const val TAG = "AutoCompact"
        private const val COMPACT_MIN_KEEP = 2
        private const val COMPACT_KEEP_RECENT = 6
        private const val KEEP_RECENT_RATIO = 0.25
        private const val HISTORY_BUDGET_RATIO = 0.55
        // Entrada menor e resumo curto = bem mais rapido (o resumo e incremental: ja inclui o anterior).
        private const val SUMMARY_INPUT_RATIO = 0.35
        private const val SUMMARY_MSG_MAX_CHARS = 800
        private const val SUMMARY_MAX_TOKENS = 400
        private const val SUMMARY_MAX_CHARS = 1500

        val Factory = viewModelFactory {
            initializer { ChatViewModel(createSavedStateHandle(), appContainer()) }
        }
    }

    /** Velocidade por chat e motor ativo, para a barra de status do topo. */
    val chatTps: StateFlow<Map<Long, Float>> get() = generation.chatTps
    val activeBackend: StateFlow<String> get() = generation.activeBackend

    fun clearCrashFlag() {
        container.pendingCrashBackend = null
        viewModelScope.launch {
            com.dfdx047.lsdelite.ai_engine.CrashFallbackManager.clearPending(container.appContext)
        }
    }

    fun setCpuBackend() {
        viewModelScope.launch {
            container.preferences.setComputeBackend(com.dfdx047.lsdelite.ai_engine.ComputeBackend.CPU)
            clearCrashFlag()
        }
    }
}
