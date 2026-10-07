package com.dfdx047.lsdelite.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dfdx047.lsdelite.ai_engine.DiffusionParams
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.ai_engine.SimulatedDiffusionEngine
import com.dfdx047.lsdelite.data.repository.GeneratedImage
import com.dfdx047.lsdelite.data.repository.ImageSettings
import com.dfdx047.lsdelite.data.repository.ModelStatus
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelKind
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

data class ImageUiState(
    val isGenerating: Boolean = false,
    val step: Int = 0,
    val totalSteps: Int = 0,
    val preview: Bitmap? = null,
    val images: List<GeneratedImage> = emptyList(),
    val model: AiModel = (ModelCatalog.ofKind(ModelKind.DIFFUSION).firstOrNull() ?: ModelCatalog.all.first()),
    val modelStatus: ModelStatus = ModelStatus.NotDownloaded,
    val needsModel: Boolean = false,
    val isSimulated: Boolean = false,
    val settings: ImageSettings = ImageSettings(),
    val lastSeed: Long? = null,
    val error: String? = null,
    /** O SD embarcado foi compilado para o 8 Elite (HTP v79); em outros chips pode não rodar. */
    val chipWarning: Boolean = false,
)

/** Tela de imagens. A geração roda no GenerationManager: dá para sair da tela sem cancelar. */
class ImageViewModel(private val container: AppContainer) : ViewModel() {
    private val model = (ModelCatalog.ofKind(ModelKind.DIFFUSION).firstOrNull() ?: ModelCatalog.all.first())
    private val generation = container.generation
    private val images = container.imageRepository
    private val diffusion = container.diffusionService

    val uiState: StateFlow<ImageUiState> = combine(
        generation.image,
        images.images,
        container.modelRepository.status,
        container.preferences.preferences.map { it.image },
    ) { gen, list, statuses, settings ->
        val status = statuses[model.id] ?: ModelStatus.NotDownloaded
        ImageUiState(
            isGenerating = gen.generating,
            step = gen.step,
            totalSteps = gen.total,
            preview = gen.preview,
            images = list,
            model = model,
            modelStatus = status,
            needsModel = diffusion.engine.requiresWeights && status != ModelStatus.Ready,
            isSimulated = com.dfdx047.lsdelite.BuildConfig.DEBUG && diffusion.engine is com.dfdx047.lsdelite.ai_engine.SimulatedDiffusionEngine,
            settings = settings,
            lastSeed = gen.lastSeed,
            error = gen.error,
            chipWarning = !HardwareGuard.chip.imagesSupported,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImageUiState())

    fun generate(prompt: String): Boolean {
        val state = uiState.value
        if (prompt.isBlank() || state.isGenerating || state.needsModel) return false
        val s = state.settings
        val seed = s.fixedSeed ?: Random.nextLong(0, Int.MAX_VALUE.toLong())
        // Traducao do prompt: usa o menor modelo de texto ja baixado (null = desligado ou nenhum baixado).
        val translateWith = if (s.translatePrompt) {
            ModelCatalog.textModels
                .filter { container.modelRepository.isReadyNow(it) }
                .minByOrNull { it.approxSizeBytes }
        } else {
            null
        }
        generation.startImage(
            model,
            DiffusionParams(
                prompt = prompt.trim(),
                negativePrompt = s.negativePrompt.trim(),
                steps = s.steps,
                guidanceScale = s.guidanceScale,
                seed = seed,
                // Confirmado em teste no aparelho: o bundle SD 2.1 da Qualcomm é v-prediction e o
                // grafo do VAE já aplica a escala 0.18215 internamente.
                vPrediction = true,
                vaeScaling = false,
            ),
            translateWith,
        )
        return true
    }

    fun cancel() = generation.cancelImage()

    fun updateSettings(settings: ImageSettings) = viewModelScope.launch { container.preferences.setImageSettings(settings) }

    fun downloadModel() = container.modelRepository.download(model)

    fun cancelDownload() { container.modelRepository.cancel(model).onFailure { Log.w("ImageViewModel", "Cancel failed", it) } }

    fun delete(image: GeneratedImage) = viewModelScope.launch { images.delete(image) }

    fun exportToGallery(image: GeneratedImage, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(images.exportToGallery(image))
    }

    fun dismissError() = generation.dismissImageError()

    companion object {
        val Factory = viewModelFactory {
            initializer { ImageViewModel(appContainer()) }
        }
    }
}
