package de.volab.app.ui

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.ui.importflow.ReviewLogic
import de.volab.app.ui.importflow.ReviewRow
import org.junit.Test

class ReviewLogicTest {
    private val existing = listOf(VocabEntity(id = 1, batchId = 1, sourceText = "der Hund", targetText = "the dog", createdAt = 0))

    @Test
    fun `duplicates of existing and within the list are excluded by default`() {
        val rows = ReviewLogic.fromCandidates(
            listOf(VocabCandidate("Der Hund", "The dog!"), VocabCandidate("Katze", "cat"), VocabCandidate("katze", "Cat")),
        )
        val marked = ReviewLogic.markDuplicates(rows, existing)
        assertThat(marked.map { it.duplicate }).containsExactly(true, false, true).inOrder()
        assertThat(marked.map { it.include }).containsExactly(false, true, false).inOrder()
    }

    @Test
    fun `editing a duplicate away re-includes it`() {
        val dup = ReviewLogic.markDuplicates(ReviewLogic.fromCandidates(listOf(VocabCandidate("der Hund", "the dog"))), existing)
        val edited = listOf(dup.single().copy(target = "the hound"))
        assertThat(ReviewLogic.markDuplicates(edited, existing).single().include).isTrue()
    }

    @Test
    fun `swap moves alternatives to the new source`() {
        val swapped = ReviewLogic.swapAll(listOf(ReviewRow(0, "dog", "Hund", alternatives = "Köter")))
        assertThat(swapped.single().source).isEqualTo("Hund, Köter")
        assertThat(swapped.single().target).isEqualTo("dog")
        assertThat(swapped.single().alternatives).isEmpty()
    }

    @Test
    fun `merge joins a split entry`() {
        val rows =
            listOf(
                ReviewRow(0, "to look", "sich freuen", notes = "a"),
                ReviewRow(1, "forward to", "auf", notes = "b"),
                ReviewRow(2, "x", "y"),
            )
        val merged = ReviewLogic.mergeWithNext(rows, 0)
        assertThat(merged).hasSize(2)
        assertThat(merged[0].source).isEqualTo("to look forward to")
        assertThat(merged[0].target).isEqualTo("sich freuen auf")
        assertThat(merged[0].notes).isEqualTo("a; b")
        assertThat(ReviewLogic.mergeWithNext(rows, 2)).isEqualTo(rows)
    }

    @Test
    fun `entities only for included valid rows`() {
        val rows = listOf(ReviewRow(0, "a", "b", "c, d"), ReviewRow(1, "x", "", include = true), ReviewRow(2, "p", "q", include = false))
        val e = ReviewLogic.toEntities(rows, 7)
        assertThat(e).hasSize(1)
        assertThat(e.single().batchId).isEqualTo(7)
        assertThat(e.single().altTargets).containsExactly("c", "d")
    }

    @Test
    fun `detects swapped languages`() {
        assertThat(ReviewLogic.looksSwapped("en", "de", "de", "en")).isTrue()
        assertThat(ReviewLogic.looksSwapped("de", "en", "de", "en")).isFalse()
        assertThat(ReviewLogic.looksSwapped(null, null, "de", "en")).isFalse()
    }

    @Test
    fun `spelling suggestions are carried and applied only on request`() {
        val rows = ReviewLogic.fromCandidates(listOf(VocabCandidate("erleben", "to experiance", targetFix = "to experience")))
        assertThat(rows.single().target).isEqualTo("to experiance")
        assertThat(rows.single().hasSpellingHint).isTrue()
        val fixed = rows.single().applyFixes()
        assertThat(fixed.target).isEqualTo("to experience")
        assertThat(fixed.hasSpellingHint).isFalse()
    }

    @Test
    fun `swap moves spelling suggestions with their column`() {
        val row = ReviewRow(0, "Hund", "dgo", targetFix = "dog")
        val swapped = ReviewLogic.swapAll(listOf(row)).single()
        assertThat(swapped.source).isEqualTo("dgo")
        assertThat(swapped.sourceFix).isEqualTo("dog")
        assertThat(swapped.targetFix).isEmpty()
    }
}
