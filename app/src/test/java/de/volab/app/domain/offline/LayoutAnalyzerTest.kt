package de.volab.app.domain.offline

import com.google.common.truth.Truth.assertThat
import de.volab.app.privacy.Box
import de.volab.app.privacy.OcrElement
import de.volab.app.privacy.OcrLine
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * Tier 1 layout heuristics on synthetic OCR results (tools/ocr_fixtures.py → src/test/resources/ocr).
 * No images, no ML Kit: a fake language identifier knows a handful of German and English words.
 */
class LayoutAnalyzerTest {
    private fun page(name: String): OcrPage {
        val text = javaClass.classLoader!!.getResource("ocr/$name.json")!!.readText()
        val root = Json.parseToJsonElement(text).jsonObject
        val lines = root["lines"]!!.jsonArray.map { l ->
            val o = l.jsonObject
            val els = o["elements"]!!.jsonArray.map { e ->
                val eo = e.jsonObject
                val b = eo["b"]!!.jsonArray.map { it.jsonPrimitive.int }
                OcrElement(eo["t"]!!.jsonPrimitive.content, Box(b[0], b[1], b[2], b[3]), eo["c"]!!.jsonPrimitive.float)
            }
            OcrLine(
                els,
                Box(els.minOf { it.box.left }, els.minOf { it.box.top }, els.maxOf { it.box.right }, els.maxOf { it.box.bottom }),
                o["angle"]!!.jsonPrimitive.float,
            )
        }
        return OcrPage(root["width"]!!.jsonPrimitive.int, root["height"]!!.jsonPrimitive.int, lines)
    }

    private object FakeLanguages : LanguageIdentifier {
        private val de =
            setOf("hund", "katze", "haus", "laufen", "baum", "schule", "gehen", "freund", "fahrrad", "sich", "die", "zähne", "putzen")
        private val en = setOf("dog", "cat", "house", "to", "run", "tree", "school", "go", "friend", "bicycle", "bike", "brush", "teeth")

        override suspend fun identify(text: String): Map<String, Float> {
            val tokens = text.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return emptyMap()
            return mapOf(
                "de" to tokens.count { it in de }.toFloat() / tokens.size,
                "en" to tokens.count { it in en }.toFloat() / tokens.size,
            )
        }
    }

    private fun extract(name: String, source: String = "de", target: String = "en") =
        runBlocking { OfflineExtractor(FakeLanguages).extract(page(name), source, target) }

    private fun pairs(r: OfflineResult) = r.candidates().map { it.candidate.source to it.candidate.target }

    private val expected = listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "laufen" to "to run")

    @Test
    fun `two columns - title, header and page number are dropped`() {
        val r = extract("two_column")
        assertThat(r.layout.textColumns).hasSize(2)
        assertThat(pairs(r)).hasSize(8)
        assertThat(pairs(r).take(4)).isEqualTo(expected)
        assertThat(r.candidates().none { it.lowConfidence }).isTrue()
    }

    @Test
    fun `three columns with IPA - phonetics column dropped, languages decide the mapping`() {
        val r = extract("three_column_ipa")
        assertThat(r.layout.columns.map { it.kind }).containsExactly(ColumnKind.TEXT, ColumnKind.PHONETIC, ColumnKind.TEXT).inOrder()
        // German is the right column: language identification maps it as source although it is not leftmost.
        assertThat(r.mapping).isEqualTo(ColumnMapping(source = 2, target = 0))
        assertThat(pairs(r).take(4)).isEqualTo(expected)
        assertThat(r.candidates().none { "[" in it.candidate.target || "ɒ" in it.candidate.target }).isTrue()
    }

    @Test
    fun `list with separators`() {
        val r = extract("separators")
        assertThat(pairs(r)).containsExactly(
            "Hund" to "dog",
            "Katze" to "cat",
            "Haus" to "house",
            "laufen" to "to run",
            "Baum" to "tree",
            "Schule" to "school",
        ).inOrder()
    }

    @Test
    fun `multi-line entries are merged, normal lowercase rows are not`() {
        val r = extract("multiline")
        val c = r.candidates().map { it.candidate }
        assertThat(c.map { it.source }).containsExactly("Hund", "Fahrrad", "sich die Zähne putzen", "Katze", "laufen").inOrder()
        val bike = c.first { it.source == "Fahrrad" }
        assertThat(bike.target).isEqualTo("bicycle")
        assertThat(bike.alternatives).containsExactly("bike")
        assertThat(c.first { it.source.startsWith("sich") }.target).isEqualTo("to brush one's teeth")
        // Merged rows are less certain than plain ones.
        val conf = r.candidates().associate { it.candidate.source to it.confidence }
        assertThat(conf.getValue("Fahrrad")).isLessThan(conf.getValue("Hund"))
    }

    @Test
    fun `skewed photo is deskewed`() {
        val r = extract("skewed")
        assertThat(pairs(r)).hasSize(8)
        assertThat(pairs(r).take(4)).isEqualTo(expected)
    }

    @Test
    fun `example sentence column is dropped`() {
        val r = extract("examples")
        assertThat(r.layout.columns.map { it.kind }).contains(ColumnKind.EXAMPLE)
        assertThat(pairs(r).take(4)).isEqualTo(expected)
    }

    @Test
    fun `row numbers are dropped`() {
        val r = extract("numbered")
        assertThat(r.layout.columns.first().kind).isEqualTo(ColumnKind.NUMBER)
        assertThat(pairs(r).take(4)).isEqualTo(expected)
    }

    @Test
    fun `no language evidence - page order decides with lower certainty`() {
        val r = extract("two_column", source = "fr", target = "it")
        assertThat(
            r.mapping,
        ).isEqualTo(ColumnMapping(source = r.layout.textColumns[0].index, target = r.layout.textColumns[1].index, certainty = 0.85f))
    }

    @Test
    fun `user override maps other columns`() {
        val r = extract("two_column")
        val swapped = r.candidates(ColumnMapping(source = r.mapping!!.target, target = r.mapping!!.source))
        assertThat(swapped.first().candidate.source).isEqualTo("dog")
    }

    @Test
    fun `alternatives are split only for short parts`() {
        assertThat(LayoutAnalyzer.splitAlternatives("to run, to race")).isEqualTo("to run" to listOf("to race"))
        assertThat(LayoutAnalyzer.splitAlternatives("Yes, I would like to come with you")).isEqualTo(
            "Yes, I would like to come with you" to emptyList<String>(),
        )
    }
}
