package de.volab.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSupportTest {
    @Test fun latin_usesItalianVoice_andCannotBeRecognized() {
        assertEquals("it", LanguageSupport.voiceSubstitute("la"))
        assertEquals("it", LanguageSupport.voiceSubstitute("la-VA"))
        assertFalse(LanguageSupport.canRecognize("la"))
    }

    @Test fun normalLanguages_needNoSubstitute() {
        assertNull(LanguageSupport.voiceSubstitute("en"))
        assertTrue(LanguageSupport.canRecognize("de"))
        assertTrue(LanguageSupport.canRecognize("en-US"))
    }
}
