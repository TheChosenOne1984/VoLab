package de.volab.app.domain.offline

import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.LlmJsonParser
import de.volab.app.domain.ai.Prompts
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.privacy.OcrJson
import de.volab.app.privacy.OcrLine
import java.text.Normalizer
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull

/** State of the language model built into the device (Gemini Nano via Android AICore). */
enum class OnDeviceAiStatus { UNSUPPORTED, DOWNLOADABLE, DOWNLOADING, READY }

/**
 * Addendum 01, Tier 2: a language model that runs on the device. The ML Kit GenAI Prompt API is alpha/beta, so the
 * app only talks to this interface; tests and devices without AICore use a fake or get [OnDeviceAiStatus.UNSUPPORTED].
 * Nothing passed here leaves the device.
 */
interface OnDeviceLlm {
    suspend fun status(): OnDeviceAiStatus

    /** Asks Android to fetch the model. Emits progress 0..1 (null = unknown); completes when done, throws on failure. */
    fun download(): Flow<Float?>

    /** One answer for [prompt]. [imageJpeg] is used if the model can read images; otherwise it is ignored. */
    suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String
}

/**
 * Lets the on-device model read the scan once more and return pairs in the online schema. Returns null whenever the
 * result is not clearly usable – the caller then keeps the Tier 1 result, without telling the user anything went
 * wrong (Addendum 01: "fall back silently").
 *
 * - Small models have small context windows, so the page is cut into bands of a few rows ([bands]).
 * - Small models also invent words. Every pair must be found in the recognised text of its band ([grounded]).
 */
class OnDeviceRefiner @Inject constructor(private val llm: OnDeviceLlm) {
    suspend fun refine(
        page: OcrPage,
        tier1: OfflineResult,
        sourceLocale: String,
        targetLocale: String,
        imageJpeg: ByteArray?,
    ): Extraction? {
        if (page.lines.isEmpty()) return null
        return try {
            withTimeoutOrNull(TIMEOUT_MS) { run(page, tier1, sourceLocale, targetLocale, imageJpeg) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun run(page: OcrPage, tier1: OfflineResult, src: String, tgt: String, image: ByteArray?): Extraction? {
        val system = Prompts.system(src.takeUnless { it == "und" }, tgt.takeUnless { it == "und" })
        val parts = bands(page.lines)
        val items = mutableListOf<VocabCandidate>()
        var sourceLocale: String? = null
        var targetLocale: String? = null
        for (band in parts) {
            val prompt = prompt(page, band)
            // The whole picture only helps when the model sees all of it at once.
            val raw = llm.generate(system, prompt, image.takeIf { parts.size == 1 })
            val extraction = LlmJsonParser.parse(raw) ?: return null
            sourceLocale = sourceLocale ?: extraction.sourceLocale
            targetLocale = targetLocale ?: extraction.targetLocale
            val text = normalize(band.joinToString(" ") { it.text })
            val kept = extraction.candidates.filter { grounded(it, text) }
            // More than a third invented: the model did not understand this band. Trust the heuristics instead.
            if (extraction.candidates.isNotEmpty() && kept.size * 3 < extraction.candidates.size * 2) return null
            items += kept
        }
        val expected = tier1.candidates().size
        if (items.isEmpty() || items.size * 2 < expected) return null
        return Extraction(items.distinctBy { normalize(it.source) to normalize(it.target) }, sourceLocale, targetLocale)
    }

    private fun prompt(page: OcrPage, band: List<OcrLine>) = buildString {
        append(Prompts.textInstruction())
        append("\n\n")
        append(OcrJson.build(page.width, page.height, band))
    }

    companion object {
        /** Long enough for a full page on a phone (Nano writes a few dozen tokens per second), short enough to wait for. */
        const val TIMEOUT_MS = 90_000L

        /** OCR lines per request. A vocabulary row is 2–3 lines, so about 8–12 rows per band. */
        const val BAND_LINES = 24

        /**
         * Cuts the lines (top to bottom) into bands of at most [BAND_LINES] lines. A cut is only made between lines that
         * do not overlap vertically, so a row is never split across two bands.
         */
        fun bands(lines: List<OcrLine>, max: Int = BAND_LINES): List<List<OcrLine>> {
            val sorted = lines.sortedBy { it.box.top }
            val out = mutableListOf<List<OcrLine>>()
            var current = mutableListOf<OcrLine>()
            var bottom = Int.MIN_VALUE
            for (line in sorted) {
                val mid = (line.box.top + line.box.bottom) / 2
                if (current.size >= max && mid > bottom) {
                    out += current
                    current = mutableListOf()
                    bottom = Int.MIN_VALUE
                }
                current += line
                bottom = maxOf(bottom, line.box.bottom)
            }
            if (current.isNotEmpty()) out += current
            return out
        }

        /** Both sides of the pair (and every alternative) occur in the recognised text. */
        fun grounded(c: VocabCandidate, normalizedText: String): Boolean =
            (listOf(c.source, c.target) + c.alternatives).all { it.isNotBlank() && normalize(it) in normalizedText }

        /** Case, accents in composed/decomposed form, punctuation and spacing do not matter for the comparison. */
        fun normalize(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }
}
