package com.dfdx047.lsdelite.ui.components

import android.speech.SpeechRecognizer
import com.dfdx047.lsdelite.R
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechErrorResIdTest {

    private fun assertMapsTo(errorCode: Int, expectedRes: Int) {
        assertEquals(expectedRes, speechErrorResId(errorCode))
    }

    @Test fun test_ERROR_AUDIO() = assertMapsTo(SpeechRecognizer.ERROR_AUDIO, R.string.speech_error_audio)

    @Test fun test_ERROR_INSUFFICIENT_PERMISSIONS() = assertMapsTo(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, R.string.mic_permission_denied)

    @Test fun test_ERROR_NETWORK() = assertMapsTo(SpeechRecognizer.ERROR_NETWORK, R.string.speech_error_network)

    @Test fun test_ERROR_NETWORK_TIMEOUT() = assertMapsTo(SpeechRecognizer.ERROR_NETWORK_TIMEOUT, R.string.speech_error_network_timeout)

    @Test fun test_ERROR_RECOGNIZER_BUSY() = assertMapsTo(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, R.string.speech_error_busy)

    @Test fun test_ERROR_SERVER() = assertMapsTo(SpeechRecognizer.ERROR_SERVER, R.string.speech_error_server)

    @Test fun test_ERROR_SPEECH_TIMEOUT() = assertMapsTo(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, R.string.speech_error_speech_timeout)

    @Test fun test_ERROR_TOO_MANY_REQUESTS() = assertMapsTo(SpeechRecognizer.ERROR_TOO_MANY_REQUESTS, R.string.speech_error_too_many_requests)

    @Test fun test_ERROR_CLIENT() = assertMapsTo(SpeechRecognizer.ERROR_CLIENT, R.string.speech_error_client)

    @Test fun test_ERROR_NO_MATCH() = assertMapsTo(SpeechRecognizer.ERROR_NO_MATCH, R.string.speech_error_no_match)

    @Test fun test_ERROR_LANGUAGE_NOT_SUPPORTED() = assertMapsTo(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, R.string.live_lang_unavailable)

    @Test fun test_ERROR_LANGUAGE_UNAVAILABLE() = assertMapsTo(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, R.string.live_lang_unavailable)

    @Test fun test_unknown_error_code() = assertMapsTo(9999, R.string.speech_error_unknown)
}