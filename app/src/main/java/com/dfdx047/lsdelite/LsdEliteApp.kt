package com.dfdx047.lsdelite

import android.app.Activity
import android.app.Application
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.dfdx047.lsdelite.ai_engine.EngineFactory
import com.dfdx047.lsdelite.ai_engine.GenieXLlmEngine
import com.dfdx047.lsdelite.data.repository.RemoteCatalog
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.security.SignatureVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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

        var pendingCrashBackend: String? = null
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            try {
                if (com.dfdx047.lsdelite.ai_engine.CrashFallbackManager.hasPendingBackendFlag(this@LsdEliteApp)) {
                    pendingCrashBackend = com.dfdx047.lsdelite.ai_engine.CrashFallbackManager.getPendingBackendName(this@LsdEliteApp) ?: "GPU/NPU"
                }
            } catch (_: Exception) {}
        }

        container = AppContainer(this, pendingCrashBackend)
        // Auto-detect device language on first launch (after container/preferences are ready)
        container.appScope.launch { LanguageUtils.initializeLocaleIfNeeded(this@LsdEliteApp, container.preferences) }
        // Idioma de voz (microfone/Live): mantém o valor em memória em dia com o DataStore.
        container.appScope.launch {
            container.preferences.preferences
                .map { it.speechLanguage }
                .distinctUntilChanged()
                .collect { com.dfdx047.lsdelite.ui.components.SpeechLanguage.set(it) }
        }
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

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .crossfade(true)
            .build()
}
