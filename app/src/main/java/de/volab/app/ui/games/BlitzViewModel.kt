package de.volab.app.ui.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.domain.game.GameModes
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.learn.SessionPlanner
import de.volab.app.domain.learn.StudyItem
import de.volab.app.ui.learn.RewardUi
import de.volab.app.ui.learn.SessionUi
import de.volab.app.ui.learn.StudySource
import de.volab.app.ui.learn.rewardAfter
import de.volab.app.ui.nav.LearnSessionRoute
import javax.inject.Inject
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BlitzQuestion(val item: StudyItem, val options: List<String>, val chosen: String? = null) {
    val answered: Boolean get() = chosen != null
    fun isRight(option: String) = item.acceptedAnswers.any { it.trim().equals(option.trim(), ignoreCase = true) }
}

data class BlitzState(
    /** 3, 2, 1, 0 = "Los!" – then null while playing. */
    val countdown: Int? = 3,
    val question: BlitzQuestion? = null,
    val score: Int = 0,
    val wrong: Int = 0,
    val timeLeftMs: Long = BlitzViewModel.DURATION_MS,
    val paused: Boolean = false,
    val best: Int = 0,
)

data class BlitzResult(val score: Int, val previousBest: Int, val newRecord: Boolean, val missed: List<StudyItem>, val reward: RewardUi?)

/**
 * "Blitzrunde": 60 seconds of quick multiple choice, against your own record only. Like all games it is practice and
 * does not change the spaced-repetition plan (guessing under time pressure says little about what is known).
 */
@HiltViewModel
class BlitzViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val source: StudySource,
    private val reviews: ReviewRepository,
    private val progress: ProgressRepository,
    private val clock: Clock,
    private val sync: de.volab.app.domain.sync.SyncScheduler,
) : ViewModel() {
    val route = savedStateHandle.toRoute<LearnSessionRoute>()

    private val _ui = MutableStateFlow<SessionUi>(SessionUi.Loading)
    val ui: StateFlow<SessionUi> = _ui.asStateFlow()

    private val _state = MutableStateFlow(BlitzState())
    val state: StateFlow<BlitzState> = _state.asStateFlow()

    private val _result = MutableStateFlow<BlitzResult?>(null)
    val result: StateFlow<BlitzResult?> = _result.asStateFlow()

    /** Fewer than two different answers: no wrong options possible. */
    private val _tooFew = MutableStateFlow(false)
    val tooFew: StateFlow<Boolean> = _tooFew.asStateFlow()

    private lateinit var language: LanguageEntity
    private var pool: List<VocabEntity> = emptyList()
    private var items: List<StudyItem> = emptyList()
    private var next = 0
    private val missed = mutableListOf<StudyItem>()
    private var sessionId = 0L
    private var startedAt = 0L
    private var stickersBefore: Set<Sticker> = emptySet()
    private var timerJob: Job? = null
    private var finished = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        // All chosen words, in random order; the round loops over them until time is up.
        when (val r = source.load(route, practiceAll = true, sessionSize = Int.MAX_VALUE)) {
            StudySource.Result.Empty, StudySource.Result.NothingDue -> _ui.value = SessionUi.Empty
            is StudySource.Result.Ready -> {
                language = r.language
                pool = r.pool
                items = r.items.shuffled()
                if (items.none { SessionPlanner.distractors(it, pool, count = 1).isNotEmpty() }) {
                    _tooFew.value = true
                    _ui.value = SessionUi.Empty
                    return
                }
                val stats = progress.stats(language.learnerId)
                stickersBefore = progress.stickers(language.learnerId)
                _state.value = BlitzState(best = stats.bestBlitz)
                _ui.value = SessionUi.Playing
                countdown()
            }
        }
    }

    private suspend fun countdown() {
        var n = 3
        while (n >= 0) {
            if (finished) return
            _state.value = _state.value.copy(countdown = n)
            delay(COUNTDOWN_STEP_MS)
            n--
            if (_state.value.paused) {
                // Left the app during the countdown: wait, then count down from the start again (audit L18).
                while (_state.value.paused && !finished) delay(TICK_MS)
                n = 3
            }
        }
        if (finished) return
        startedAt = clock.now()
        sessionId = reviews.startSession(language.learnerId, GameModes.BLITZ, startedAt)
        _state.value = _state.value.copy(countdown = null, question = nextQuestion())
        startTimer()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            var mark = TimeSource.Monotonic.markNow()
            while (_state.value.timeLeftMs > 0) {
                delay(TICK_MS)
                val elapsed = mark.elapsedNow().inWholeMilliseconds
                mark = TimeSource.Monotonic.markNow()
                if (!_state.value.paused) {
                    _state.value =
                        _state.value.copy(timeLeftMs = (_state.value.timeLeftMs - elapsed).coerceAtLeast(0))
                }
            }
            finish()
        }
    }

    private fun nextQuestion(): BlitzQuestion {
        repeat(items.size) {
            val item = items[next % items.size]
            next++
            if (next % items.size == 0) items = items.shuffled()
            val wrong = SessionPlanner.distractors(item, pool)
            if (wrong.isNotEmpty()) return BlitzQuestion(item, (wrong + item.answer).shuffled())
        }
        error("no question possible") // excluded in load()
    }

    fun choose(option: String) {
        val s = _state.value
        val q = s.question ?: return
        if (q.answered || s.paused || finished) return
        val right = q.isRight(option)
        if (!right) missed += q.item
        _state.value = s.copy(
            question = q.copy(chosen = option),
            score = s.score + if (right) 1 else 0,
            wrong = s.wrong + if (right) 0 else 1,
        )
        viewModelScope.launch {
            delay(if (right) RIGHT_FEEDBACK_MS else WRONG_FEEDBACK_MS)
            if (!finished) _state.value = _state.value.copy(question = nextQuestion())
        }
    }

    fun pause() {
        // Also during the countdown: the countdown waits until play resumes (audit L18).
        if (!finished) _state.value = _state.value.copy(paused = true)
    }

    /** Back in the app: a countdown that was stopped by leaving the app goes on by itself. */
    fun onVisible() {
        if (_state.value.countdown != null) resume()
    }

    fun resume() {
        _state.value = _state.value.copy(paused = false)
    }

    fun finish() = viewModelScope.launch {
        if (finished) return@launch
        finished = true
        timerJob?.cancel()
        val s = _state.value
        var reward: RewardUi? = null
        if (sessionId != 0L && s.score + s.wrong > 0) {
            reviews.finishSession(sessionId, language.learnerId, GameModes.BLITZ, startedAt, clock.now(), s.score, s.wrong)
            sync.request(language.learnerId)
            reward = progress.rewardAfter(language.learnerId, GameModes.BLITZ, s.score, s.wrong, stickersBefore)
        }
        _result.value = BlitzResult(
            score = s.score,
            previousBest = s.best,
            newRecord = s.score > s.best && s.score > 0,
            missed = missed.distinctBy { it.vocab.id },
            reward = reward,
        )
        _ui.value = SessionUi.Summary(s.score, missed, reward)
    }

    companion object {
        const val DURATION_MS = 60_000L
        private const val TICK_MS = 100L
        private const val COUNTDOWN_STEP_MS = 700L
        private const val RIGHT_FEEDBACK_MS = 250L
        private const val WRONG_FEEDBACK_MS = 800L
    }
}
