package de.volab.app.ui.learn

import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.learn.SessionPlanner
import de.volab.app.domain.learn.StudyItem
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.toIdList
import javax.inject.Inject

/** Loads the words for a [LearnSessionRoute] – shared by the learning session and the games. */
class StudySource @Inject constructor(
    private val library: LibraryRepository,
    private val reviews: ReviewRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: Clock,
) {
    sealed interface Result {
        data object Empty : Result

        data object NothingDue : Result

        /** [pool]: all words of the language (for wrong answer options). */
        data class Ready(val language: LanguageEntity, val settings: AppSettings, val pool: List<VocabEntity>, val items: List<StudyItem>) :
            Result
    }

    suspend fun load(route: LearnSessionRoute, practiceAll: Boolean, sessionSize: Int? = null): Result {
        val language = library.getLanguage(route.languageId) ?: return Result.Empty
        val settings = settingsRepo.current()
        val pool = library.getVocabForLanguage(language.id)
        val restrict = route.vocabIds.toIdList().toSet()
        val vocab = if (restrict.isNotEmpty()) pool.filter { it.id in restrict } else library.getVocabForBatches(route.batchIds.toIdList())
        if (vocab.isEmpty()) return Result.Empty
        val states = reviews.statesFor(vocab.map { it.id }).associateBy { it.vocabId to it.direction }
        val items = SessionPlanner.plan(
            vocab = vocab,
            states = states,
            order = StudyOrder.valueOf(route.order),
            direction = StudyDirection.valueOf(route.direction),
            sessionSize = sessionSize ?: settings.sessionSize,
            now = clock.now(),
            practiceAll = practiceAll,
        )
        return if (items.isEmpty()) Result.NothingDue else Result.Ready(language, settings, pool, items)
    }
}
