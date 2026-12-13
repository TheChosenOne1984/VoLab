package de.volab.app.speech

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLocalesTest {
    private val german = Locale.forLanguageTag("de-DE")

    @Test fun bareTag_getsDefaultRegion() {
        assertEquals("en-US", SpeechLocales.fullTag("en", emptyList(), german))
        assertEquals("de-DE", SpeechLocales.fullTag("de", emptyList(), german))
    }

    @Test fun deviceRegionWins_forSameLanguage() {
        assertEquals("de-AT", SpeechLocales.fullTag("de", emptyList(), Locale.forLanguageTag("de-AT")))
    }

    @Test fun picksFromAvailable_preferringDefaultRegion() {
        assertEquals("en-US", SpeechLocales.fullTag("en", listOf("en-GB", "en-US", "de-DE"), german))
        assertEquals("en-GB", SpeechLocales.fullTag("en", listOf("en-GB", "de-DE"), german))
        assertEquals("fr-CA", SpeechLocales.fullTag("fr", listOf("fr_CA"), german))
    }

    @Test fun fullTagIsKept_unknownLanguageStaysBare() {
        assertEquals("en-AU", SpeechLocales.fullTag("en-AU", listOf("en-US"), german))
        assertEquals("xx", SpeechLocales.fullTag("xx", emptyList(), german))
    }

    @Test fun has_comparesLanguageOnly() {
        assertTrue(SpeechLocales.has(listOf("en-US"), "en"))
        assertTrue(SpeechLocales.has(listOf("en_GB"), "en-US"))
        assertFalse(SpeechLocales.has(listOf("de-DE"), "en"))
    }
}
