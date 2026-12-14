package de.volab.app.domain.offline

import de.volab.app.privacy.OcrLine

/** Everything ML Kit recognised on the cropped photo, in image pixels. */
data class OcrPage(val width: Int, val height: Int, val lines: List<OcrLine>)

enum class ColumnKind {
    /** Words or phrases: candidates for source and target. */
    TEXT,

    /** Pronunciation (IPA, `[…]`, `/…/`): dropped. */
    PHONETIC,

    /** Long sentences that only illustrate a word: dropped. */
    EXAMPLE,

    /** Row numbers: dropped. */
    NUMBER,
}

/** A column found on the page. [sample] shows the first entries, so the user can recognise it. */
data class LayoutColumn(val index: Int, val kind: ColumnKind, val sample: String)

/** Text of one row in one column, with the mean OCR confidence of its words. */
data class LayoutCell(val text: String, val confidence: Float)

/**
 * One row of the table. [certainty] (0..1) says how sure the layout step is about it: lower for merged
 * continuation lines and rows split at a separator.
 */
data class LayoutRow(val cells: Map<Int, LayoutCell>, val certainty: Float)

data class Layout(val columns: List<LayoutColumn>, val rows: List<LayoutRow>) {
    val textColumns: List<LayoutColumn> get() = columns.filter { it.kind == ColumnKind.TEXT }

    /** All text of one column, for language identification. */
    fun columnText(index: Int): String = rows.mapNotNull { it.cells[index]?.text }.joinToString("\n")
}

/**
 * Which column is the source and which the target. Every other column is ignored.
 * [certainty] is below 1 when there was no language evidence and the order on the page decided.
 */
data class ColumnMapping(val source: Int, val target: Int, val certainty: Float = 1f)

/** Tuning values and word lists of the heuristics, in one place (Addendum 01: "keep them configurable in code"). */
object LayoutRules {
    /** A gap wider than this many line heights inside an OCR line starts a new cell (tab-like gap). */
    const val CELL_GAP = 1.6f

    /** Cells whose vertical centres differ by less than this many line heights are in the same row. */
    const val ROW_TOLERANCE = 0.55f

    /** A vertical strip covered by at most this share of table rows is a gutter between columns. */
    const val GUTTER_COVERAGE = 0.12f

    /** A row starting lowercase is a continuation only if it is closer than this share of the usual row pitch. */
    const val CONTINUATION_PITCH = 0.6f

    /** Rows below this confidence are highlighted in the review. */
    const val LOW_CONFIDENCE = 0.6f

    /** Tokens that separate word and translation in list layouts ("Hund – dog", "Hund = dog"). */
    val SEPARATORS = setOf("–", "—", "-", "=", ":", ";", "→", "->", "=>", "|", "~")

    val PAGE_NUMBER = Regex("""^(s\.|seite|page|p\.)?\s*\d{1,3}$""", RegexOption.IGNORE_CASE)

    val UNIT_TITLE = Regex(
        """^(unit|lektion|lesson|kapitel|chapter|module|modul|vocabulary|vocab|wortschatz|vokabeln|word ?bank|track|station|""" +
            """topic|thema|lernwörter|wordlist|word list)\b.*""",
        RegexOption.IGNORE_CASE,
    )

    /** Column headers ("Deutsch | Englisch | Aussprache") – a row made only of these is dropped. */
    val HEADER_WORDS = setOf(
        "deutsch", "englisch", "english", "german", "französisch", "french", "français", "latein", "latin", "lateinisch",
        "spanisch", "spanish", "español", "italienisch", "italian", "italiano", "wort", "wörter", "bedeutung", "übersetzung",
        "aussprache", "pronunciation", "beispiel", "beispiele", "beispielsatz", "example", "examples", "word", "words",
        "meaning", "translation", "vokabel", "vokabeln", "lautschrift", "grammatik", "notes", "notizen",
    )

    val ROW_NUMBER_PREFIX = Regex("""^\d{1,3}[.)]\s+""")
    val NUMBER_ONLY = Regex("""^\d{1,3}[.)]?$""")
    val SENTENCE_END = Regex("""[.!?]["“”']?$""")
}
