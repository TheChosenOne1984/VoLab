package de.volab.app.ui

import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.game.Rewards
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.progress.look
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Buchstabensalat, Paare finden, Blitzrunde, Vokabel-Garten, Sticker-Album. */
@HiltAndroidTest
class GamesTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var reviews: ReviewRepository

    @Inject lateinit var settings: SettingsRepository

    private val words = mutableMapOf<String, Long>()

    private fun seed(type: AnswerType, vararg pairs: Pair<String, String>) = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        val lang = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(lang, "Tiere")
        pairs.forEach { (s, t) -> words[s] = library.addVocab(batch, s, t) }
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, type)
        learner
    }

    private fun start() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.learn_all))
        clickText(str(R.string.learn_start))
    }

    private fun sticker(s: Sticker) = str(s.look().title)

    private fun exists(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun scramble_tapLettersInOrder_givesStarsAndStickers() {
        seed(AnswerType.SCRAMBLE, "Hund" to "dog")
        start()
        compose.waitUntilExists(str(R.string.scramble_hint))
        "dog".forEach { compose.clickByDescription(str(R.string.scramble_tile_desc, it.toString())) }
        compose.waitUntilExists(str(R.string.result_correct))
        clickText(str(R.string.action_continue))
        compose.waitUntilExists(str(R.string.summary_title))
        compose.waitUntilExists(sticker(Sticker.FIRST_ROUND))
        compose.waitUntilExists(sticker(Sticker.SCRAMBLE_FIRST))
        compose.waitUntilExists(plural(R.plurals.reward_grown, 1))
    }

    @Test
    fun match_wrongPairShakes_rightPairsFinishTheRound() {
        seed(AnswerType.MATCH, "Hund" to "dog", "Katze" to "cat")
        start()
        compose.waitUntilExists("Hund")
        compose.onNodeWithText("Hund").performClick()
        compose.onNodeWithText("cat").performClick() // wrong
        compose.waitForIdle()
        Thread.sleep(900)
        compose.onNodeWithText("Hund").performClick()
        compose.onNodeWithText("dog").performClick()
        compose.onNodeWithText("Katze").performClick()
        compose.onNodeWithText("cat").performClick()
        compose.waitUntilExists(str(R.string.match_round_done))
        clickText(str(R.string.match_finish))
        compose.waitUntilExists(str(R.string.summary_title))
        compose.waitUntilExists(plural(R.plurals.summary_correct, 1)) // "Hund" had a mistake
        compose.waitUntilExists(sticker(Sticker.MATCH_FIRST))
    }

    @Test
    fun blitz_countsRightAnswers_andShowsTheResult() {
        val answers = mapOf("Hund" to "dog", "Katze" to "cat", "Maus" to "mouse")
        seed(AnswerType.BLITZ, *answers.toList().toTypedArray())
        start()
        compose.waitUntil(8_000) { answers.keys.any(::exists) }
        val prompt = answers.keys.first(::exists)
        compose.onNodeWithText(answers.getValue(prompt)).performClick()
        compose.waitUntilExists(plural(R.plurals.blitz_score, 1))
        clickText(str(R.string.learn_end))
        compose.waitUntilExists(str(R.string.blitz_time_up))
        compose.waitUntilExists(str(R.string.blitz_new_record))
    }

    /** "Hund" is thirsty only in the direction English → German; "Katze" is not due at all. */
    private fun seedDueOnlyBackwards() {
        seed(AnswerType.FLASHCARD, "Hund" to "dog", "Katze" to "cat")
        runBlocking {
            settings.rememberStudyChoice(StudyOrder.SPACED, StudyDirection.SRC_TO_TGT, AnswerType.FLASHCARD)
            val far = Long.MAX_VALUE
            reviews.save(ReviewStateEntity(words.getValue("Hund"), Direction.SRC_TO_TGT, 2.5, 10, far, 3, 0, 4))
            reviews.save(ReviewStateEntity(words.getValue("Hund"), Direction.TGT_TO_SRC, 2.5, 10, 0, 3, 0, 4))
            reviews.save(ReviewStateEntity(words.getValue("Katze"), Direction.SRC_TO_TGT, 2.5, 10, far, 3, 0, 4))
            reviews.save(ReviewStateEntity(words.getValue("Katze"), Direction.TGT_TO_SRC, 2.5, 10, far, 3, 0, 4))
        }
    }

    @Test
    fun garden_waterStartsTheThirstyWords_inTheDirectionThatIsDue() {
        seedDueOnlyBackwards()
        launch()
        clickText("Ella")
        clickText("Englisch")
        compose.clickByDescription(str(R.string.garden_open))
        clickText("${str(R.string.garden_water)} (1)")
        // The card asks "dog" (English → German), not "Hund", and it is the only one.
        compose.waitUntilExists("dog")
        assertThat(exists("Katze")).isFalse()
        assertThat(exists(str(R.string.learn_nothing_due))).isFalse()
    }

    @Test
    fun smartReview_nothingDueHere_offersTheOtherDirection() {
        seedDueOnlyBackwards()
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.learn_all))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("learn_switch_direction").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("learn_switch_direction").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("learn_switch_direction").fetchSemanticsNodes().isEmpty() }
        clickText(str(R.string.learn_start))
        compose.waitUntilExists("dog")
        assertThat(exists(str(R.string.learn_nothing_due))).isFalse()
    }

    @Test
    fun garden_showsAFlowerForAWellKnownWord_andStickerAlbumCounts() {
        val learner = seed(AnswerType.FLASHCARD, "Hund" to "dog", "Katze" to "cat")
        runBlocking {
            reviews.save(ReviewStateEntity(words.getValue("Hund"), Direction.SRC_TO_TGT, 2.5, 38, Long.MAX_VALUE, 4, 0, 4))
            val id = reviews.startSession(learner, AnswerType.TYPED.name, 1_000)
            reviews.finishSession(id, learner, AnswerType.TYPED.name, 1_000, 2_000, 3, 1)
        }
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.stickers_open))
        compose.waitUntilExists(str(R.string.stickers_count, 2, Sticker.entries.size)) // first round + first flower
        compose.waitUntilExists(sticker(Sticker.FIRST_ROUND))
        androidx.test.espresso.Espresso.pressBack()

        clickText("Englisch")
        compose.clickByDescription(str(R.string.garden_open))
        compose.waitUntilExists(str(R.string.garden_title))
        compose.waitUntilExists(str(R.string.garden_stage_flower))
        compose.waitUntilExists("Katze")
    }

    /** Kai, Dez. 2026: a sticker the child has can be worn on the avatar; locked ones cannot. */
    @Test
    fun stickerAlbum_wearAStickerOnTheAvatar_andTakeItOff() {
        val learner = seed(AnswerType.FLASHCARD, "Hund" to "dog")
        runBlocking {
            val id = reviews.startSession(learner, AnswerType.TYPED.name, 1_000)
            reviews.finishSession(id, learner, AnswerType.TYPED.name, 1_000, 2_000, 3, 1)
        }
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.stickers_open))
        compose.waitUntilExists(str(R.string.sticker_wear_hint))

        // Locked: nothing happens.
        compose.onNodeWithTag("sticker_${Sticker.STARS_25.name}").performScrollTo().performClick()
        assertThat(exists(str(R.string.sticker_wear_question))).isFalse()

        compose.onNodeWithTag("sticker_${Sticker.FIRST_ROUND.name}").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sticker_wear_question))
        compose.onNodeWithTag("sticker_wear_confirm").performClick()
        compose.waitUntilExists(str(R.string.sticker_worn))
        assertThat(runBlocking { library.getLearner(learner)!!.badge }).isEqualTo(Sticker.FIRST_ROUND.name)

        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("avatar_badge_${Sticker.FIRST_ROUND.name}").fetchSemanticsNodes().isNotEmpty()
        }

        compose.clickByDescription(str(R.string.stickers_open))
        compose.onNodeWithTag("sticker_${Sticker.FIRST_ROUND.name}").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sticker_worn_text))
        compose.onNodeWithTag("sticker_wear_confirm").performClick()
        compose.waitUntil(5_000) { !exists(str(R.string.sticker_worn)) }
        assertThat(runBlocking { library.getLearner(learner)!!.badge }).isNull()
    }

    @Test
    fun helpButton_explainsGardenAndStickers_withMoreForParents() {
        seed(AnswerType.FLASHCARD, "Hund" to "dog")
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.stickers_open))
        compose.clickByDescription(str(R.string.help_open))
        compose.waitUntilExists(str(R.string.help_stickers_kid))
        val more = str(R.string.help_stickers_more, Rewards.MID_ROUND, Rewards.FULL_ROUND, Rewards.PERFECT_MIN)
        check(!exists(more))
        compose.onNodeWithTag("help_more").performClick()
        compose.waitUntilExists(more)
        clickText(str(R.string.action_close))
        compose.waitUntil(5_000) { !exists(str(R.string.help_stickers_kid)) }
        androidx.test.espresso.Espresso.pressBack()

        clickText("Englisch")
        compose.clickByDescription(str(R.string.garden_open))
        compose.clickByDescription(str(R.string.help_open))
        compose.waitUntilExists(str(R.string.help_garden_kid))
        compose.onNodeWithTag("help_more").performClick()
        compose.waitUntilExists(str(R.string.help_garden_more))
    }
}
