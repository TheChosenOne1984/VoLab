package de.volab.app.domain.offline

import de.volab.app.domain.ai.Phonetics
import de.volab.app.domain.ai.VocabCandidate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A vocabulary entry found offline, with how sure the heuristics are (0..1). */
data class ScoredCandidate(val candidate: VocabCandidate, val confidence: Float) {
    val lowConfidence: Boolean get() = confidence < LayoutRules.LOW_CONFIDENCE
}

/**
 * Tier 1 of the offline import (Addendum 01 §3): turns ML Kit's words and boxes into a table.
 *
 * 1. Deskew: rotate word positions by the median text angle.
 * 2. Cells: split each OCR line at wide (tab-like) gaps and at separators ("Hund – dog").
 * 3. Rows: group cells whose vertical centres are close.
 * 4. Columns: vertical strips that almost no row covers are gutters; the strips between them are columns.
 *    Robust to slight misalignment and to a single overlong word.
 * 5. Classify columns (phonetics, example sentences, row numbers) and drop headers, titles, page numbers.
 * 6. Merge continuation lines into the entry above.
 *
 * Pure Kotlin, no Android: tested with synthetic OCR fixtures.
 */
object LayoutAnalyzer {
    private data class Atom(val text: String, val x0: Float, val x1: Float, val yc: Float, val h: Float, val conf: Float)

    private data class Cell(val text: String, val x0: Float, val x1: Float, val yc: Float, val conf: Float, val split: Boolean)

    private class Row(val cells: MutableList<Cell>) {
        val yc get() = cells.map { it.yc }.average().toFloat()
    }

    fun analyze(page: OcrPage): Layout {
        val placed = deskew(page)
        if (placed.isEmpty()) return Layout(emptyList(), emptyList())
        val lineH = median(placed.map { it.atom.h }).coerceAtLeast(1f)

        val byLine = placed.groupBy({ it.lineIndex }, { it.atom })
        val cells = byLine.values.flatMap { cellsOf(it, lineH) }
        val rows = groupRows(cells, lineH)
        // List layout ("Hund – dog"): the translation starts wherever the word ends, so positions say nothing.
        // Then the order inside the row decides: 1st cell, 2nd cell, ...
        val multi = rows.filter { it.cells.size >= 2 }
        val listLayout = multi.isNotEmpty() && multi.count { r -> r.cells.any { it.split } } >= 0.6f * multi.size
        val ranges = if (listLayout) List(rows.maxOf { it.cells.size }) { 0f..0f } else findColumns(rows, lineH)

        // Assign cells to columns (max overlap, else nearest); several cells of one row in one column are joined.
        val rowMaps = rows.map { row ->
            val byCol = sortedMapOf<Int, MutableList<Cell>>()
            row.cells.sortedBy { it.x0 }.forEachIndexed { i, c ->
                byCol.getOrPut(if (listLayout) i else columnOf(c, ranges)) { mutableListOf() } += c
            }
            RawRow(
                cells = byCol.mapValues { (_, cs) -> LayoutCell(cs.joinToString(" ") { it.text }, cs.map { it.conf }.average().toFloat()) },
                yc = row.yc,
                split = row.cells.any { it.split },
            )
        }
        val kinds = ranges.indices.map { classify(it, rowMaps) }
        val textCols = ranges.indices.filter { kinds[it] == ColumnKind.TEXT }
        val firstText = textCols.firstOrNull()

        val kept = dropHeaders(rowMaps, textCols)
        val merged = mergeContinuations(kept, firstText)

        val finalRows = merged.map { r ->
            LayoutRow(
                cells = r.cells.mapNotNull { (col, cell) ->
                    if (kinds[col] != ColumnKind.TEXT) return@mapNotNull null
                    val text = clean(cell.text, first = col == firstText)
                    if (text.isEmpty()) null else col to cell.copy(text = text)
                }.toMap(),
                certainty = r.certainty * (if (r.split) 0.9f else 1f),
            )
        }.filter { it.cells.isNotEmpty() }

        val columns = ranges.indices.map { i ->
            val sample = merged.mapNotNull { it.cells[i]?.text?.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(" · ")
            LayoutColumn(i, kinds[i], sample)
        }
        return Layout(columns, finalRows)
    }

    /** Candidates for a column [mapping]. Rows without source or target are skipped. */
    fun candidates(layout: Layout, mapping: ColumnMapping): List<ScoredCandidate> = layout.rows.mapNotNull { row ->
        val s = row.cells[mapping.source] ?: return@mapNotNull null
        val t = row.cells[mapping.target] ?: return@mapNotNull null
        if (s.text.isBlank() || t.text.isBlank()) return@mapNotNull null
        val (target, alternatives) = splitAlternatives(t.text)
        ScoredCandidate(
            VocabCandidate(source = s.text, target = target, alternatives = alternatives),
            confidence = (s.confidence + t.confidence) / 2f * row.certainty * mapping.certainty,
        )
    }

    /** "to run, to race" → "to run" + ["to race"]. Only for short parts, so a phrase with a comma stays whole. */
    internal fun splitAlternatives(text: String): Pair<String, List<String>> {
        val parts = text.split(Regex("""\s*[;,]\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2 || parts.any { it.split(' ').size > 4 }) return text.trim() to emptyList()
        return parts.first() to parts.drop(1)
    }

    // --- 1. Deskew ---------------------------------------------------------------------------
    private data class Placed(val lineIndex: Int, val atom: Atom)

    private fun deskew(page: OcrPage): List<Placed> {
        val angles = page.lines.map { it.angle }.filter { abs(it) > 0.01f }
        val deg = if (angles.isEmpty()) 0f else median(angles)
        val rad = Math.toRadians(deg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val cx0 = page.width / 2f
        val cy0 = page.height / 2f
        return page.lines.flatMapIndexed { li, line ->
            line.elements.filter { it.text.isNotBlank() }.map { el ->
                val cx = (el.box.left + el.box.right) / 2f - cx0
                val cy = (el.box.top + el.box.bottom) / 2f - cy0
                // Rotate by -angle (y points down, positive angle = clockwise).
                val x = cx * c + cy * s + cx0
                val y = -cx * s + cy * c + cy0
                // The axis-aligned box of a slanted word (W×H) is larger than the word (w×h):
                // W = w·c + h·s, H = w·s + h·c  →  solve for w and h.
                val bw = el.box.width.toFloat()
                val bh = el.box.height.toFloat()
                val sa = abs(s)
                val det = c * c - sa * sa
                val w = if (sa > 0.01f && det > 0.2f) ((bw * c - bh * sa) / det).coerceIn(1f, bw) else bw
                val h = if (sa > 0.01f && det > 0.2f) ((bh * c - bw * sa) / det).coerceIn(1f, bh) else bh
                Placed(li, Atom(el.text.trim(), x - w / 2, x + w / 2, y, h, el.confidence))
            }
        }
    }

    // --- 2. Cells ------------------------------------------------------------------------------
    private fun cellsOf(atoms: List<Atom>, lineH: Float): List<Cell> {
        val out = mutableListOf<Cell>()
        var current = mutableListOf<Atom>()
        var splitNext = false
        fun close(split: Boolean) {
            if (current.isNotEmpty()) {
                out += Cell(
                    current.joinToString(" ") { it.text },
                    current.minOf { it.x0 },
                    current.maxOf { it.x1 },
                    current.map { it.yc }.average().toFloat(),
                    current.map { it.conf }.average().toFloat(),
                    split || splitNext,
                )
            }
            splitNext = split
            current = mutableListOf()
        }
        atoms.sortedBy { it.x0 }.forEach { a ->
            val prev = current.lastOrNull()
            if (prev != null && a.x0 - prev.x1 > LayoutRules.CELL_GAP * lineH) close(split = false)
            when {
                a.text in LayoutRules.SEPARATORS -> close(split = true)
                // "Hund:" or "Hund;" followed by more words: the mark separates word and translation.
                a.text.length > 1 && (a.text.endsWith(':') || a.text.endsWith(';')) -> {
                    current += a.copy(text = a.text.dropLast(1))
                    close(split = true)
                }
                else -> current += a
            }
        }
        close(split = false)
        return out
    }

    // --- 3. Rows -------------------------------------------------------------------------------
    private fun groupRows(cells: List<Cell>, lineH: Float): List<Row> {
        val rows = mutableListOf<Row>()
        cells.sortedBy { it.yc }.forEach { c ->
            val row = rows.lastOrNull()
            if (row != null && abs(row.yc - c.yc) <= LayoutRules.ROW_TOLERANCE * lineH) row.cells += c else rows += Row(mutableListOf(c))
        }
        return rows
    }

    // --- 4. Columns ----------------------------------------------------------------------------
    private fun findColumns(rows: List<Row>, lineH: Float): List<ClosedFloatingPointRange<Float>> {
        val table = rows.filter { it.cells.size >= 2 }.ifEmpty { rows }
        val minX = table.minOf { r -> r.cells.minOf { it.x0 } }
        val maxX = table.maxOf { r -> r.cells.maxOf { it.x1 } }
        val bucket = (lineH / 2f).coerceAtLeast(1f)
        val n = ((maxX - minX) / bucket).toInt() + 1
        val coverage = IntArray(n)
        table.forEach { r ->
            val covered = BooleanArray(n)
            r.cells.forEach { c ->
                for (b in ((c.x0 - minX) / bucket).toInt()..((c.x1 - minX) / bucket).toInt().coerceAtMost(n - 1)) covered[b] = true
            }
            covered.forEachIndexed { i, v -> if (v) coverage[i]++ }
        }
        val limit = LayoutRules.GUTTER_COVERAGE * table.size
        val ranges = mutableListOf<ClosedFloatingPointRange<Float>>()
        var start = -1
        for (i in 0..n) {
            val inColumn = i < n && coverage[i] > limit
            if (inColumn && start < 0) start = i
            if (!inColumn && start >= 0) {
                ranges += (minX + start * bucket)..(minX + i * bucket)
                start = -1
            }
        }
        return ranges.ifEmpty { listOf(minX..maxX) }
    }

    private fun columnOf(c: Cell, ranges: List<ClosedFloatingPointRange<Float>>): Int {
        val overlaps = ranges.map { r -> min(c.x1, r.endInclusive) - max(c.x0, r.start) }
        val best = overlaps.indices.maxBy { overlaps[it] }
        if (overlaps[best] > 0) return best
        return ranges.indices.minBy { i -> min(abs(c.x0 - ranges[i].start), abs(c.x0 - ranges[i].endInclusive)) }
    }

    // --- 5. Classification and clean-up --------------------------------------------------------
    private data class RawRow(val cells: Map<Int, LayoutCell>, val yc: Float, val split: Boolean, val certainty: Float = 1f)

    private fun classify(col: Int, rows: List<RawRow>): ColumnKind {
        val texts = rows.mapNotNull { it.cells[col]?.text?.trim() }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return ColumnKind.TEXT
        fun share(p: (String) -> Boolean) = texts.count(p).toFloat() / texts.size
        if (share { LayoutRules.NUMBER_ONLY.matches(it) } >= 0.8f) return ColumnKind.NUMBER
        val phonetic = share { t ->
            Phonetics.containsIpa(t) || (t.startsWith("[") && t.endsWith("]")) || (t.startsWith("/") && t.endsWith("/") && t.length > 2)
        }
        if (phonetic >= 0.6f) return ColumnKind.PHONETIC
        val words = texts.map { it.split(Regex("""\s+""")).size }.average()
        val sentences = share { LayoutRules.SENTENCE_END.containsMatchIn(it) && it.contains(' ') }
        val fill = texts.size.toFloat() / rows.size
        if ((words >= 5 && sentences >= 0.5f) || (words >= 4 && fill < 0.5f && sentences >= 0.3f)) return ColumnKind.EXAMPLE
        return ColumnKind.TEXT
    }

    private fun dropHeaders(rows: List<RawRow>, textCols: List<Int>): List<RawRow> {
        val firstTable = rows.indexOfFirst { r -> textCols.count { it in r.cells } >= 2 }.let { if (it < 0) 0 else it }
        return rows.filterIndexed { i, r ->
            val texts = r.cells.values.map { it.text.trim() }.filter { it.isNotEmpty() }
            when {
                texts.isEmpty() -> false
                // Single-cell lines above the table: title, name of the unit.
                i < firstTable && texts.size == 1 -> false
                texts.all { LayoutRules.PAGE_NUMBER.matches(it) || LayoutRules.UNIT_TITLE.matches(it) } -> false
                texts.all { t ->
                    t.lowercase().split(Regex("""[\s/–\-|]+""")).filter { it.isNotEmpty() }.all {
                        it in
                            LayoutRules.HEADER_WORDS
                    }
                } ->
                    false
                else -> true
            }
        }
    }

    /**
     * A row without anything in the first text column continues the entry above (a wrapped translation).
     * So does a row that starts lowercase and sits much closer to the row above than rows usually do.
     * Lowercase alone is not enough: many words start lowercase ("laufen", "dog").
     */
    private fun mergeContinuations(rows: List<RawRow>, firstText: Int?): List<RawRow> {
        if (firstText == null || rows.size < 2) return rows
        val pitch = median(rows.zipWithNext { a, b -> b.yc - a.yc }).coerceAtLeast(1f)
        val out = mutableListOf<RawRow>()
        rows.forEach { r ->
            val prev = out.lastOrNull()
            val leftmost = r.cells.entries.minByOrNull { it.key }?.value?.text?.trim().orEmpty()
            val noLeft = firstText !in r.cells
            val tightLowercase = leftmost.firstOrNull()?.isLowerCase() == true &&
                prev != null &&
                r.yc - prev.yc < LayoutRules.CONTINUATION_PITCH * pitch
            if (prev != null && (noLeft || tightLowercase)) {
                val merged = prev.cells.toMutableMap()
                r.cells.forEach { (col, cell) ->
                    val old = merged[col]
                    merged[col] = if (old == null) cell else LayoutCell("${old.text} ${cell.text}", (old.confidence + cell.confidence) / 2f)
                }
                out[out.lastIndex] = prev.copy(cells = merged, yc = r.yc, split = prev.split || r.split, certainty = prev.certainty * 0.85f)
            } else {
                out += r
            }
        }
        return out
    }

    private fun clean(text: String, first: Boolean): String {
        var t = Phonetics.strip(text)
        if (first) t = t.replace(LayoutRules.ROW_NUMBER_PREFIX, "")
        return t.trim().trim(*LayoutRules.SEPARATORS.flatMap { it.toList() }.toCharArray()).trim()
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
    }
}
