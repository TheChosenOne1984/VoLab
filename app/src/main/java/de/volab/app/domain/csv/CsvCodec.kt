package de.volab.app.domain.csv

import de.volab.app.domain.ai.VocabCandidate

/**
 * Semicolon-separated CSV with a header row (decided with the user).
 * Quoting follows RFC 4180: fields containing ; " CR or LF are quoted, quotes doubled.
 * Alternatives are joined with " | " inside their column.
 */
object CsvCodec {
    const val SEP = ';'
    val HEADER = listOf("source", "target", "alternatives", "notes")
    private const val ALT_SEP = " | "

    /** UTF-8 byte-order mark; spreadsheet apps need it to read umlauts correctly. */
    const val BOM = "\uFEFF"

    fun write(rows: List<List<String>>): String = buildString {
        rows.forEach { row ->
            append(row.joinToString(SEP.toString()) { quote(it) })
            append("\r\n")
        }
    }

    private fun quote(s: String): String =
        if (s.any { it == SEP || it == '"' || it == '\n' || it == '\r' } || s != s.trim()) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun parse(text: String): List<List<String>> {
        val src = text.removePrefix(BOM)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (!(row.size == 1 && row[0].isEmpty())) rows.add(row)
            row = mutableListOf()
        }
        while (i < src.length) {
            val c = src[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < src.length && src[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> if (field.isEmpty()) inQuotes = true else field.append(c)
                    SEP -> endField()
                    '\r' -> {
                        if (i + 1 < src.length && src[i + 1] == '\n') i++
                        endRow()
                    }
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    fun vocabToCsv(items: List<VocabCandidate>): String =
        write(listOf(HEADER) + items.map { listOf(it.source, it.target, it.alternatives.joinToString(ALT_SEP), it.notes) })

    /**
     * Reads vocabulary rows. Recognises German and English header names; without a known header
     * the columns are taken as source;target;alternatives;notes.
     */
    fun csvToVocab(text: String): List<VocabCandidate> {
        val rows = parse(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        val idx = mapOf(
            "source" to header.indexOfFirst { it in SOURCE_NAMES },
            "target" to header.indexOfFirst { it in TARGET_NAMES },
            "alternatives" to header.indexOfFirst { it in ALT_NAMES },
            "notes" to header.indexOfFirst { it in NOTE_NAMES },
        )
        val hasHeader = idx["source"]!! >= 0 && idx["target"]!! >= 0
        val data = if (hasHeader) rows.drop(1) else rows
        val si = if (hasHeader) idx["source"]!! else 0
        val ti = if (hasHeader) idx["target"]!! else 1
        val ai = if (hasHeader) idx["alternatives"]!! else 2
        val ni = if (hasHeader) idx["notes"]!! else 3
        return data.mapNotNull { r ->
            val s = r.getOrNull(si)?.trim().orEmpty()
            val t = r.getOrNull(ti)?.trim().orEmpty()
            if (s.isEmpty() || t.isEmpty()) return@mapNotNull null
            val alts = r.getOrNull(ai).orEmpty().split('|').map { it.trim() }.filter { it.isNotEmpty() }
            VocabCandidate(s, t, alts, r.getOrNull(ni)?.trim().orEmpty())
        }
    }

    private val SOURCE_NAMES = setOf("source", "quelle", "deutsch", "wort", "begriff", "src", "frage")
    private val TARGET_NAMES = setOf("target", "ziel", "übersetzung", "uebersetzung", "translation", "tgt", "antwort")
    private val ALT_NAMES = setOf("alternatives", "alternativen", "alternative", "andere")
    private val NOTE_NAMES = setOf("notes", "notizen", "notiz", "note", "hinweis")
}
