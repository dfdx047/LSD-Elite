package com.dfdx047.lsdelite

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.dfdx047.lsdelite.ai_engine.CrashFallbackManager
import com.dfdx047.lsdelite.ai_engine.EngineFactory
import com.dfdx047.lsdelite.ai_engine.GenieXLlmEngine
import com.dfdx047.lsdelite.data.repository.PreferencesRepository
import com.dfdx047.lsdelite.data.repository.RemoteCatalog
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.security.SignatureVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class LsdEliteApp : Application(), ImageLoaderFactory {
    companion object {
        const val TAG = "LsdEliteApp"
    }

    lateinit var container: AppContainer
        private set

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        // Verify app signature at startup – may disable paid features if mismatched.
        if (!SignatureVerifier.isValidSignature(this)) {
            android.util.Log.w("LsdEliteApp", "Signature mismatch – paid features may be disabled")
        }
        // Catálogo remoto (se configurado): aplica o que já está em cache antes de montar o app.
        ModelCatalog.install(RemoteCatalog.loadCached(this))

        // --- VERIFICAÇÃO DE FALLBACK CPU ANTES DO AppContainer ---
        // Se o último load() crashou com SIGABRT nativo, força CPU ANTES de criar o LlmService.
        val prefs = PreferencesRepository(applicationContext)
        var forcedCpu = runBlocking(Dispatchers.IO) {
            try {
                val hasPendingFlag = CrashFallbackManager.hasPendingBackendFlag(this@LsdEliteApp)
                if (hasPendingFlag) {
                    val pending = CrashFallbackManager.getPendingBackendName(this@LsdEliteApp) ?: "GPU/NPU"
                    android.util.Log.w(TAG, "Crash detectado na sessão anterior com backend=$pending — forçando CPU")
                    prefs.setForcedCpuBackend(true)
                    true
                } else {
                    // Verifica também a flag persistente de sessões anteriores (SharedPreferences)
                    val existingFlag = try {
                        applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
                            .getBoolean("forced_cpu_backend", false)
                    } catch (_: Exception) { false }
                    if (existingFlag) {
                        android.util.Log.w(TAG, "Flag forcedCpuBackend já existia da sessão anterior")
                    }
                    existingFlag
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Erro ao verificar fallback", e)
                false
            }
        }

        // Configura o EngineFactory ANTES de criar o AppContainer (que usa LlmService)
        if (forcedCpu) {
            EngineFactory.setCpuFallbackEnabled(true)
        }

        container = AppContainer(this)
        // Auto-detect device language on first launch (after container/preferences are ready)
        container.appScope.launch { LanguageUtils.initializeLocaleIfNeeded(this@LsdEliteApp, container.preferences) }
        container.appScope.launch { RemoteCatalog.refresh(this@LsdEliteApp, container.httpClient) }
        // Adianta a inicialização do SDK do GenieX em background, para que o gerenciador de
        // modelos e o primeiro load() de um modelo não paguem esse custo depois.
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { GenieXLlmEngine.ensureSdkInitialized(this@LsdEliteApp) }
        }

        // Sabe se o app está visível: notificação de "resposta pronta" só quando não está.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                container.generation.appInForeground = true
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                container.generation.appInForeground = startedActivities > 0
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /** Coil com decodificador de frames para o preview de vídeos anexados. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
