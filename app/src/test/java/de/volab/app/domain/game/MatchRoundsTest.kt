package de.volab.app.domain.game

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.Direction
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.learn.StudyItem
import org.junit.Test

class MatchRoundsTest {
    private fun item(id: Long, src: String, tgt: String, dir: Direction = Direction.SRC_TO_TGT) =
        StudyItem(VocabEntity(id = id, batchId = 1, sourceText = src, targetText = tgt, createdAt = 0), dir)

    @Test fun splitsIntoRoundsOfSix() {
        val rounds = MatchRounds.build((1L..14L).map { item(it, "w$it", "t$it") })
        assertThat(rounds.map { it.size }).containsExactly(6, 6, 2).inOrder()
    }

    @Test fun samePromptOrAnswer_goesToAnotherRound() {
        val rounds = MatchRounds.build(listOf(item(1, "Bank", "bank"), item(2, "Bank", "bench"), item(3, "Ufer", "bank")))
        rounds.forEach { r -> assertThat(r.map { it.prompt.lowercase() }.distinct()).hasSize(r.size) }
        rounds.forEach { r -> assertThat(r.map { it.answer.lowercase() }.distinct()).hasSize(r.size) }
        assertThat(rounds.flatten()).hasSize(3)
    }

    @Test fun eachWordOnlyOnce() {
        val rounds = MatchRounds.build(listOf(item(1, "Hund", "dog"), item(1, "Hund", "dog", Direction.TGT_TO_SRC)))
        assertThat(rounds.flatten()).hasSize(1)
    }
}
