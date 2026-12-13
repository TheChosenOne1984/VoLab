package de.volab.app.domain.csv

import com.google.common.truth.Truth.assertThat
import de.volab.app.domain.ai.VocabCandidate
import org.junit.Test

class CsvCodecTest {
    @Test
    fun `round trip with quotes, separators and newlines`() {
        val items = listOf(
            VocabCandidate("Hund", "dog", listOf("hound"), ""),
            VocabCandidate("sagen; meinen", "to say \"hi\"", emptyList(), "line1\nline2"),
            VocabCandidate("x", "y", listOf("a", "b"), "n"),
        )
        val csv = CsvCodec.vocabToCsv(items)
        assertThat(csv.lines().first()).isEqualTo("source;target;alternatives;notes")
        assertThat(CsvCodec.csvToVocab(csv)).isEqualTo(items)
    }

    @Test
    fun `fields are trimmed on import`() {
        assertThat(CsvCodec.csvToVocab("source;target\n  Hund ; dog \n").single()).isEqualTo(VocabCandidate("Hund", "dog"))
    }

    @Test
    fun `german headers and other column order`() {
        val csv = "Notizen;Ziel;Quelle\nPlural: Hunde;dog;Hund\n"
        assertThat(CsvCodec.csvToVocab(csv)).containsExactly(VocabCandidate("Hund", "dog", emptyList(), "Plural: Hunde"))
    }

    @Test
    fun `no header means source and target columns`() {
        val csv = "\uFEFFKatze;cat\r\nMaus;mouse\r\n"
        assertThat(CsvCodec.csvToVocab(csv).map { it.target }).containsExactly("cat", "mouse").inOrder()
    }

    @Test
    fun `blank lines and incomplete rows are skipped`() {
        val csv = "source;target\n\nHaus;\n;house\nBaum;tree"
        assertThat(CsvCodec.csvToVocab(csv)).containsExactly(VocabCandidate("Baum", "tree"))
    }

    @Test
    fun `parse handles quoted field with separator`() {
        assertThat(CsvCodec.parse("\"a;b\";c\n")).containsExactly(listOf("a;b", "c"))
    }
}
