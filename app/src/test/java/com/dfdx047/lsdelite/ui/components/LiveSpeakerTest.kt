package com.dfdx047.lsdelite.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveSpeakerTest {
    @Test
    fun test_speakable_preserves_punctuation_and_letters() {
        val input = "Este é um ponto único, com [link](http://x.com) e `código`"
        val expected = "Este é um ponto único, com link e código"
        val result = LiveSpeaker.speakable(input)
        assertEquals(expected, result)
    }
}
