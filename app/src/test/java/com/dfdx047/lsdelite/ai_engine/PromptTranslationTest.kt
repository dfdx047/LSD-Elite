package com.dfdx047.lsdelite.ai_engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTranslationTest {
    @Test fun `portugues com acento precisa traduzir`() {
        assertTrue(PromptTranslation.needsTranslation("um gato preto na chuva, fotografia"))
        assertTrue(PromptTranslation.needsTranslation("pôr do sol sobre o mar"))
    }

    @Test fun `portugues sem acento tambem`() {
        assertTrue(PromptTranslation.needsTranslation("gato preto sentado na janela"))
        assertTrue(PromptTranslation.needsTranslation("casa velha na montanha"))
    }

    @Test fun `outros alfabetos precisam traduzir`() {
        assertTrue(PromptTranslation.needsTranslation("закат над морем"))
        assertTrue(PromptTranslation.needsTranslation("海边的日落"))
    }

    @Test fun `ingles nao precisa`() {
        assertFalse(PromptTranslation.needsTranslation("a photo of a cat sitting on the roof, detailed, cinematic lighting"))
        assertFalse(PromptTranslation.needsTranslation("portrait of a woman wearing a red hat"))
    }

    @Test fun `vazio nao precisa`() {
        assertFalse(PromptTranslation.needsTranslation("   "))
        assertFalse(PromptTranslation.needsTranslation(""))
    }

    @Test fun `clean tira aspas e prefixo`() {
        assertEquals("a black cat in the rain", PromptTranslation.clean("\"a black cat in the rain\""))
        assertEquals("a black cat in the rain", PromptTranslation.clean("Translation: a black cat in the rain"))
        assertEquals("a black cat in the rain", PromptTranslation.clean("  English prompt: a black cat in the rain\n"))
    }

    @Test fun `clean junta linhas`() {
        assertEquals("a black cat in the rain, photo", PromptTranslation.clean("a black cat\nin the rain, photo"))
    }

    @Test fun `limites de tokens`() {
        assertEquals(64, PromptTranslation.maxTokens("gato"))
        assertEquals(256, PromptTranslation.maxTokens("x".repeat(2000)))
    }
}
