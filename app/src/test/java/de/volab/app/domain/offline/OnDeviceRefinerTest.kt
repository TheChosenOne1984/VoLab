package de.volab.app.domain.offline

import com.google.common.truth.Truth.assertThat
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.privacy.Box
import de.volab.app.privacy.OcrElement
import de.volab.app.privacy.OcrLine
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Tier 2 with a fake on-device model: what is accepted, and when the app silently keeps the Tier 1 result. */
class OnDeviceRefinerTest {
    private class FakeLlm(val answer: (prompt: String, image: ByteArray?) -> String) : OnDeviceLlm {
        val prompts = mutableListOf<String>()
        val images = mutableListOf<ByteArray?>()

        override suspend fun status() = OnDeviceAiStatus.READY

        override fun download(): Flow<Float?> = emptyFlow()

        override suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String {
            prompts += prompt
            images += imageJpeg
            return answer(prompt, imageJpeg)
        }
    }

    private object NoLanguages : LanguageIdentifier {
        override suspend fun identify(text: String): Map<String, Float> = emptyMap()
    }

    private fun line(text: String, left: Int, top: Int): OcrLine {
        val words = text.split(" ")
        var x = left
        val els = words.map { w ->
            OcrElement(w, Box(x, top, x + w.length * 20, top + 30)).also { x += w.length * 20 + 12 }
        }
        return OcrLine(els, Box(left, top, x - 12, top + 30))
    }

    private val pairs = listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "laufen" to "to run")

    private fun page(rows: List<Pair<String, String>> = pairs): OcrPage =
        OcrPage(1000, 80 + rows.size * 60, rows.flatMapIndexed { i, (a, b) -> listOf(line(a, 40, 40 + i * 60), line(b, 500, 40 + i * 60)) })

    private suspend fun tier1(p: OcrPage) = OfflineExtractor(NoLanguages).extract(p, "de", "en")

    private fun json(vararg items: Pair<String, String>) = """{"sourceLocale":"de","targetLocale":"en","items":[""" +
        items.joinToString(",") { (s, t) -> """{"source":"$s","target":"$t","alternatives":[],"notes":""}""" } + "]}"

    @Test
    fun validAnswer_isAccepted_withImageWhenOneBand() = runTest {
        val p = page()
        val llm = FakeLlm { _, _ -> "```json\n" + json(*pairs.toTypedArray()) + "\n```" }
        val image = byteArrayOf(1, 2, 3)
        val result = OnDeviceRefiner(llm).refine(p, tier1(p), "de", "en", image)
        assertThat(result!!.candidates.map { it.source to it.target }).containsExactlyElementsIn(pairs).inOrder()
        assertThat(result.sourceLocale).isEqualTo("de")
        assertThat(llm.images.single()).isSameInstanceAs(image)
        // The model gets the recognised lines with their positions, not just loose words.
        assertThat(llm.prompts.single()).contains("\"box\"")
    }

    @Test
    fun brokenJson_fallsBack() = runTest {
        val p = page()
        val result = OnDeviceRefiner(FakeLlm { _, _ -> "Sorry, I can't help with that." }).refine(p, tier1(p), "de", "en", null)
        assertThat(result).isNull()
    }

    @Test
    fun inventedWords_areDropped_andTooManyMeansFallback() = runTest {
        val p = page()
        // One invented pair out of four is dropped …
        val oneInvented = OnDeviceRefiner(
            FakeLlm { _, _ -> json("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "Maus" to "mouse") },
        ).refine(p, tier1(p), "de", "en", null)
        assertThat(oneInvented!!.candidates.map { it.source }).containsExactly("Hund", "Katze", "Haus")
        // … but if most of the answer is not on the page, the model did not understand it.
        val mostlyInvented = OnDeviceRefiner(
            FakeLlm { _, _ -> json("Hund" to "dog", "Maus" to "mouse", "Vogel" to "bird") },
        ).refine(p, tier1(p), "de", "en", null)
        assertThat(mostlyInvented).isNull()
    }

    @Test
    fun farFewerPairsThanTheRules_fallsBack() = runTest {
        val p = page()
        val result = OnDeviceRefiner(FakeLlm { _, _ -> json("Hund" to "dog") }).refine(p, tier1(p), "de", "en", null)
        assertThat(result).isNull()
    }

    @Test
    fun modelError_fallsBack() = runTest {
        val p = page()
        val result = OnDeviceRefiner(FakeLlm { _, _ -> error("AICore busy") }).refine(p, tier1(p), "de", "en", null)
        assertThat(result).isNull()
    }

    @Test
    fun slowModel_timesOut_andFallsBack() = runTest {
        val p = page()
        val slow = object : OnDeviceLlm {
            override suspend fun status() = OnDeviceAiStatus.READY

            override fun download(): Flow<Float?> = emptyFlow()

            override suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String = awaitCancellation()
        }
        // Virtual time: the 90 s timeout passes instantly.
        assertThat(OnDeviceRefiner(slow).refine(p, tier1(p), "de", "en", null)).isNull()
    }

    @Test
    fun longPage_isSentInBands_withoutTheImage() = runTest {
        val many = (1..30).map { "Wort$it" to "word$it" }
        val p = page(many)
        val llm = FakeLlm { prompt, _ -> json(*many.filter { "\"${it.first}\"" in prompt }.toTypedArray()) }
        val result = OnDeviceRefiner(llm).refine(p, tier1(p), "de", "en", byteArrayOf(1))
        assertThat(llm.prompts.size).isGreaterThan(1)
        assertThat(llm.images.all { it == null }).isTrue()
        assertThat(result!!.candidates.map { it.source }).containsExactlyElementsIn(many.map { it.first })
    }

    @Test
    fun bands_neverSplitARow() {
        val lines = (0 until 10).flatMap { listOf(line("a$it", 40, it * 60), line("b$it", 500, it * 60 + 4)) }
        val bands = OnDeviceRefiner.bands(lines, max = 5)
        bands.forEach { band ->
            // Both halves of a row (same index) are in the same band.
            val rows = band.map { it.text.drop(1) }
            rows.forEach { r -> assertThat(rows.count { it == r }).isEqualTo(2) }
        }
        assertThat(bands.sumOf { it.size }).isEqualTo(20)
    }

    @Test
    fun grounding_ignoresCaseAndPunctuation() {
        val text = OnDeviceRefiner.normalize("to run, to go – laufen; gehen")
        assertThat(OnDeviceRefiner.grounded(VocabCandidate("laufen", "To run"), text)).isTrue()
        assertThat(OnDeviceRefiner.grounded(VocabCandidate("laufen", "to walk"), text)).isFalse()
        assertThat(OnDeviceRefiner.grounded(VocabCandidate("laufen", "to run", alternatives = listOf("to jog")), text)).isFalse()
    }
}
