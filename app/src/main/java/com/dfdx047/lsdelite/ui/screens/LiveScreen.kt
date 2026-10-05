package com.dfdx047.lsdelite.ui.screens

import android.Manifest
import android.util.Log
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ui.components.SpeechLanguage
import com.dfdx047.lsdelite.model.Role
import com.dfdx047.lsdelite.model.splitThinking
import com.dfdx047.lsdelite.ui.components.LiveListener
import com.dfdx047.lsdelite.ui.components.LiveSpeaker
import com.dfdx047.lsdelite.ui.components.LiveVoiceGender
import com.dfdx047.lsdelite.viewmodel.ChatViewModel
import kotlinx.coroutines.delay

private enum class LivePhase { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Modo Live: fala → a IA responde em voz alta → volta a ouvir, em ciclo. Usa a mesma conversa
 * (ChatViewModel) do chat, então tudo fica no histórico. Reconhecimento e voz são os do sistema.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveScreen(onClose: (conversationId: Long?) -> Unit) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var phase by remember { mutableStateOf(LivePhase.IDLE) }
    var heard by remember { mutableStateOf("") }
    var lastSpokenId by remember { mutableStateOf<Long?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val latestPhase by rememberUpdatedState(phase)
    val latestState by rememberUpdatedState(state)
    var resumeListening by remember { mutableStateOf(false) }
    val speaker = remember {
        LiveSpeaker(context, {
            phase = LivePhase.IDLE
            resumeListening = true
        })
    }
    lateinit var listener: LiveListener
    fun startListening() {
        if (!state.modelReady) return
        failure = null
        heard = ""
        phase = LivePhase.LISTENING
        speaker.stop()
        listener.start()
    }
    listener = remember {
        LiveListener(
            context,
            onPartial = { heard = it },
            onFinal = { text ->
                heard = text
                lastSpokenId = latestState.messages.lastOrNull { it.role == Role.ASSISTANT }?.id
                phase = if (text.isNotBlank() && vm.send(text, null, overrideThinking = false)) LivePhase.THINKING else LivePhase.IDLE
            },
            onFailure = { code ->
                if (latestPhase == LivePhase.LISTENING) {
                    phase = LivePhase.IDLE
                    failure = when (code) {
                        android.speech.SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            if (listener.lastTag.isBlank()) context.getString(R.string.live_lang_unavailable)
                            else context.getString(R.string.speech_lang_failed, SpeechLanguage.displayName(listener.lastTag))
                        android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> context.getString(R.string.mic_permission_denied)
                        android.speech.SpeechRecognizer.ERROR_NETWORK,
                        android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> context.getString(R.string.speech_error_network)
                        android.speech.SpeechRecognizer.ERROR_NO_MATCH -> context.getString(R.string.speech_error_no_match)
                        android.speech.SpeechRecognizer.ERROR_SERVER -> context.getString(R.string.speech_error_server)
                        android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> context.getString(R.string.speech_error_speech_timeout)
                        else -> context.getString(R.string.speech_error_unknown)
                    }
                }
            }
        )
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else failure = context.getString(R.string.mic_permission_denied)
    }
    fun onMainButton() {
        when (phase) {
            LivePhase.IDLE -> {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) startListening() else permission.launch(Manifest.permission.RECORD_AUDIO)
            }
            LivePhase.LISTENING -> listener.stop()
            LivePhase.THINKING -> {
                vm.stop()
                phase = LivePhase.IDLE
            }
            LivePhase.SPEAKING -> {
                speaker.stop()
                phase = LivePhase.IDLE
            }
        }
    }

    LaunchedEffect(state.liveVoiceMale) {
        speaker.setGender(if (state.liveVoiceMale) LiveVoiceGender.MALE else LiveVoiceGender.FEMALE)
    }

    val lastReply = state.messages.lastOrNull()?.takeIf { it.role == Role.ASSISTANT && !it.isStreaming }
    LaunchedEffect(lastReply?.id, state.isGenerating) {
        if (phase == LivePhase.THINKING && !state.isGenerating && lastReply != null && lastReply.id != lastSpokenId) {
            lastSpokenId = lastReply.id
            phase = LivePhase.SPEAKING
            listener.stop()
            speaker.speak(splitThinking(lastReply.content).answer)
        }
    }

    LaunchedEffect(resumeListening) {
        if (resumeListening) {
            resumeListening = false
            delay(400)
            Log.i("LiveScreen", "LaunchedEffect(resumeListening) disparado. Phase atual: $phase")
            if (phase == LivePhase.IDLE) {
                Log.i("LiveScreen", "Chamando startListening() após delay de 400ms")
                startListening()
            } else {
                Log.i("LiveScreen", "startListening() CANCELADO - phase != IDLE (é $phase)")
            }
        }
    }

    fun closeLive() {
        vm.stop()
        onClose(state.conversationId)
    }

    DisposableEffect(Unit) {
        onDispose {
            listener.destroy()
            speaker.shutdown()
        }
    }

    BackHandler { closeLive() }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.stop()
        listener.stop()
        speaker.stop()
        phase = LivePhase.IDLE
        resumeListening = false
    }

    val pulse = rememberInfiniteTransition(label = "live")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (phase == LivePhase.IDLE) 1f else 1.12f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "orb",
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeDrawingPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 16.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { closeLive() }) {
                    Icon(Icons.Rounded.Close, contentDescription = null)
                }
            }

            Text(
                stringResource(R.string.live_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            // Seletor de gênero da voz.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                SegmentedButton(
                    selected = !state.liveVoiceMale,
                    onClick = { vm.setLiveVoiceMale(false) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.live_voice_female)) }
                SegmentedButton(
                    selected = state.liveVoiceMale,
                    onClick = { vm.setLiveVoiceMale(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.live_voice_male)) }
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (heard.isNotBlank()) {
                    Text(heard, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                }
                val reply = state.messages.lastOrNull()?.takeIf { it.role == Role.ASSISTANT }
                if (reply != null && phase != LivePhase.LISTENING) {
                    Text(
                        LiveSpeaker.speakable(splitThinking(reply.content).answer),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                failure ?: when {
                    !state.modelReady -> stringResource(R.string.live_model_missing, state.model.shortName)
                    !listener.isAvailable -> stringResource(R.string.speech_unavailable)
                    else -> stringResource(
                        when (phase) {
                            LivePhase.IDLE -> R.string.live_tap_to_talk
                            LivePhase.LISTENING -> R.string.listening
                            LivePhase.THINKING -> R.string.live_thinking
                            LivePhase.SPEAKING -> R.string.live_speaking
                        },
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier
                    .size(120.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(enabled = state.modelReady && listener.isAvailable) { onMainButton() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (phase) {
                        LivePhase.IDLE, LivePhase.LISTENING -> Icons.Rounded.Mic
                        LivePhase.THINKING -> Icons.Rounded.Stop
                        LivePhase.SPEAKING -> Icons.Rounded.GraphicEq
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}
