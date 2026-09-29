package com.dfdx047.lsdelite.viewmodel

import android.util.Log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dfdx047.lsdelite.ai_engine.CrashFallbackManager
import com.dfdx047.lsdelite.ai_engine.EngineFactory
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.data.repository.AppPreferences
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HardwareInfo(
    val socName: String,
    val supported: Boolean,
    val llmBackend: String,
    val diffusionBackend: String,
    val tested: Boolean,
    val recommendedModel: String,
    val imagesSupported: Boolean,
    val ramGb: Int,
    /** Se o último load() crashou e forçou CPU. */
    val cpuFallbackActive: Boolean = false,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val prefsRepo = container.preferences

    val preferences: StateFlow<AppPreferences> =
        prefsRepo.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppPreferences())

    private val _hardware = MutableStateFlow(HardwareInfo(
        socName = HardwareGuard.friendlyName,
        supported = HardwareGuard.isSnapdragon,
        llmBackend = container.llmService.engine.backendName,
        diffusionBackend = container.diffusionService.engine.backendName,
        tested = HardwareGuard.chip.tested,
        recommendedModel = ModelCatalog.byId(HardwareGuard.recommendedTextModelId(container.deviceRamGb))?.shortName.orEmpty(),
        imagesSupported = HardwareGuard.chip.imagesSupported,
        ramGb = container.deviceRamGb,
        cpuFallbackActive = EngineFactory.isCpuFallbackEnabled(),
    ))
    val hardware: StateFlow<HardwareInfo> = _hardware.asStateFlow()

    fun setUserName(name: String) = viewModelScope.launch { prefsRepo.setUserName(name) }
    fun setPrimaryMode(mode: ChatMode) = viewModelScope.launch { prefsRepo.setPrimaryMode(mode) }
    fun setAmoled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAmoled(enabled) }
    fun setBackgroundGeneration(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBackgroundGeneration(enabled) }
    fun setLanguage(tag: String) = viewModelScope.launch {
        prefsRepo.setSelectedLanguage(tag)
        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
            androidx.core.os.LocaleListCompat.forLanguageTags(tag)
        )
    }

    /** Desativa o fallback CPU (usuário quer tentar novamente com GPU/NPU). */
    fun clearCpuFallback() = viewModelScope.launch {
        // 1) Cancel any running generation before rebuilding
        container.generation.stopChat(0L)

        // 2) Clear the crash pending flag
        CrashFallbackManager.clearPending(container.appContext)

        // 3) Clear DataStore forced_cpu_backend
        prefsRepo.setForcedCpuBackend(false)

        // 4) Disable EngineFactory CPU fallback
        EngineFactory.setCpuFallbackEnabled(false)

        // 5) Rebuild the LlmService so a new real engine is created
        container.rebuildLlmService()

        // 6) Refresh hardware state
        _hardware.value = _hardware.value.copy(
            cpuFallbackActive = false,
            llmBackend = container.llmService.engine.backendName,
        )
    }

    private val _hardwareRefresh = MutableStateFlow(Unit)

    companion object {
        val Factory = viewModelFactory {
            initializer { SettingsViewModel(appContainer()) }
        }
    }
}

/** Gerenciador de modelos: vários downloads ao mesmo tempo, cada um com seu progresso. */
class ModelsViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.modelRepository

    val catalog: List<AiModel> = ModelCatalog.all
    val status: StateFlow<Map<String, ModelStatus>> = repo.status

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    init {
        viewModelScope.launch { repo.refreshGenieX() }
        viewModelScope.launch {
            repo.status
                .map { map -> map.mapValues { (_, s) -> s::class } }
                .distinctUntilChanged()
                .collect { refreshStorage() }
        }
    }

    fun download(model: AiModel) = repo.download(model)
    fun cancel(model: AiModel) { repo.cancel(model).onFailure { Log.w("SettingsViewModel", "Cancel failed", it) } }
    fun delete(model: AiModel) = viewModelScope.launch {
        if (model.kind == ModelKind.DIFFUSION) {
            container.diffusionService.release()
        }
        repo.delete(model)
    }

    private fun refreshStorage() {
        viewModelScope.launch {
            _storageBytes.value = withContext(Dispatchers.IO) { repo.storageUsedBytes() }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { ModelsViewModel(appContainer()) }
        }
    }
}
