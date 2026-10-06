package com.dfdx047.lsdelite

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dfdx047.lsdelite.background.GenerationNotifier
import com.dfdx047.lsdelite.ui.LsdEliteRoot
import com.dfdx047.lsdelite.ui.OpenRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * AppCompatActivity (em vez de ComponentActivity) para que AppCompatDelegate.setApplicationLocales
 * troque o idioma em tempo real também no Android 12/12L.
 */
class MainActivity : AppCompatActivity() {
    private val openRequest = MutableStateFlow<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        restoreSavedLanguage()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val request by openRequest.collectAsStateWithLifecycle()
            LsdEliteRoot(openRequest = request, onOpenRequestHandled = { openRequest.value = null })
        }
    }

    /** Se o idioma salvo nas Configuracoes difere do que o app esta usando, reaplica o salvo. */
    private fun restoreSavedLanguage() {
        runCatching {
            val saved = kotlinx.coroutines.runBlocking {
                com.dfdx047.lsdelite.data.repository.PreferencesRepository(applicationContext)
                    .preferences.first().selectedLanguageTag
            } ?: return
            val current = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
                .toLanguageTags().substringBefore(',').substringBefore('-').lowercase()
            if (current != saved.substringBefore('-').lowercase()) LanguageUtils.applyLanguage(saved)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Toque na notificação de "resposta pronta" / "imagem pronta". */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val conversationId = intent.getLongExtra(GenerationNotifier.EXTRA_CONVERSATION_ID, -1L)
        when {
            conversationId >= 0 -> openRequest.value = OpenRequest.OpenConversation(conversationId)
            intent.getBooleanExtra(GenerationNotifier.EXTRA_OPEN_IMAGES, false) -> openRequest.value = OpenRequest.OpenImages
        }
    }
}
