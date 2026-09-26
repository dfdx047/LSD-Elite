package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.graphics.Bitmap
import android.system.Os
import com.dfdx047.lsdelite.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stable Diffusion 2.1 rodando 100% na NPU Hexagon via Qualcomm AI Engine Direct (QNN HTP).
 *
 * Ponte JNI para `liblsd_qnn_sd.so` (ver `native/`), que carrega os 3 context binaries
 * (text encoder, UNet, VAE) baixados pelo gerenciador de modelos, roda o scheduler Euler com
 * classifier-free guidance e devolve os pixels ARGB 512x512.
 *
 * As libs do runtime QNN (libQnnHtp.so, libQnnHtpV79Skel.so, libQnnHtpV79Stub.so,
 * libQnnSystem.so) vêm do SDK QAIRT e vão em `app/src/main/jniLibs/arm64-v8a/`.
 * Erros do lado nativo chegam aqui como RuntimeException com a mensagem exata.
 */
class QnnDiffusionEngine(private val context: Context) : DiffusionEngine {
    override val backendName = "QNN HTP (NPU Hexagon)"
    override val isNative = true
    override val requiresWeights = true

    private var handle = 0L

    override suspend fun load(modelDir: File) = withContext(Dispatchers.IO) {
        HardwareGuard.requireSnapdragon()
        if (handle != 0L) return@withContext
        val libDir = context.applicationInfo.nativeLibraryDir
        configureDspLibraryPath(libDir)
        val tokenizerDir = ensureTokenizerAssets(context)
        // Caminho absoluto: não depende de como o linker do Android resolve nomes soltos.
        handle = nativeInit(modelDir.absolutePath, "$libDir/libQnnHtp.so", tokenizerDir.absolutePath)
    }

    override fun generate(params: DiffusionParams): Flow<DiffusionEvent> = callbackFlow {
        check(handle != 0L) { "Modelo de difusão não carregado" }
        launch(Dispatchers.IO) {
            try {
                val pixels = nativeGenerate(
                    handle, params.prompt, params.negativePrompt, params.steps,
                    params.guidanceScale, params.seed,
                    (if (params.vPrediction) 1 else 0) or (if (params.vaeScaling) 2 else 0),
                ) { step, total -> trySend(DiffusionEvent.Step(step, total, preview = null)) }
                if (pixels != null) {
                    val bitmap = Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
                    send(DiffusionEvent.Done(bitmap, params.seed))
                }
                close()
            } catch (e: Throwable) {
                close(e)
            }
        }
        awaitClose { nativeCancel(handle) }
    }.flowOn(Dispatchers.IO)

    override suspend fun unload() = withContext(Dispatchers.IO) {
        if (handle != 0L) nativeRelease(handle)
        handle = 0L
    }

    fun interface StepCallback {
        fun onStep(step: Int, total: Int)
    }

    private external fun nativeInit(modelDir: String, backendLibPath: String, tokenizerDir: String): Long
    private external fun nativeGenerate(
        handle: Long, prompt: String, negativePrompt: String, steps: Int,
        guidanceScale: Float, seed: Long, flags: Int, callback: StepCallback,
    ): IntArray?
    private external fun nativeCancel(handle: Long)
    private external fun nativeRelease(handle: Long)

    companion object {
        const val SIZE = 512

        /** true quando a ponte JNI e o runtime QNN estão empacotados no APK. */
        val isAvailable: Boolean by lazy {
            runCatching { System.loadLibrary("lsd_qnn_sd"); true }.getOrDefault(false)
        }

        /**
         * A libQnnHtpV79Skel.so roda DENTRO da DSP Hexagon, e o FastRPC só a encontra pelas
         * pastas listadas em ADSP_LIBRARY_PATH. Sem isso o deviceCreate/contextCreate falha
         * ("Falha ao inicializar o backend QNN HTP"). Precisa ser definido antes do dlopen.
         */
        private fun configureDspLibraryPath(libDir: String) {
            val paths = listOf(
                libDir,
                "/vendor/lib/rfsa/adsp",
                "/vendor/dsp/cdsp",
                "/system/lib/rfsa/adsp",
                "/system/vendor/lib/rfsa/adsp",
                "/dsp",
            ).joinToString(";")
            runCatching { Os.setenv("ADSP_LIBRARY_PATH", paths, true) }
        }

        /**
         * Extrai vocab.json/merges.txt do tokenizer CLIP (res/raw/clip_vocab.json e
         * res/raw/clip_merges.txt) para filesDir, já que a ponte nativa lê do disco.
         */
        private fun ensureTokenizerAssets(context: Context): File {
            val dir = File(context.filesDir, "clip_tokenizer").apply { mkdirs() }
            val vocab = File(dir, "vocab.json")
            val merges = File(dir, "merges.txt")
            if (vocab.length() == 0L) {
                context.resources.openRawResource(R.raw.clip_vocab).use { input ->
                    vocab.outputStream().use { input.copyTo(it) }
                }
            }
            if (merges.length() == 0L) {
                context.resources.openRawResource(R.raw.clip_merges).use { input ->
                    merges.outputStream().use { input.copyTo(it) }
                }
            }
            return dir
        }
    }
}
