package com.dfdx047.lsdelite.di

import android.content.Context
import androidx.room.Room
import com.dfdx047.lsdelite.ai_engine.DeviceMemory
import com.dfdx047.lsdelite.ai_engine.DiffusionService
import com.dfdx047.lsdelite.ai_engine.EngineFactory
import com.dfdx047.lsdelite.ai_engine.LlmService
import com.dfdx047.lsdelite.ai_engine.MultimodalContextBuilder
import com.dfdx047.lsdelite.background.GenerationManager
import com.dfdx047.lsdelite.background.GenerationNotifier
import com.dfdx047.lsdelite.data.local.AppDatabase
import com.dfdx047.lsdelite.data.repository.ChatRepository
import com.dfdx047.lsdelite.data.repository.ImageRepository
import com.dfdx047.lsdelite.data.repository.IModelRepository
import com.dfdx047.lsdelite.di.ModelRepositoryFactory
import com.dfdx047.lsdelite.data.repository.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Injeção de dependências manual (sem Hilt para manter o build enxuto). */
class AppContainer(context: Context, pendingCrashBackend: String? = null) {
    @Volatile var pendingCrashBackend: String? = pendingCrashBackend
    val appContext: Context = context.applicationContext

    /** Escopo que sobrevive às telas: downloads e gerações continuam ao trocar de tela. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val database = Room.databaseBuilder(appContext, AppDatabase::class.java, "lsd_elite.db")
        .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
        .build()

    val chatRepository = ChatRepository(database.chatDao())
    val modelRepository: IModelRepository = ModelRepositoryFactory.create(appContext, appScope, httpClient)
    val imageRepository = ImageRepository(appContext)
    val preferences = PreferencesRepository(appContext)
    val multimodal = MultimodalContextBuilder(appContext)
    val notifier = GenerationNotifier(appContext)

    /** RAM total do aparelho em GB (para os avisos de "pode travar" nos modelos grandes). */
    val deviceRamGb: Int = DeviceMemory.totalGb(appContext)

    @Volatile private var _llmService: LlmService? = null
    val llmService: LlmService get() = _llmService ?: synchronized(this) { _llmService ?: LlmService(appContext, EngineFactory.createLlm(appContext), modelRepository).also { _llmService = it } }

    @Volatile private var _diffusionService: DiffusionService? = null
    val diffusionService: DiffusionService get() = _diffusionService ?: synchronized(this) { _diffusionService ?: DiffusionService(EngineFactory.createDiffusion(appContext), modelRepository).also { _diffusionService = it } }

    suspend fun rebuildLlmService() {
        val old: LlmService? = synchronized(this) { _llmService }
        if (old != null) {
            try { old.release() } catch (_: Exception) { }
        }
        synchronized(this) { _llmService = null }
    }

    suspend fun rebuildDiffusionService() {
        val old: DiffusionService? = synchronized(this) { _diffusionService }
        if (old != null) {
            try { old.release() } catch (_: Exception) { }
        }
        synchronized(this) { _diffusionService = null }
    }

    val generation = GenerationManager(
        context = appContext,
        scope = appScope,
        chatRepo = chatRepository,
        llm = { llmService },
        diffusion = { diffusionService },
        images = imageRepository,
        notifier = notifier,
    )

    init {
        appScope.launch {
            preferences.preferences.collect { generation.backgroundEnabled = it.backgroundGeneration }
        }
        appScope.launch {
            var isDownloading = false
            var lastUpdate = 0L
            val strBase = appContext.getString(com.dfdx047.lsdelite.R.string.notif_downloading_model)
            modelRepository.status.collect { statuses ->
                val downloads = statuses.values.filterIsInstance<com.dfdx047.lsdelite.data.repository.ModelStatus.Downloading>()
                val active = downloads.isNotEmpty()
                
                if (active && !isDownloading) {
                    isDownloading = true
                    generation.taskStartedExternal(strBase)
                } else if (!active && isDownloading) {
                    isDownloading = false
                    generation.taskFinishedExternal()
                }

                if (active) {
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 2000L) {
                        lastUpdate = now
                        val first = downloads.first()
                        generation.updateOngoingTextExternal("$strBase (${(first.progress * 100).toInt()}%)")
                    }
                }
            }
        }
    }
}
