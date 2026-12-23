package de.volab.app.privacy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PiiDetectorTest {
    /** Builds a line from words laid out left to right at row [y]. */
    private fun line(y: Int, vararg words: String, x0: Int = 0): OcrLine {
        var x = x0
        val els = words.map { w -> OcrElement(w, Box(x, y, x + w.length * 10, y + 20)).also { x += w.length * 10 + 10 } }
        return OcrLine(els, Box(els.first().box.left, y, els.last().box.right, y + 20))
    }

    private fun redactedWords(lines: List<OcrLine>): List<String> =
        PiiDetector.detect(lines).keys.sortedWith(compareBy({ it.line }, { it.element })).map { lines[it.line].elements[it.element].text }

    @Test
    fun `vocabulary is not redacted`() {
        val lines = listOf(line(0, "the", "dog", "der", "Hund"), line(30, "to", "go", "gehen"), line(60, "name", "Name"))
        assertThat(PiiDetector.detect(lines)).isEmpty()
    }

    @Test
    fun `email, phone, iban and url are redacted`() {
        val lines = listOf(
            line(0, "Mail:", "anna.mueller@example.de"),
            line(30, "Tel", "+49", "170", "1234567"),
            line(60, "DE89", "3704", "0044", "0532", "0130", "00"),
            line(90, "www.schule-beispiel.de"),
        )
        val words = redactedWords(lines)
        assertThat(words).containsAtLeast("anna.mueller@example.de", "+49", "170", "1234567", "DE89", "0130", "www.schule-beispiel.de")
    }

    @Test
    fun `short numbers like page numbers are kept`() {
        assertThat(PiiDetector.detect(listOf(line(0, "Seite", "012")))).isEmpty()
    }

    @Test
    fun `dates and addresses are redacted`() {
        val lines = listOf(line(0, "12.03.2025"), line(30, "Hauptstraße", "12a"), line(60, "10115", "Berlin"))
        assertThat(redactedWords(lines)).containsExactly("12.03.2025", "Hauptstraße", "12a", "10115", "Berlin")
    }

    @Test
    fun `labelled fields redact the value on the same line`() {
        val lines = listOf(line(0, "Name:", "Anna", "Müller"), line(30, "Klasse", ":", "7b"))
        assertThat(redactedWords(lines)).containsExactly("Anna", "Müller", "7b")
    }

    @Test
    fun `two-word labels like first name are found`() {
        val lines = listOf(line(0, "First", "name:", "Anna"), line(30, "Last", "name", ":", "Miller"))
        assertThat(redactedWords(lines)).containsExactly("Anna", "Miller")
    }

    @Test
    fun `labelled field with value as separate line to the right`() {
        val label = line(0, "Schule:")
        val value = line(2, "Goethe-Gymnasium", x0 = 200)
        val vocab = line(100, "apple", "Apfel")
        assertThat(redactedWords(listOf(label, value, vocab))).containsExactly("Goethe-Gymnasium")
    }

    @Test
    fun `label words without colon are vocabulary`() {
        assertThat(PiiDetector.detect(listOf(line(0, "school", "Schule"), line(30, "date", "Datum")))).isEmpty()
    }

    @Test
    fun `ocr json drops redacted words and shrinks boxes`() {
        val lines = listOf(line(0, "Name:", "Anna"), line(30, "dog", "Hund"))
        val refs = PiiDetector.detect(lines).keys
        val kept = OcrJson.withoutRedacted(lines, refs)
        assertThat(kept.map { it.text }).containsExactly("Name:", "dog Hund").inOrder()
        assertThat(OcrJson.build(100, 100, kept)).doesNotContain("Anna")
    }
}
