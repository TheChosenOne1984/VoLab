package de.volab.app.domain.learn

import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import kotlin.random.Random

/** Builds the list of cards for one learning session. Pure function, unit tested. */
object SessionPlanner {
    /**
     * @param vocab vocabulary in scope, in display order
     * @param states review states keyed by (vocabId, direction)
     * @param sessionSize max cards for spaced repetition (sequential/random use the whole scope)
     * @param practiceAll for spaced repetition: if nothing is due, still practise (soonest due first)
     */
    fun plan(
        vocab: List<VocabEntity>,
        states: Map<Pair<Long, Direction>, ReviewStateEntity>,
        order: StudyOrder,
        direction: StudyDirection,
        sessionSize: Int,
        now: Long,
        random: Random = Random.Default,
        practiceAll: Boolean = false,
    ): List<StudyItem> {
        val items = vocab.map { StudyItem(it, pickDirection(it.id, direction, states, now, random)) }
        return when (order) {
            StudyOrder.SEQUENTIAL -> items
            StudyOrder.RANDOM -> items.shuffled(random)
            StudyOrder.SPACED -> spaced(items, states, sessionSize, now, practiceAll)
        }
    }

    /** How many of [vocab] "Schlau wiederholen" would offer in [direction]: due or new (before the session size). */
    fun openCount(vocab: List<VocabEntity>, states: Map<Pair<Long, Direction>, ReviewStateEntity>, direction: Direction, now: Long): Int =
        vocab.count { v -> states[v.id to direction].let { it == null || it.dueAt <= now } }

    private fun spaced(
        items: List<StudyItem>,
        states: Map<Pair<Long, Direction>, ReviewStateEntity>,
        size: Int,
        now: Long,
        practiceAll: Boolean,
    ): List<StudyItem> {
        val withState = items.map { it to states[it.vocab.id to it.direction] }
        val due = withState.filter { (_, s) -> s != null && s.dueAt <= now }.sortedBy { (_, s) -> s!!.dueAt }.map { it.first }
        val new = withState.filter { (_, s) -> s == null }.map { it.first }
        val picked = (due + new).take(size)
        if (picked.isNotEmpty() || !practiceAll) return picked
        return withState.sortedBy { (_, s) -> s?.dueAt ?: Long.MIN_VALUE }.map { it.first }.take(size)
    }

    private fun pickDirection(
        vocabId: Long,
        mode: StudyDirection,
        states: Map<Pair<Long, Direction>, ReviewStateEntity>,
        now: Long,
        random: Random,
    ): Direction = when (mode) {
        StudyDirection.SRC_TO_TGT -> Direction.SRC_TO_TGT
        StudyDirection.TGT_TO_SRC -> Direction.TGT_TO_SRC
        StudyDirection.MIXED -> {
            val a = states[vocabId to Direction.SRC_TO_TGT]
            val b = states[vocabId to Direction.TGT_TO_SRC]
            val aDue = a != null && a.dueAt <= now
            val bDue = b != null && b.dueAt <= now
            when {
                // Prefer the direction that is due, then one that is new; otherwise pick randomly. Due before new,
                // so "water the garden" really reviews the thirsty direction and not a new one of the same word.
                aDue != bDue -> if (aDue) Direction.SRC_TO_TGT else Direction.TGT_TO_SRC
                (a == null) != (b == null) -> if (a == null) Direction.SRC_TO_TGT else Direction.TGT_TO_SRC
                else -> if (random.nextBoolean()) Direction.SRC_TO_TGT else Direction.TGT_TO_SRC
            }
        }
    }

    /**
     * Wrong options for multiple choice: from the same batch first, then the whole pool.
     * Options that look the same as the correct answer (case/spacing) are skipped.
     */
    fun distractors(item: StudyItem, pool: List<VocabEntity>, count: Int = 3, random: Random = Random.Default): List<String> {
        fun answerOf(v: VocabEntity) = if (item.direction == Direction.SRC_TO_TGT) v.targetText else v.sourceText
        fun key(s: String) = s.trim().lowercase()
        val taken = item.acceptedAnswers.map(::key).toMutableSet()
        val sameBatch = pool.filter { it.batchId == item.vocab.batchId && it.id != item.vocab.id }.shuffled(random)
        val others = pool.filter { it.batchId != item.vocab.batchId }.shuffled(random)
        val result = mutableListOf<String>()
        for (v in sameBatch + others) {
            if (result.size == count) break
            val a = answerOf(v)
            if (a.isBlank() || !taken.add(key(a))) continue
            result += a
        }
        return result
    }
}
