package de.volab.app.ui.importflow

import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.domain.match.AnswerMatcher

data class ReviewRow(
    val key: Int,
    val source: String,
    val target: String,
    /** Comma-separated in the editor. */
    val alternatives: String = "",
    val notes: String = "",
    val duplicate: Boolean = false,
    val include: Boolean = true,
    /** AI spelling suggestion for [source] / [target] ("" = none). Shown, never applied automatically. */
    val sourceFix: String = "",
    val targetFix: String = "",
    /** Offline recognition is unsure about this row (highlighted). Cleared once the row is edited. */
    val lowConfidence: Boolean = false,
) {
    val hasSpellingHint get() = sourceFix.isNotEmpty() || targetFix.isNotEmpty()

    fun applyFixes() = copy(
        source = sourceFix.ifEmpty { source },
        target = targetFix.ifEmpty { target },
        sourceFix = "",
        targetFix = "",
    )

    val isValid get() = source.isNotBlank() && target.isNotBlank()

    fun alternativeList() = alternatives.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
}

/** Pure functions behind the review screen (unit tested). */
object ReviewLogic {
    private val normalizer = AnswerMatcher(ignoreArticles = false)

    fun fromCandidates(candidates: List<VocabCandidate>, startKey: Int = 0) = candidates.mapIndexed { i, c ->
        ReviewRow(
            key = startKey + i,
            source = c.source,
            target = c.target,
            alternatives = c.alternatives.joinToString(", "),
            notes = c.notes,
            sourceFix = c.sourceFix,
            targetFix = c.targetFix,
        )
    }

    fun fromScored(scored: List<de.volab.app.domain.offline.ScoredCandidate>) =
        fromCandidates(scored.map { it.candidate }).zip(scored) { row, s -> row.copy(lowConfidence = s.lowConfidence) }

    private fun key(source: String, target: String) = normalizer.normalize(source, "und") + "\u0000" + normalizer.normalize(target, "und")

    /**
     * Marks rows that already exist in [existing] or earlier in the list. Duplicates are
     * excluded by default (the user can still include them).
     */
    fun markDuplicates(rows: List<ReviewRow>, existing: List<VocabEntity>): List<ReviewRow> {
        val seen = existing.map { key(it.sourceText, it.targetText) }.toMutableSet()
        return rows.map { r ->
            val k = key(r.source, r.target)
            val dup = !seen.add(k)
            when {
                dup && !r.duplicate -> r.copy(duplicate = true, include = false)
                !dup && r.duplicate -> r.copy(duplicate = false, include = true)
                else -> r
            }
        }
    }

    /** Swaps the columns. Alternatives belong to the target side, so they join the new source. */
    fun swapAll(rows: List<ReviewRow>) = rows.map { r ->
        val newSource = (listOf(r.target) + r.alternativeList()).joinToString(", ")
        r.copy(
            source = newSource,
            target = r.source,
            alternatives = "",
            // The old target fix only fits the new source if no alternatives were appended to it.
            sourceFix = if (r.alternativeList().isEmpty()) r.targetFix else "",
            targetFix = r.sourceFix,
        )
    }

    /** Merges row [index] with the next one (e.g. an entry that was split over two lines). */
    fun mergeWithNext(rows: List<ReviewRow>, index: Int): List<ReviewRow> {
        if (index !in 0 until rows.lastIndex) return rows
        val a = rows[index]
        val b = rows[index + 1]
        val merged = a.copy(
            source = listOf(a.source, b.source).filter { it.isNotBlank() }.joinToString(" "),
            target = listOf(a.target, b.target).filter { it.isNotBlank() }.joinToString(" "),
            alternatives = (a.alternativeList() + b.alternativeList()).distinct().joinToString(", "),
            notes = listOf(a.notes, b.notes).filter { it.isNotBlank() }.joinToString("; "),
            sourceFix = "",
            targetFix = "",
        )
        return rows.toMutableList().apply {
            set(index, merged)
            removeAt(index + 1)
        }
    }

    fun toEntities(rows: List<ReviewRow>, batchId: Long): List<VocabEntity> = rows.filter { it.include && it.isValid }.map {
        VocabEntity(
            batchId = batchId,
            sourceText = it.source.trim(),
            targetText = it.target.trim(),
            altTargets = it.alternativeList(),
            notes = it.notes.trim(),
            createdAt = 0,
        )
    }

    /** True if the AI detected the languages the other way round than the language pair. */
    fun looksSwapped(detectedSource: String?, detectedTarget: String?, pairSource: String, pairTarget: String): Boolean {
        fun lang(t: String?) = t?.substringBefore('-')?.lowercase()
        return lang(detectedSource) == lang(pairTarget) && lang(detectedTarget) == lang(pairSource) && pairSource != pairTarget
    }
}
