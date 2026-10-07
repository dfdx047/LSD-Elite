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
import com.dfdx047.lsdelite.data.repository.ModelUpdates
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
        cpuFallbackActive = false,
    ))
    val hardware: StateFlow<HardwareInfo> = _hardware.asStateFlow()

    /** Motor que realmente esta com o modelo carregado (vazio = nenhum). */
    val activeBackend: StateFlow<String> get() = container.generation.activeBackend

    fun setUserName(name: String) = viewModelScope.launch { prefsRepo.setUserName(name) }
    fun setPrimaryMode(mode: ChatMode) = viewModelScope.launch { prefsRepo.setPrimaryMode(mode) }
    fun setAmoled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAmoled(enabled) }
    fun setBackgroundGeneration(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBackgroundGeneration(enabled) }
    fun setSpeechLanguage(tag: String) = viewModelScope.launch {
        com.dfdx047.lsdelite.ui.components.SpeechLanguage.set(tag)
        prefsRepo.setSpeechLanguage(tag)
    }
    fun setLanguage(tag: String) = viewModelScope.launch {
        prefsRepo.setSelectedLanguage(tag)
        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
            androidx.core.os.LocaleListCompat.forLanguageTags(tag)
        )
    }

    fun clearCrashFlag() = viewModelScope.launch {
        CrashFallbackManager.clearPending(container.appContext)
    }
    
    fun setComputeBackend(backend: com.dfdx047.lsdelite.ai_engine.ComputeBackend) = viewModelScope.launch {
        prefsRepo.setComputeBackend(backend)
        container.llmService.release()
        container.generation.clearActiveBackend()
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

    /** Ids dos modelos baixados que tem versao nova no Hugging Face. */
    val updates: StateFlow<Set<String>> = ModelUpdates.available
    val checkingUpdates: StateFlow<Boolean> = ModelUpdates.checking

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

    /** Consulta (no maximo a cada 6 h, ou na hora com [force]) se os modelos baixados tem versao nova. */
    fun checkUpdates(force: Boolean = false) {
        viewModelScope.launch {
            ModelUpdates.load(container.appContext)
            repo.refreshGenieX()
            val ready = catalog.filter { repo.isReadyNow(it) }
            ModelUpdates.check(container.appContext, container.httpClient, ready, force)
        }
    }

    /** Troca o modelo pela versao nova: remove o antigo e baixa de novo. */
    fun update(model: AiModel) {
        viewModelScope.launch {
            runCatching { container.llmService.release() }
            if (repo.delete(model).isSuccess) repo.download(model)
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
