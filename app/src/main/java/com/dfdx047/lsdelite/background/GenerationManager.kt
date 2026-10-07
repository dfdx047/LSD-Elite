package com.dfdx047.lsdelite.background

import android.content.Context
import kotlinx.coroutines.flow.toList
import com.dfdx047.lsdelite.ai_engine.PromptTranslation
import com.dfdx047.lsdelite.ai_engine.ContentPart
import android.util.Log
import android.graphics.Bitmap
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.DiffusionEvent
import com.dfdx047.lsdelite.ai_engine.DiffusionParams
import com.dfdx047.lsdelite.ai_engine.DeviceThermal
import com.dfdx047.lsdelite.ai_engine.DiffusionService
import com.dfdx047.lsdelite.ai_engine.LlmService
import com.dfdx047.lsdelite.ai_engine.LlmTurn
import com.dfdx047.lsdelite.ai_engine.LlmUnsupportedDeviceException
import com.dfdx047.lsdelite.data.repository.ChatRepository
import com.dfdx047.lsdelite.data.repository.ImageRepository
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.Role
import com.dfdx047.lsdelite.model.splitThinking
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class ImageGenState(
    val generating: Boolean = false,
    val step: Int = 0,
    val total: Int = 0,
    val preview: Bitmap? = null,
    val error: String? = null,
    val lastSeed: Long? = null,
)

/**
 * Dono de todas as gerações (texto e imagem). Vive no escopo do app, não no da tela: sair da
 * conversa, trocar de tela ou mandar o app para segundo plano não interrompe a resposta.
 * Enquanto existe tarefa rodando (e a opção estiver ligada), mantém o [GenerationService] ativo;
 * ao terminar com o app fora da tela, avisa por notificação.
 */
class GenerationManager(
    context: Context,
    private val scope: CoroutineScope,
    private val chatRepo: ChatRepository,
    private val llm: () -> LlmService,
    private val diffusion: () -> DiffusionService,
    private val images: ImageRepository,
    private val notifier: GenerationNotifier,
) {
    private val appContext = context.applicationContext

    @Volatile var backgroundEnabled: Boolean = true
    @Volatile var appInForeground: Boolean = true

    // ---------- Texto ----------
    private val _replies = MutableStateFlow<Map<Long, String>>(emptyMap())
    /** Resposta parcial (em streaming) por conversa. */
    val replies: StateFlow<Map<Long, String>> = _replies.asStateFlow()

    private val _chatErrors = MutableStateFlow<Map<Long, String>>(emptyMap())
    val chatErrors: StateFlow<Map<Long, String>> = _chatErrors.asStateFlow()

    private val _chatPerformance = MutableStateFlow<Map<Long, String>>(emptyMap())
    val chatPerformance: StateFlow<Map<Long, String>> = _chatPerformance.asStateFlow()

    private val chatJobs = ConcurrentHashMap<Long, Job>()

    /** Velocidade (tokens/s) por chat: ao vivo durante a geracao, valor final depois. */
    private val _chatTps = MutableStateFlow<Map<Long, Float>>(emptyMap())
    val chatTps: StateFlow<Map<Long, Float>> = _chatTps.asStateFlow()

    /** Motor que realmente carregou o modelo ("GPU(OpenCL)", "CPU", "NPU"...). Vazio = nada carregado. */
    private val _activeBackend = MutableStateFlow("")
    val activeBackend: StateFlow<String> = _activeBackend.asStateFlow()
    fun clearActiveBackend() { _activeBackend.value = "" }

    /** Flag que indica dispositivo não suportado (CDSP ausente). */
    internal val _unsupportedDevice = MutableStateFlow(false)
    val unsupportedDevice: StateFlow<Boolean> = _unsupportedDevice.asStateFlow()

    fun dismissUnsupportedDevice() {
        _unsupportedDevice.value = false
    }

    /** Descarrega o modelo de texto depois de um tempo sem uso (libera ~5 GB de RAM e bateria). */
    private var idleUnloadJob: Job? = null

    // ---------- Imagem ----------
    private val _image = MutableStateFlow(ImageGenState())
    val image: StateFlow<ImageGenState> = _image.asStateFlow()
    private var imageJob: Job? = null

    // ---------- Serviço em primeiro plano ----------
    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()
    private val _ongoingText = MutableStateFlow("")
    val ongoingText: StateFlow<String> = _ongoingText.asStateFlow()

    fun taskStartedExternal(text: String) {
        _ongoingText.value = text
        _activeCount.update { it + 1 }
    }

    fun updateOngoingTextExternal(text: String) {
        _ongoingText.value = text
    }

    fun taskFinishedExternal() {
        _activeCount.update { (it - 1).coerceAtLeast(0) }
    }

    fun isGenerating(conversationId: Long): Boolean = chatJobs[conversationId]?.isActive == true

    fun startChat(
        conversationId: Long,
        title: String,
        model: AiModel,
        thinking: Boolean,
        turns: List<LlmTurn>,
        systemPrompt: String,
    ) {
        if (isGenerating(conversationId)) return
        _chatErrors.update { it - conversationId }
        _replies.update { it + (conversationId to "") }
        taskStarted(appContext.getString(R.string.notif_generating_reply))
        idleUnloadJob?.cancel()

        chatJobs[conversationId] = scope.launch {
            val answer = StringBuilder()
            var failure: String? = null
            var lastPublish = 0L
            // Quente ou em economia de bateria: menos redesenhos por segundo (medido uma vez).
            val constrained = DeviceThermal.isConstrained(appContext)
            try {
                var firstTokenTime = 0L
                var tokenCount = 0
                var backendLabel = ""
                var lastTpsUpdate = 0L
                _chatTps.update { it - conversationId }

                llm().generate(model, thinking, turns, systemPrompt, conversationId).collect { delta ->
                    if (firstTokenTime == 0L) firstTokenTime = System.currentTimeMillis()
                    tokenCount++
                    if (backendLabel.isEmpty()) {
                        // O modelo ja carregou (chegou o 1o token): agora o nome do motor e o real.
                        backendLabel = llm().engine.backendName
                        _activeBackend.value = backendLabel
                    }
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastTpsUpdate >= 500L && nowMs - firstTokenTime >= 1000L) {
                        lastTpsUpdate = nowMs
                        val liveTps = tokenCount / ((nowMs - firstTokenTime) / 1000f)
                        _chatTps.update { it + (conversationId to liveTps) }
                    }
                    answer.append(delta)
                    // Otimização: publicar a cada token re-renderiza o Markdown inteiro dezenas de
                    // vezes por segundo. Agrupa: ~12 atualizações/s com a tela aberta e quase
                    // nenhuma em segundo plano (ninguém está vendo) — menos CPU e bateria.
                    val now = System.currentTimeMillis()
                    val interval = when {
                        !appInForeground -> BACKGROUND_INTERVAL_MS
                        constrained -> CONSTRAINED_INTERVAL_MS
                        else -> UI_INTERVAL_MS
                    }
                    if (now - lastPublish >= interval) {
                        lastPublish = now
                        _replies.update { it + (conversationId to answer.toString()) }
                    }
                }
                
                if (firstTokenTime > 0) {
                    val durationSeconds = (System.currentTimeMillis() - firstTokenTime) / 1000f
                    if (durationSeconds > 0.5f) {
                        val tps = tokenCount / durationSeconds
                        val str = appContext.getString(R.string.perf_tokens_per_sec, tps, backendLabel)
                        _chatPerformance.update { it + (conversationId to str) }
                        _chatTps.update { it + (conversationId to tps) }
                    } else {
                        _chatPerformance.update { it - conversationId }
                    }
                } else {
                    _chatPerformance.update { it - conversationId }
                }
            } catch (e: CancellationException) {
                // Parado pelo usuário: guarda o que já tinha saído.
            } catch (e: LlmUnsupportedDeviceException) {
                _unsupportedDevice.value = true
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            } finally {
                withContext(NonCancellable) {
                    val text = answer.toString()
                    if (text.isNotBlank()) chatRepo.addMessage(conversationId, Role.ASSISTANT, text)
                    _replies.update { it - conversationId }
                    chatJobs.remove(conversationId)
                    val error = failure
                    if (error != null) {
                        _chatErrors.update { it + (conversationId to error) }
                    } else if (text.isNotBlank() && !appInForeground) {
                        notifier.notifyReplyReady(conversationId, title, splitThinking(text).answer)
                    }
                    scheduleIdleUnload()
                    taskFinished()
                }
            }
        }
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            // Em segundo plano libera logo; com o app aberto espera o usuário continuar a conversa.
            delay(if (appInForeground) IDLE_UNLOAD_FOREGROUND_MS else IDLE_UNLOAD_BACKGROUND_MS)
            if (chatJobs.values.none { it.isActive }) llm().release()
        }
    }

    fun stopChat(conversationId: Long) {
        runCatching { llm().stop() }
        chatJobs[conversationId]?.cancel()
    }

    fun dismissChatError(conversationId: Long) = _chatErrors.update { it - conversationId }

    fun startImage(model: AiModel, params: DiffusionParams, translateWith: AiModel? = null) {
        if (imageJob?.isActive == true) return
        _image.update { ImageGenState(generating = true, total = params.steps, lastSeed = it.lastSeed) }
        taskStarted(appContext.getString(R.string.notif_generating_image, 0, params.steps))

        imageJob = scope.launch {
            var saved = false
            try {
                val finalParams = if (translateWith != null && PromptTranslation.needsTranslation(params.prompt)) {
                    params.copy(prompt = translateToEnglish(translateWith, params.prompt))
                } else {
                    params
                }
                diffusion().generate(model, finalParams).collect { event ->
                    when (event) {
                        is DiffusionEvent.Step -> {
                            _image.update { it.copy(step = event.step, total = event.total, preview = event.preview ?: it.preview) }
                            _ongoingText.value = appContext.getString(R.string.notif_generating_image, event.step, event.total)
                        }
                        is DiffusionEvent.Done -> {
                            images.save(event.bitmap)
                            saved = true
                            _image.update { it.copy(lastSeed = event.seed) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                // Cancelado pelo usuário.
            } catch (e: Exception) {
                _image.update { it.copy(error = e.message ?: e.javaClass.simpleName) }
            } finally {
                withContext(NonCancellable) {
                    _image.update { it.copy(generating = false, preview = null, step = 0) }
                    if (saved && !appInForeground) notifier.notifyImageReady()
                    taskFinished()
                }
            }
        }
    }

    /** Traduz o prompt de imagem para ingles com um modelo de texto ja baixado; se falhar, usa o original. */
    private suspend fun translateToEnglish(model: AiModel, prompt: String): String {
        return try {
            val raw = llm().generate(
                model,
                false,
                listOf(LlmTurn(Role.USER, listOf(ContentPart.Text(prompt)))),
                PromptTranslation.SYSTEM,
                maxTokensOverride = PromptTranslation.maxTokens(prompt),
            ).toList().joinToString("")
            PromptTranslation.clean(splitThinking(raw).answer).ifBlank { prompt }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("GenerationManager", "Traducao do prompt falhou, usando o original", e)
            prompt
        } finally {
            // Libera a RAM do modelo de texto antes de carregar o gerador de imagens.
            withContext(NonCancellable) { runCatching { llm().release() } }
        }
    }

    fun cancelImage() {
        imageJob?.cancel()
    }

    fun dismissImageError() = _image.update { it.copy(error = null) }

    private fun taskStarted(text: String) {
        _ongoingText.value = text
        val count = _activeCount.updateAndGet { it + 1 }
        if (count == 1 && backgroundEnabled) GenerationService.start(appContext)
    }

    private fun taskFinished() {
        _activeCount.update { (it - 1).coerceAtLeast(0) }
    }

    private companion object {
        const val UI_INTERVAL_MS = 80L
        const val BACKGROUND_INTERVAL_MS = 2_000L
        const val CONSTRAINED_INTERVAL_MS = 250L
        const val IDLE_UNLOAD_FOREGROUND_MS = 5 * 60_000L
        const val IDLE_UNLOAD_BACKGROUND_MS = 60_000L
    }
}
