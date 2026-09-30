package com.dfdx047.lsdelite.ui.components

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechErrorResIdTest {

    @Test
    fun `ERROR_AUDIO maps to speech_error_audio`() {
        assertEquals("speech_error_audio", speechErrorResName(SpeechRecognizer.ERROR_AUDIO))
    }

    @Test
    fun `ERROR_INSUFFICIENT_PERMISSIONS maps to mic_permission_denied`() {
        assertEquals("mic_permission_denied", speechErrorResName(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
    }

    @Test
    fun `ERROR_NETWORK maps to speech_error_network`() {
        assertEquals("speech_error_network", speechErrorResName(SpeechRecognizer.ERROR_NETWORK))
    }

    @Test
    fun `ERROR_NETWORK_TIMEOUT maps to speech_error_network_timeout`() {
        assertEquals("speech_error_network_timeout", speechErrorResName(SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
    }

    @Test
    fun `ERROR_RECOGNIZER_BUSY maps to speech_error_busy`() {
        assertEquals("speech_error_busy", speechErrorResName(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
    }

    @Test
    fun `ERROR_SERVER maps to speech_error_server`() {
        assertEquals("speech_error_server", speechErrorResName(SpeechRecognizer.ERROR_SERVER))
    }

    @Test
    fun `ERROR_SPEECH_TIMEOUT maps to speech_error_speech_timeout`() {
        assertEquals("speech_error_speech_timeout", speechErrorResName(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
    }

    @Test
    fun `ERROR_TOO_MANY_REQUESTS maps to speech_error_too_many_requests`() {
        assertEquals("speech_error_too_many_requests", speechErrorResName(SpeechRecognizer.ERROR_TOO_MANY_REQUESTS))
    }

    @Test
    fun `ERROR_CLIENT maps to speech_error_client`() {
        assertEquals("speech_error_client", speechErrorResName(SpeechRecognizer.ERROR_CLIENT))
    }

    @Test
    fun `ERROR_NO_MATCH maps to speech_error_no_match`() {
        assertEquals("speech_error_no_match", speechErrorResName(SpeechRecognizer.ERROR_NO_MATCH))
    }

    @Test
    fun `ERROR_LANGUAGE_NOT_SUPPORTED maps to live_lang_unavailable`() {
        assertEquals("live_lang_unavailable", speechErrorResName(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
    }

    @Test
    fun `ERROR_LANGUAGE_UNAVAILABLE maps to live_lang_unavailable`() {
        assertEquals("live_lang_unavailable", speechErrorResName(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
    }

    @Test
    fun `unknown error code maps to speech_error_unknown`() {
        assertEquals("speech_error_unknown", speechErrorResName(9999))
    }
}
