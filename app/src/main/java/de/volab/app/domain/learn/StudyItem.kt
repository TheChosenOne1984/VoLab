package de.volab.app.domain.learn

import de.volab.app.data.db.Direction
import de.volab.app.data.db.VocabEntity

data class StudyItem(val vocab: VocabEntity, val direction: Direction) {
    val prompt: String get() = if (direction == Direction.SRC_TO_TGT) vocab.sourceText else vocab.targetText

    /** Main answer shown as solution. */
    val answer: String get() = if (direction == Direction.SRC_TO_TGT) vocab.targetText else vocab.sourceText

    /** All accepted answers. Alternatives only exist for the target side. */
    val acceptedAnswers: List<String>
        get() = if (direction == Direction.SRC_TO_TGT) listOf(vocab.targetText) + vocab.altTargets else listOf(vocab.sourceText)
}
