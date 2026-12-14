package de.volab.app.domain.offline

import javax.inject.Inject

/** On-device language identification (ML Kit in the app, a fake in tests). Tag → confidence 0..1. */
interface LanguageIdentifier {
    suspend fun identify(text: String): Map<String, Float>
}

/** Picks source and target column. Pure; tested. */
object ColumnMapper {
    /** Base language of a BCP-47 tag: "en-GB" → "en". */
    private fun base(tag: String) = tag.substringBefore('-').substringBefore('_').lowercase()

    private fun score(scores: Map<String, Float>?, locale: String) =
        scores.orEmpty().filterKeys { base(it) == base(locale) }.values.maxOrNull() ?: 0f

    /**
     * Tries every ordered pair of text columns: language fit of source + target, and a small bonus for the
     * usual order (source left of target). Without language evidence the two leftmost text columns win,
     * with lower certainty. Null if there are fewer than two text columns.
     */
    fun suggest(layout: Layout, scores: Map<Int, Map<String, Float>>, sourceLocale: String, targetLocale: String): ColumnMapping? {
        val cols = layout.textColumns.map { it.index }.filter { c -> layout.rows.any { c in it.cells } }
        if (cols.size < 2) return null
        val sameLanguage = base(sourceLocale) == base(targetLocale)
        var best: Triple<Int, Int, Float>? = null
        for (s in cols) {
            for (t in cols) {
                if (s == t) continue
                val fit = if (sameLanguage) 0f else score(scores[s], sourceLocale) + score(scores[t], targetLocale)
                // Order bonus: source left of target, and adjacent columns over far ones.
                val order = (if (s < t) 0.05f else 0f) - 0.01f * (abs(cols.indexOf(t) - cols.indexOf(s)) - 1)
                val total = fit + order
                if (best == null || total > best.third) best = Triple(s, t, total)
            }
        }
        val (s, t, total) = best ?: return null
        val evidence = total - 0.05f >= 0.3f
        return ColumnMapping(s, t, certainty = if (evidence) 1f else 0.85f)
    }

    private fun abs(i: Int) = if (i < 0) -i else i
}

/** Result of Tier 1: the analysed layout and the suggested mapping (the user can change it in the review). */
data class OfflineResult(val layout: Layout, val mapping: ColumnMapping?) {
    fun candidates(m: ColumnMapping? = mapping): List<ScoredCandidate> = m?.let { LayoutAnalyzer.candidates(layout, it) }.orEmpty()
}

/** Tier 1: layout heuristics + language identification per column. Never leaves the device. */
class OfflineExtractor @Inject constructor(private val languages: LanguageIdentifier) {
    suspend fun extract(page: OcrPage, sourceLocale: String, targetLocale: String): OfflineResult {
        val layout = LayoutAnalyzer.analyze(page)
        val scores = layout.textColumns.associate { col ->
            col.index to runCatching { languages.identify(layout.columnText(col.index)) }.getOrDefault(emptyMap())
        }
        return OfflineResult(layout, ColumnMapper.suggest(layout, scores, sourceLocale, targetLocale))
    }
}
