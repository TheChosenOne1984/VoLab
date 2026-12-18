package de.volab.app.duel

import de.volab.app.data.settings.DuelHistory
import de.volab.app.data.settings.DuelHistoryEntry
import de.volab.app.data.settings.DuelOutcome
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.game.PlayerStats
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class DuelContentTest {
    private val words =
        listOf(
            DuelVocab("Hund", "dog"),
            DuelVocab("Katze", "cat"),
            DuelVocab("hund ", "Dog"),
            DuelVocab("", "x"),
            DuelVocab("Baum", "tree"),
        )

    @Test
    fun pickDropsDuplicatesAndEmptyAndCaps() {
        assertEquals(3, DuelContent.pick(words, null, Random(1)).size)
        assertEquals(2, DuelContent.pick(words, 2, Random(1)).size)
    }

    @Test
    fun savingSkipsWhatTheLanguageHasAndTurnsAround() {
        val game = listOf(DuelVocab("Hund", "dog", listOf("hound")), DuelVocab("Katze", "cat"))
        assertEquals(listOf(DuelVocab("Katze", "cat")), DuelContent.toSave(game, swapped = false, existing = listOf("hund" to "DOG")))
        // The guest's language is English → German: texts are turned around, alternatives dropped.
        assertEquals(
            listOf(DuelVocab("dog", "Hund"), DuelVocab("cat", "Katze")),
            DuelContent.toSave(game, swapped = true, existing = emptyList()),
        )
        assertEquals(1, DuelContent.toSave(game + game, swapped = false, existing = listOf("Hund" to "dog")).size)
    }

    @Test
    fun missedWordsAndOutcome() {
        val result = DuelResult(DuelModeKind.QUICK, HOST, listOf(PlayerStats(score = 3), PlayerStats(score = 1, missed = listOf(2, 0))))
        assertEquals(listOf(words[0], words[2]), DuelContent.missedWords(result, GUEST, words))
        assertEquals(DuelOutcome.WON, DuelContent.outcome(result, HOST))
        assertEquals(DuelOutcome.LOST, DuelContent.outcome(result, GUEST))
        assertEquals(DuelOutcome.DRAW, DuelContent.outcome(result.copy(winner = null), GUEST))
        assertEquals(DuelOutcome.TEAM_WON, DuelContent.outcome(result.copy(mode = DuelModeKind.COOP, coopSuccess = true), GUEST))
    }

    @Test
    fun historyKeepsAtMostFiftyAndSurvivesGarbage() {
        val entry = DuelHistoryEntry(1, 0, "Tab", DuelModeKind.TUG, 5, 3, DuelOutcome.WON)
        val encoded = DuelHistory.encode(List(80) { entry })
        assertEquals(DuelHistory.MAX, DuelHistory.decode(encoded).size)
        assertEquals(emptyList<DuelHistoryEntry>(), DuelHistory.decode("{broken"))
    }
}
