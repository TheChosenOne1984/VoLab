package de.volab.app.ui.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.Direction
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.settings.AppSettings
import de.volab.app.domain.game.GameModes
import de.volab.app.domain.game.MatchRounds
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.learn.StudyItem
import de.volab.app.tts.Speaker
import de.volab.app.ui.learn.RewardUi
import de.volab.app.ui.learn.SessionUi
import de.volab.app.ui.learn.StudySource
import de.volab.app.ui.learn.rewardAfter
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.toIdString
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One tile of the board. [pair] links a word with its translation. */
data class MatchCell(val id: Int, val pair: Int, val text: String, val isPrompt: Boolean, val matched: Boolean = false)

data class MatchBoard(
    val round: Int,
    val rounds: Int,
    val prompts: List<MatchCell>,
    val answers: List<MatchCell>,
    val selected: Int? = null,
    /** Cells flashing red after a wrong pair. */
    val wrong: Set<Int> = emptySet(),
    val matchedTotal: Int = 0,
    val total: Int = 0,
) {
    val roundDone: Boolean get() = prompts.all { it.matched }
}

/**
 * "Paare finden". A game: it is practice and does not change the spaced-repetition plan (recognising a pair is much
 * easier than recalling a word, so it would make the plan too optimistic). The round is still saved as a session, so
 * it counts for stars, streak and stickers.
 */
@HiltViewModel
class MatchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val source: StudySource,
    private val reviews: ReviewRepository,
    private val progress: ProgressRepository,
    private val tts: Speaker,
    private val clock: Clock,
    private val sync: de.volab.app.domain.sync.SyncScheduler,
) : ViewModel() {
    val route = savedStateHandle.toRoute<LearnSessionRoute>()

    private val _ui = MutableStateFlow<SessionUi>(SessionUi.Loading)
    val ui: StateFlow<SessionUi> = _ui.asStateFlow()

    private val _board = MutableStateFlow<MatchBoard?>(null)
    val board: StateFlow<MatchBoard?> = _board.asStateFlow()

    private lateinit var language: LanguageEntity
    private lateinit var settings: AppSettings
    private var rounds: List<List<StudyItem>> = emptyList()
    private var roundIndex = 0
    private val mistakes = mutableSetOf<Long>()
    private val matched = mutableSetOf<Long>()
    private var sessionId = 0L
    private var startedAt = 0L
    private var stickersBefore: Set<Sticker> = emptySet()
    private var busy = false

    init {
        viewModelScope.launch { load(route.practiceAll) }
    }

    fun practiceAnyway() = viewModelScope.launch { load(practiceAll = true) }

    private suspend fun load(practiceAll: Boolean) {
        when (val r = source.load(route, practiceAll)) {
            StudySource.Result.Empty -> _ui.value = SessionUi.Empty
            StudySource.Result.NothingDue -> _ui.value = SessionUi.NothingDue
            is StudySource.Result.Ready -> {
                language = r.language
                settings = r.settings
                rounds = MatchRounds.build(r.items)
                stickersBefore = progress.stickers(language.learnerId)
                startedAt = clock.now()
                sessionId = reviews.startSession(language.learnerId, GameModes.MATCH, startedAt)
                roundIndex = 0
                showRound()
            }
        }
    }

    private fun showRound() {
        val items = rounds[roundIndex]
        val prompts = items.mapIndexed { i, it -> MatchCell(id = i, pair = i, text = it.prompt, isPrompt = true) }.shuffled()
        val answers = items.mapIndexed { i, it -> MatchCell(id = 100 + i, pair = i, text = it.answer, isPrompt = false) }.shuffled()
        val before = _board.value
        _board.value = MatchBoard(
            round = roundIndex + 1,
            rounds = rounds.size,
            prompts = prompts,
            answers = answers,
            matchedTotal = before?.matchedTotal ?: 0,
            total = rounds.sumOf { it.size },
        )
        _ui.value = SessionUi.Playing
    }

    fun tap(cellId: Int) {
        val b = _board.value ?: return
        if (busy || b.roundDone) return
        val cell = (b.prompts + b.answers).first { it.id == cellId }
        if (cell.matched) return
        val sel = b.selected?.let { id -> (b.prompts + b.answers).first { it.id == id } }
        when {
            sel == null || sel.isPrompt == cell.isPrompt -> _board.value = b.copy(selected = cell.id, wrong = emptySet())
            sel.pair == cell.pair -> {
                fun List<MatchCell>.mark() = map { if (it.pair == cell.pair) it.copy(matched = true) else it }
                _board.value =
                    b.copy(prompts = b.prompts.mark(), answers = b.answers.mark(), selected = null, matchedTotal = b.matchedTotal + 1)
                matched += rounds[roundIndex][cell.pair].vocab.id
                if (settings.ttsAutoPlay) speakAnswer(cell.pair)
            }
            else -> {
                val item = rounds[roundIndex][(if (sel.isPrompt) sel else cell).pair]
                mistakes += item.vocab.id
                busy = true
                _board.value = b.copy(selected = null, wrong = setOf(sel.id, cell.id))
                viewModelScope.launch {
                    delay(WRONG_FLASH_MS)
                    _board.value = _board.value?.copy(wrong = emptySet())
                    busy = false
                }
            }
        }
    }

    private fun speakAnswer(pair: Int) {
        val item = rounds[roundIndex][pair]
        val locale = if (item.direction == Direction.SRC_TO_TGT) language.targetLocale else language.sourceLocale
        viewModelScope.launch { tts.speak(item.answer, locale, settings.ttsRate) }
    }

    fun nextRound() {
        if (_board.value?.roundDone != true) return
        if (roundIndex + 1 < rounds.size) {
            roundIndex++
            showRound()
        } else {
            finish()
        }
    }

    fun finish() = viewModelScope.launch {
        tts.stop()
        // Counted: pairs found without a mistake vs. words with a mistake. Ending early counts what was played.
        val wrongItems = rounds.flatten().filter { it.vocab.id in mistakes }
        val correct = (matched - mistakes).size
        var reward: RewardUi? = null
        if (sessionId != 0L && correct + wrongItems.size > 0) {
            reviews.finishSession(sessionId, language.learnerId, GameModes.MATCH, startedAt, clock.now(), correct, wrongItems.size)
            sync.request(language.learnerId)
            reward = progress.rewardAfter(language.learnerId, GameModes.MATCH, correct, wrongItems.size, stickersBefore)
        }
        _ui.value = SessionUi.Summary(correct, wrongItems, reward)
    }

    fun repeatMistakesRoute(): LearnSessionRoute? {
        val s = _ui.value as? SessionUi.Summary ?: return null
        if (s.wrong.isEmpty()) return null
        return route.copy(vocabIds = s.wrong.map { it.vocab.id }.toIdString(), practiceAll = true)
    }

    override fun onCleared() {
        tts.stop()
    }

    private companion object {
        const val WRONG_FLASH_MS = 700L
    }
}
