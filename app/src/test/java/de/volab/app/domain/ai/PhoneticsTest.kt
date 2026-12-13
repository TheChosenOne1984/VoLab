package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Phonetic transcriptions are never taken over (Kai): the prompt says so, and this filter makes sure. */
class PhoneticsTest {
    @Test
    fun `ipa in slashes or brackets is removed`() {
        assertThat(Phonetics.strip("dog /dɒɡ/")).isEqualTo("dog")
        assertThat(Phonetics.strip("house [haʊs]")).isEqualTo("house")
        assertThat(Phonetics.strip("[ˈwɔːtə] water")).isEqualTo("water")
        assertThat(Phonetics.strip("to think /θɪŋk/, to believe")).isEqualTo("to think, to believe")
        assertThat(Phonetics.strip("/ˈhæpi/")).isEmpty()
    }

    @Test
    fun `normal slashes and brackets stay`() {
        assertThat(Phonetics.strip("he/she")).isEqualTo("he/she")
        assertThat(Phonetics.strip("and/or")).isEqualTo("and/or")
        assertThat(Phonetics.strip("mate [informal]")).isEqualTo("mate [informal]")
        assertThat(Phonetics.strip("amicus, -i m.")).isEqualTo("amicus, -i m.")
        // Latin length marks are not IPA.
        assertThat(Phonetics.strip("rēx [Pl. rēgēs]")).isEqualTo("rēx [Pl. rēgēs]")
        assertThat(Phonetics.strip("Mädchen")).isEqualTo("Mädchen")
    }

    @Test
    fun `parser removes phonetics from every field and drops ipa-only entries`() {
        val json = """{"sourceLocale":"de","targetLocale":"en","items":[
            {"source":"Hund","target":"dog /dɒɡ/","alternatives":["hound [haʊnd]"],"notes":"/dɒɡ/"},
            {"source":"Haus","target":"[haʊs]","alternatives":[],"notes":""},
            {"source":"Katze","target":"cat","alternatives":[],"notes":"Pl. cats"}
        ]}"""
        val items = LlmJsonParser.parse(json)!!.candidates
        assertThat(items.map { it.source }).containsExactly("Hund", "Katze").inOrder()
        assertThat(items[0].target).isEqualTo("dog")
        assertThat(items[0].alternatives).containsExactly("hound")
        assertThat(items[0].notes).isEmpty()
        assertThat(items[1].notes).isEqualTo("Pl. cats")
    }

    @Test
    fun `prompt asks to leave phonetics out`() {
        assertThat(Prompts.system("de", "en")).contains("Leave out phonetic transcriptions")
    }
}
