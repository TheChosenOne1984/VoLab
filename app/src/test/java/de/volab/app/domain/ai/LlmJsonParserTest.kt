package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LlmJsonParserTest {
    @Test
    fun `parses the requested schema`() {
        val r = LlmJsonParser.parse(
            """{"sourceLocale":"de","targetLocale":"en","items":[{"source":"Hund","target":"dog","alternatives":["hound"],"notes":""}]}""",
        )!!
        assertThat(r.sourceLocale).isEqualTo("de")
        assertThat(r.targetLocale).isEqualTo("en")
        assertThat(r.candidates).containsExactly(VocabCandidate("Hund", "dog", listOf("hound"), ""))
    }

    @Test
    fun `strips code fences and surrounding prose`() {
        val raw = "Sure! Here you go:\n```json\n{\"items\":[{\"source\":\"Katze\",\"target\":\"cat\"}]}\n```\nHope this helps."
        assertThat(LlmJsonParser.parse(raw)!!.candidates.single().target).isEqualTo("cat")
    }

    @Test
    fun `accepts a bare array`() {
        val r = LlmJsonParser.parse("""[{"source":"a","target":"b"},{"source":"c","target":"d"}]""")!!
        assertThat(r.candidates).hasSize(2)
        assertThat(r.sourceLocale).isNull()
    }

    @Test
    fun `accepts other field names and string alternatives`() {
        val r = LlmJsonParser.parse("""{"vocabulary":[{"word":"Haus","translation":"house","alternatives":"home; building"}]}""")!!
        assertThat(r.candidates.single()).isEqualTo(VocabCandidate("Haus", "house", listOf("home", "building"), ""))
    }

    @Test
    fun `repairs truncated output by keeping complete items`() {
        val raw = """{"sourceLocale":"de","targetLocale":"en","items":[""" +
            """{"source":"eins","target":"one"},{"source":"zwei","target":"two"},{"source":"dr"""
        val r = LlmJsonParser.parse(raw)!!
        assertThat(r.candidates.map { it.source }).containsExactly("eins", "zwei").inOrder()
    }

    @Test
    fun `repairs truncation inside a string with escaped quotes`() {
        val raw = """[{"source":"say \"hi\"","target":"sag \"hallo\""},{"source":"x"""
        val r = LlmJsonParser.parse(raw)!!
        assertThat(r.candidates.single().source).isEqualTo("say \"hi\"")
    }

    @Test
    fun `drops incomplete pairs and duplicates of target in alternatives`() {
        val r = LlmJsonParser.parse(
            """{"items":[{"source":"","target":"x"},{"source":"rot","target":"red","alternatives":["red","Red",""]}]}""",
        )!!
        assertThat(r.candidates).containsExactly(VocabCandidate("rot", "red", emptyList(), ""))
    }

    @Test
    fun `garbage returns null`() {
        assertThat(LlmJsonParser.parse("I cannot help with that.")).isNull()
        assertThat(LlmJsonParser.parse("")).isNull()
    }

    @Test
    fun `empty items list is a valid empty result`() {
        assertThat(LlmJsonParser.parse("""{"items":[]}""")!!.candidates).isEmpty()
    }

    @Test
    fun `spelling corrections are read and guarded`() {
        val raw = """{"items":[""" +
            """{"source":"erleben","target":"to experiance","sourceCorrection":"","targetCorrection":"to experience"},""" +
            """{"source":"Freude","target":"pleasur","targetCorrection":"pleasure and joy"}]}"""
        val r = LlmJsonParser.parse(raw)!!
        assertThat(r.candidates[0].targetFix).isEqualTo("to experience")
        assertThat(r.candidates[0].sourceFix).isEmpty()
        // Adds words -> discarded by SpellingGuard.
        assertThat(r.candidates[1].targetFix).isEmpty()
    }
}
