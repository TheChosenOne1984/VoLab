package de.volab.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSupportTest {
    @Test
    fun latin_isNeitherSpokenNorRecognised() {
        assertFalse(LanguageSupport.canSpeak("la"))
        assertFalse(LanguageSupport.canSpeak("la-VA"))
        assertFalse(LanguageSupport.canRecognize("la"))
    }

    @Test
    fun otherLanguages_work() {
        assertTrue(LanguageSupport.canSpeak("it"))
        assertTrue(LanguageSupport.canSpeak("en-US"))
        assertTrue(LanguageSupport.canRecognize("de"))
        assertTrue(LanguageSupport.canRecognize("en-US"))
    }
}
