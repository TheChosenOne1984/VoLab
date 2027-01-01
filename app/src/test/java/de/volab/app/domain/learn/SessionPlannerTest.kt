package de.volab.app.domain.learn

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import kotlin.random.Random
import org.junit.Test

class SessionPlannerTest {
    private val now = 10_000L
    private val vocab = (1L..10L).map {
        VocabEntity(
            id = it,
            batchId = if (it <=
                5
            ) {
                1
            } else {
                2
            },
            sourceText = "s$it",
            targetText = "t$it",
            createdAt = it,
        )
    }

    private fun state(id: Long, due: Long, dir: Direction = Direction.SRC_TO_TGT) = ReviewStateEntity(id, dir, 2.5, 1, due, 1, 0, 4)

    @Test
    fun `sequential keeps order and uses whole scope`() {
        val plan = SessionPlanner.plan(vocab, emptyMap(), StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, 3, now)
        assertThat(plan.map { it.vocab.id }).isEqualTo((1L..10L).toList())
    }

    @Test
    fun `random is a permutation`() {
        val plan = SessionPlanner.plan(vocab, emptyMap(), StudyOrder.RANDOM, StudyDirection.SRC_TO_TGT, 3, now, Random(1))
        assertThat(plan.map { it.vocab.id }).containsExactlyElementsIn(1L..10L)
    }

    @Test
    fun `spaced takes due items first (oldest first), then new, up to session size`() {
        val states = mapOf(
            (3L to Direction.SRC_TO_TGT) to state(3, now - 10),
            (5L to Direction.SRC_TO_TGT) to state(5, now - 100),
            (7L to Direction.SRC_TO_TGT) to state(7, now + 1000), // not due
        )
        val plan = SessionPlanner.plan(vocab, states, StudyOrder.SPACED, StudyDirection.SRC_TO_TGT, 4, now)
        assertThat(plan.map { it.vocab.id }).containsExactly(5L, 3L, 1L, 2L).inOrder()
    }

    @Test
    fun `spaced is empty when nothing is due or new, unless practiceAll`() {
        val states = vocab.associate { (it.id to Direction.SRC_TO_TGT) to state(it.id, now + it.id) }
        assertThat(SessionPlanner.plan(vocab, states, StudyOrder.SPACED, StudyDirection.SRC_TO_TGT, 5, now)).isEmpty()
        val all = SessionPlanner.plan(vocab, states, StudyOrder.SPACED, StudyDirection.SRC_TO_TGT, 5, now, practiceAll = true)
        assertThat(all.map { it.vocab.id }).containsExactly(1L, 2L, 3L, 4L, 5L).inOrder()
    }

    @Test
    fun `mixed direction prefers the due direction`() {
        val states = mapOf(
            (1L to Direction.SRC_TO_TGT) to state(1, now + 1000),
            (1L to Direction.TGT_TO_SRC) to state(1, now - 1, Direction.TGT_TO_SRC),
        )
        val plan = SessionPlanner.plan(vocab.take(1), states, StudyOrder.SEQUENTIAL, StudyDirection.MIXED, 5, now)
        assertThat(plan.single().direction).isEqualTo(Direction.TGT_TO_SRC)
    }

    @Test
    fun `mixed direction prefers a due direction over a new one`() {
        val states = mapOf((1L to Direction.TGT_TO_SRC) to state(1, now - 1, Direction.TGT_TO_SRC))
        val plan = SessionPlanner.plan(vocab.take(1), states, StudyOrder.SPACED, StudyDirection.MIXED, 5, now)
        assertThat(plan.single().direction).isEqualTo(Direction.TGT_TO_SRC)
    }

    @Test
    fun `mixed direction still takes the new direction when the other is not due`() {
        val states = mapOf((1L to Direction.TGT_TO_SRC) to state(1, now + 1000, Direction.TGT_TO_SRC))
        val plan = SessionPlanner.plan(vocab.take(1), states, StudyOrder.SPACED, StudyDirection.MIXED, 5, now)
        assertThat(plan.single().direction).isEqualTo(Direction.SRC_TO_TGT)
    }

    @Test
    fun `open count per direction is due plus new`() {
        val states = vocab.flatMap { v ->
            listOf(
                (v.id to Direction.SRC_TO_TGT) to state(v.id, now + 1000),
                (v.id to Direction.TGT_TO_SRC) to state(v.id, if (v.id <= 3) now - 1 else now + 1000, Direction.TGT_TO_SRC),
            )
        }.toMap() - (10L to Direction.SRC_TO_TGT)
        assertThat(SessionPlanner.openCount(vocab, states, Direction.SRC_TO_TGT, now)).isEqualTo(1) // word 10 is new
        assertThat(SessionPlanner.openCount(vocab, states, Direction.TGT_TO_SRC, now)).isEqualTo(3)
    }

    @Test
    fun `study item exposes prompt and accepted answers per direction`() {
        val v = VocabEntity(id = 1, batchId = 1, sourceText = "groß", targetText = "big", altTargets = listOf("large"), createdAt = 0)
        assertThat(StudyItem(v, Direction.SRC_TO_TGT).acceptedAnswers).containsExactly("big", "large")
        assertThat(StudyItem(v, Direction.TGT_TO_SRC).prompt).isEqualTo("big")
        assertThat(StudyItem(v, Direction.TGT_TO_SRC).acceptedAnswers).containsExactly("groß")
    }

    @Test
    fun `distractors come from same batch first and exclude the answer`() {
        val item = StudyItem(vocab[0], Direction.SRC_TO_TGT)
        val d = SessionPlanner.distractors(item, vocab, 3, Random(2))
        assertThat(d).hasSize(3)
        assertThat(d).doesNotContain("t1")
        assertThat(d.all { it in listOf("t2", "t3", "t4", "t5") }).isTrue()
    }

    @Test
    fun `distractors skip look-alikes and may be fewer than requested`() {
        val pool = listOf(
            VocabEntity(id = 1, batchId = 1, sourceText = "a", targetText = "Dog", createdAt = 0),
            VocabEntity(id = 2, batchId = 1, sourceText = "b", targetText = "dog ", createdAt = 0),
            VocabEntity(id = 3, batchId = 1, sourceText = "c", targetText = "cat", createdAt = 0),
        )
        val d = SessionPlanner.distractors(StudyItem(pool[0], Direction.SRC_TO_TGT), pool, 3)
        assertThat(d).containsExactly("cat")
    }
}
