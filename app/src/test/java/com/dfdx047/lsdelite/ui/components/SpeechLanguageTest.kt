package com.dfdx047.lsdelite.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class SpeechLanguageTest {
    @Test
    fun pickTag_exactMatchWins() {
        assertEquals("pt-PT", SpeechLanguage.pickTag("pt-PT", listOf("pt-BR", "pt-PT")))
    }

    @Test
    fun pickTag_sameLanguageOtherRegion() {
        assertEquals("pt-BR", SpeechLanguage.pickTag("pt-PT", listOf("en-US", "pt-BR")))
    }

    @Test
    fun pickTag_noneWhenLanguageMissing() {
        assertNull(SpeechLanguage.pickTag("en-US", listOf("pt-BR")))
    }

    @Test
    fun pickTag_acceptsUnderscore() {
        assertEquals("pt_BR", SpeechLanguage.pickTag("pt-BR", listOf("pt_BR")))
    }

    @Test
    fun resolve_autoUsesSystemLocale_notAppLanguage() {
        val system = Locale.forLanguageTag("pt-PT")
        assertEquals("pt-PT", SpeechLanguage.resolve(SpeechLanguage.AUTO, system).toLanguageTag())
    }

    @Test
    fun resolve_explicitTagWins() {
        val system = Locale.forLanguageTag("pt-PT")
        assertEquals("pt-BR", SpeechLanguage.resolve("pt-BR", system).toLanguageTag())
    }
}
