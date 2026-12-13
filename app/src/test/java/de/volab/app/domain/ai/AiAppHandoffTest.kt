package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.settings.AiProfile
import java.io.File
import org.junit.Test

/** "Own AI app": instruction for the chat app, allowed apps, and reading the pasted answer. */
class AiAppHandoffTest {
    @Test
    fun `text instruction carries the rules, the languages and the recognised text`() {
        val prompt = Prompts.chatApp(ExtractionInput.Text("""{"lines":[{"text":"Hund dog"}]}""", "de", "en"))
        assertThat(prompt).contains("source\" is in German")
        assertThat(prompt).contains("NEVER add")
        assertThat(prompt).contains("""{"lines":[{"text":"Hund dog"}]}""")
        assertThat(prompt).contains("```json")
    }

    @Test
    fun `image instruction refers to the attached photo and contains no image data`() {
        val prompt = Prompts.chatApp(ExtractionInput.Image(ByteArray(2_000) { 7 }, "de", "la"))
        assertThat(prompt).contains("photo is attached")
        assertThat(prompt).contains("Latin")
        assertThat(prompt.length).isLessThan(6_000)
    }

    @Test
    fun `typical chat answer with text around the code block is read`() {
        val answer = """
            Sure! Here are the vocabulary pairs:

            ```json
            {"sourceLocale":"de","targetLocale":"en","items":[
              {"source":"Hund","target":"dog","alternatives":[],"notes":"","sourceCorrection":"","targetCorrection":""},
              {"source":"Katze","target":"cat","alternatives":["kitty"],"notes":"","sourceCorrection":"","targetCorrection":""}
            ]}
            ```

            Let me know if you need anything else.
        """.trimIndent()
        val result = LlmJsonParser.parse(answer)!!
        assertThat(result.candidates.map { it.target }).containsExactly("dog", "cat").inOrder()
        assertThat(result.candidates[1].alternatives).containsExactly("kitty")
        assertThat(LlmJsonParser.parse("Sorry, I can't read the photo.")).isNull()
    }

    @Test
    fun `only known ai apps, and every one is visible through the manifest`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        AiApps.KNOWN.forEach { assertThat(manifest).contains("<package android:name=\"${it.packageName}\" />") }
        val declared = Regex("<package android:name=\"([^\"]+)\" />").findAll(manifest).map { it.groupValues[1] }.toList()
        assertThat(declared).containsExactlyElementsIn(AiApps.KNOWN.map { it.packageName })
        assertThat(AiApps.isKnown("com.whatsapp")).isFalse()
        // No broad package visibility.
        assertThat(manifest).doesNotContain("android.permission.QUERY_ALL_PACKAGES")
    }

    @Test
    fun `own ai app needs no key and no api`() {
        assertThat(AiProfile.APP.keyRequired).isFalse()
        assertThat(AiProfile.APP.usesApi).isFalse()
        assertThat(AiProfile.detect("")).isNotEqualTo(AiProfile.APP)
    }
}
