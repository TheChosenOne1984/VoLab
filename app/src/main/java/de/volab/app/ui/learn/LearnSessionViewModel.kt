package de.volab.app.ui.learn

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.Direction
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.game.Garden
import de.volab.app.domain.game.Scramble
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.learn.SessionPlanner
import de.volab.app.domain.learn.StudyItem
import de.volab.app.domain.match.AnswerMatcher
import de.volab.app.domain.match.MatchQuality
import de.volab.app.domain.srs.Grade
import de.volab.app.domain.srs.Sm2Scheduler
import de.volab.app.domain.srs.SrsScheduler
import de.volab.app.speech.AnswerListener
import de.volab.app.speech.RecognizerKind
import de.volab.app.speech.SpeechResult
import de.volab.app.tts.Speaker
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.toIdString
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Phase {
    data object Asking : Phase

    /** Flashcard: answer shown, waiting for self-grade. */
    data object Revealed : Phase

    data class Checked(val quality: MatchQuality, val given: String?, val overridden: Boolean = false) : Phase {
        val countsAsCorrect get() = overridden || quality != MatchQuality.WRONG
    }
}

sealed interface SpeechUi {
    data object Idle : SpeechUi

    data class Listening(val cloud: Boolean) : SpeechUi

    data object NothingHeard : SpeechUi

    data object LocalUnavailable : SpeechUi

    /** [tag]: the language whose on-device pack is missing, for the "get it" button. */
    data class LanguagePackMissing(val tag: String) : SpeechUi

    data object NoRecognizer : SpeechUi

    data object NeedsPermission : SpeechUi

    data class Failed(val code: Int) : SpeechUi
}

/** Hands-free mode (AnswerType.LISTEN): what the automatic loop is doing right now. */
sealed interface AutoStep {
    data object Speaking : AutoStep

    data class Listening(val cloud: Boolean) : AutoStep

    /** Result is shown; on a wrong answer the correct one is read aloud before moving on. */
    data object ShowingResult : AutoStep

    /** Stopped by the user, by leaving the app, or because nothing was heard twice. */
    data class Paused(val nothingHeard: Boolean = false) : AutoStep
}

data class CardUi(
    val item: StudyItem,
    val index: Int,
    val total: Int,
    val answerType: AnswerType,
    val options: List<String> = emptyList(),
    val chosen: String? = null,
    val phase: Phase = Phase.Asking,
    val speech: SpeechUi = SpeechUi.Idle,
    val lastHeardCloud: Boolean = false,
    /** Speech mode: the child switched to typing for this card. */
    val typedFallback: Boolean = false,
    /** Only in hands-free mode. */
    val auto: AutoStep? = null,
    /** Buchstabensalat: the shuffled letters. */
    val tiles: List<Char> = emptyList(),
)

sealed interface SessionUi {
    data object Loading : SessionUi

    data object NothingDue : SessionUi

    data object Empty : SessionUi

    /** Games: the round is running (the game keeps its own board state). */
    data object Playing : SessionUi

    data class Card(val card: CardUi, val language: LanguageEntity) : SessionUi

    data class Summary(val correct: Int, val wrong: List<StudyItem>, val reward: RewardUi? = null) : SessionUi
}

@HiltViewModel
class LearnSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val source: StudySource,
    private val reviews: ReviewRepository,
    private val progress: ProgressRepository,
    private val tts: Speaker,
    private val speech: AnswerListener,
    private val clock: Clock,
    private val sync: de.volab.app.domain.sync.SyncScheduler,
) : ViewModel() {
    val route = savedStateHandle.toRoute<LearnSessionRoute>()
    private val scheduler: SrsScheduler = Sm2Scheduler()
    private val answerType = AnswerType.valueOf(route.answerType)

    private val _ui = MutableStateFlow<SessionUi>(SessionUi.Loading)
    val ui: StateFlow<SessionUi> = _ui.asStateFlow()

    private lateinit var language: LanguageEntity
    private lateinit var settings: AppSettings
    private lateinit var matcher: AnswerMatcher
    private var items: List<StudyItem> = emptyList()
    private var pool: List<VocabEntity> = emptyList()
    private var index = 0
    private var correct = 0
    private val wrong = mutableListOf<StudyItem>()
    private var sessionId = 0L
    private var startedAt = 0L
    private var listenJob: Job? = null
    private var stickersBefore: Set<Sticker> = emptySet()
    private var grown = 0
    private var autoJob: Job? = null

    /** Speech recognition is not usable on this device: hands-free cards fall back to typing. */
    private var speechBroken = false

    init {
        viewModelScope.launch { load(practiceAll = route.practiceAll) }
    }

    private suspend fun load(practiceAll: Boolean) {
        when (val r = source.load(route, practiceAll)) {
            StudySource.Result.Empty -> _ui.value = SessionUi.Empty
            StudySource.Result.NothingDue -> _ui.value = SessionUi.NothingDue
            is StudySource.Result.Ready -> {
                language = r.language
                settings = r.settings
                matcher = AnswerMatcher(ignoreArticles = settings.ignoreArticles)
                pool = r.pool
                items = r.items
                stickersBefore = progress.stickers(language.learnerId)
                startedAt = clock.now()
                sessionId = reviews.startSession(language.learnerId, answerType.name, startedAt)
                index = 0
                showCard()
            }
        }
    }

    fun practiceAnyway() = viewModelScope.launch { load(practiceAll = true) }

    private fun showCard() {
        val item = items[index]
        var type = answerType
        var options = emptyList<String>()
        if (type == AnswerType.MULTIPLE_CHOICE) {
            val distractors = SessionPlanner.distractors(item, pool)
            if (distractors.isEmpty()) type = AnswerType.FLASHCARD else options = (distractors + item.answer).shuffled()
        }
        var tiles = emptyList<Char>()
        if (type == AnswerType.SCRAMBLE) {
            // Very short or long answers make no good puzzle: type those.
            if (Scramble.suitable(item.answer)) tiles = Scramble.tiles(item.answer) else type = AnswerType.TYPED
        }
        val handsFree = type == AnswerType.LISTEN
        _ui.value = SessionUi.Card(
            CardUi(item, index, items.size, type, options, typedFallback = handsFree && speechBroken, tiles = tiles),
            language,
        )
        when {
            handsFree && !speechBroken -> startAuto()
            settings.ttsAutoPlay || type == AnswerType.SPEECH -> speakPrompt()
        }
    }

    // --- Hands-free ("Hören & sprechen") ---------------------------------------------------
    private fun startAuto() {
        autoJob?.cancel()
        autoJob = viewModelScope.launch { runAutoCard() }
    }

    private suspend fun runAutoCard() {
        val c = card() ?: return
        (c.phase as? Phase.Checked)?.let { return finishAutoCard(it) }
        update { it.copy(auto = AutoStep.Speaking, speech = SpeechUi.Idle) }
        tts.speakAndWait(c.item.prompt, promptLocale(c.item), settings.ttsRate)
        // Let the speaker go quiet so the microphone doesn't pick up the end of the prompt.
        delay(AUTO_AFTER_SPEECH_MS)
        repeat(AUTO_LISTEN_ATTEMPTS) {
            val cloud = settings.cloudSpeechAllowed && !speech.onDeviceAvailable()
            update { it.copy(auto = AutoStep.Listening(cloud), speech = SpeechUi.Listening(cloud)) }
            when (val r = speech.listen(answerLocale(c.item), settings.cloudSpeechAllowed)) {
                is SpeechResult.Heard -> {
                    val result = matcher.match(r.alternatives, c.item.acceptedAnswers, answerLocale(c.item))
                    val phase = Phase.Checked(result.quality, result.bestCandidate ?: r.alternatives.first())
                    update { it.copy(speech = SpeechUi.Idle, lastHeardCloud = r.kind == RecognizerKind.CLOUD, phase = phase) }
                    return finishAutoCard(phase)
                }
                SpeechResult.NothingHeard -> Unit // listen once more
                SpeechResult.LocalUnavailable, SpeechResult.NoRecognizer, SpeechResult.LanguagePackMissing -> {
                    speechBroken = true
                    val ui = when (r) {
                        SpeechResult.NoRecognizer -> SpeechUi.NoRecognizer
                        SpeechResult.LanguagePackMissing -> SpeechUi.LanguagePackMissing(answerLocale(c.item))
                        else -> SpeechUi.LocalUnavailable
                    }
                    update { it.copy(auto = null, speech = ui, typedFallback = true) }
                    return
                }
                SpeechResult.NoPermission -> {
                    update { it.copy(auto = AutoStep.Paused(), speech = SpeechUi.NeedsPermission) }
                    return
                }
                is SpeechResult.Failed -> {
                    update { it.copy(auto = AutoStep.Paused(), speech = SpeechUi.Failed(r.code)) }
                    return
                }
            }
        }
        // Nobody answered: wait for the child instead of running through the whole list.
        update { it.copy(auto = AutoStep.Paused(nothingHeard = true), speech = SpeechUi.Idle) }
    }

    private suspend fun finishAutoCard(phase: Phase.Checked) {
        update { it.copy(auto = AutoStep.ShowingResult) }
        // Only an exact answer moves on silently. "Almost right" (yellow) counts, but the correct
        // form is read aloud like after a wrong answer, so the child hears how it should sound.
        if (phase.quality == MatchQuality.EXACT || phase.overridden) {
            delay(AUTO_CORRECT_PAUSE_MS)
        } else {
            delay(AUTO_BEFORE_ANSWER_MS)
            card()?.let { tts.speakAndWait(it.item.answer, answerLocale(it.item), settings.ttsRate) }
            // Time to read the answer – and to tap "count as correct".
            delay(AUTO_AFTER_ANSWER_MS)
        }
        val grade = gradeFor(card()?.phase as? Phase.Checked ?: phase)
        // Saving the review state and moving on must not be torn apart by a pause.
        withContext(NonCancellable) { advance(grade) }
    }

    /** Stops the hands-free loop (pause button, app in background). */
    fun pauseAuto() {
        val c = card() ?: return
        if (c.auto == null || c.auto is AutoStep.Paused) return
        autoJob?.cancel()
        tts.stop()
        update { it.copy(auto = AutoStep.Paused(), speech = SpeechUi.Idle) }
    }

    fun resumeAuto() {
        val c = card() ?: return
        if (c.answerType != AnswerType.LISTEN || c.typedFallback) return
        startAuto()
    }

    private fun card(): CardUi? = (_ui.value as? SessionUi.Card)?.card

    private fun update(block: (CardUi) -> CardUi) {
        val s = _ui.value as? SessionUi.Card ?: return
        _ui.value = s.copy(card = block(s.card))
    }

    fun promptLocale(item: StudyItem) = if (item.direction == Direction.SRC_TO_TGT) language.sourceLocale else language.targetLocale

    fun answerLocale(item: StudyItem) = if (item.direction == Direction.SRC_TO_TGT) language.targetLocale else language.sourceLocale

    fun speakPrompt() {
        val c = card() ?: return
        viewModelScope.launch { tts.speak(c.item.prompt, promptLocale(c.item), settings.ttsRate) }
    }

    fun speakAnswer() {
        val c = card() ?: return
        viewModelScope.launch { tts.speak(c.item.answer, answerLocale(c.item), settings.ttsRate) }
    }

    // --- Flashcard -------------------------------------------------------------------------
    fun reveal() {
        update { it.copy(phase = Phase.Revealed) }
        if (settings.ttsAutoPlay) speakAnswer()
    }

    fun gradeFlashcard(grade: Grade) = viewModelScope.launch { advance(grade) }

    // --- Buchstabensalat --------------------------------------------------------------------
    /** [text]: the letters as placed (spaces kept). With help used, a right answer counts as "almost". */
    fun submitScramble(text: String, usedHint: Boolean) {
        val c = card() ?: return
        if (c.phase != Phase.Asking) return
        val q = matcher.match(listOf(text), listOf(c.item.answer), answerLocale(c.item)).quality
        val quality = if (usedHint && q == MatchQuality.EXACT) MatchQuality.CLOSE else q
        update { it.copy(phase = Phase.Checked(quality, text)) }
        if (settings.ttsAutoPlay) speakAnswer()
    }

    // --- Typed / speech --------------------------------------------------------------------
    fun submitTyped(text: String) {
        val c = card() ?: return
        if (text.isBlank()) return
        val result = matcher.match(listOf(text), c.item.acceptedAnswers, answerLocale(c.item))
        update { it.copy(phase = Phase.Checked(result.quality, text)) }
        if (settings.ttsAutoPlay) speakAnswer()
    }

    fun choose(option: String) {
        val c = card() ?: return
        if (c.phase != Phase.Asking) return
        val ok = c.item.acceptedAnswers.any { it.trim().equals(option.trim(), ignoreCase = true) }
        update { it.copy(chosen = option, phase = Phase.Checked(if (ok) MatchQuality.EXACT else MatchQuality.WRONG, option)) }
        if (settings.ttsAutoPlay) speakAnswer()
    }

    fun listen() {
        val c = card() ?: return
        listenJob?.cancel()
        tts.stop()
        listenJob = viewModelScope.launch {
            update { it.copy(speech = SpeechUi.Listening(cloud = settings.cloudSpeechAllowed && !speech.onDeviceAvailable())) }
            when (val r = speech.listen(answerLocale(c.item), settings.cloudSpeechAllowed)) {
                is SpeechResult.Heard -> {
                    val result = matcher.match(r.alternatives, c.item.acceptedAnswers, answerLocale(c.item))
                    update {
                        it.copy(
                            speech = SpeechUi.Idle,
                            lastHeardCloud = r.kind == RecognizerKind.CLOUD,
                            phase = Phase.Checked(result.quality, result.bestCandidate ?: r.alternatives.first()),
                        )
                    }
                    if (settings.ttsAutoPlay) speakAnswer()
                }
                SpeechResult.NothingHeard -> update { it.copy(speech = SpeechUi.NothingHeard) }
                SpeechResult.LocalUnavailable -> update { it.copy(speech = SpeechUi.LocalUnavailable, typedFallback = true) }
                SpeechResult.LanguagePackMissing ->
                    update { it.copy(speech = SpeechUi.LanguagePackMissing(answerLocale(c.item)), typedFallback = true) }
                SpeechResult.NoRecognizer -> update { it.copy(speech = SpeechUi.NoRecognizer, typedFallback = true) }
                SpeechResult.NoPermission -> update { it.copy(speech = SpeechUi.NeedsPermission) }
                is SpeechResult.Failed -> update { it.copy(speech = SpeechUi.Failed(r.code)) }
            }
        }
    }

    fun useTyping() {
        autoJob?.cancel()
        listenJob?.cancel()
        tts.stop()
        update { it.copy(typedFallback = true, speech = SpeechUi.Idle, auto = null) }
    }

    fun permissionDenied() = update { it.copy(speech = SpeechUi.Idle, typedFallback = true, auto = null) }

    fun permissionGranted() {
        if (card()?.answerType == AnswerType.LISTEN) resumeAuto() else listen()
    }

    /** "Count as correct" override after a wrong check. */
    fun overrideCorrect() = update { c ->
        val p = c.phase as? Phase.Checked ?: return@update c
        c.copy(phase = p.copy(overridden = true))
    }

    fun next() = viewModelScope.launch {
        val p = card()?.phase as? Phase.Checked ?: return@launch
        autoJob?.cancel()
        advance(gradeFor(p))
    }

    private fun gradeFor(p: Phase.Checked) = when {
        p.overridden -> Grade.GOOD
        p.quality == MatchQuality.EXACT -> Grade.GOOD
        p.quality == MatchQuality.CLOSE -> Grade.HARD
        else -> Grade.AGAIN
    }

    /** Set while a grade is saved: a second tap (double tap on "Gewusst") must not grade the next card (audit M8). */
    private var advancing = false

    private suspend fun advance(grade: Grade) {
        if (advancing) return
        advancing = true
        try {
            advanceOnce(grade)
        } finally {
            advancing = false
        }
    }

    private suspend fun advanceOnce(grade: Grade) {
        val c = card() ?: return
        val now = clock.now()
        val state = reviews.statesFor(listOf(c.item.vocab.id)).firstOrNull { it.direction == c.item.direction }
            ?: scheduler.initial(c.item.vocab.id, c.item.direction, now)
        val nextState = scheduler.next(state, grade, now)
        reviews.save(nextState)
        val otherDirections = reviews.statesFor(listOf(c.item.vocab.id)).filter { it.direction != c.item.direction }
        if (Garden.stage(otherDirections + nextState) > Garden.stage(otherDirections + state)) grown++
        if (grade == Grade.AGAIN) wrong += c.item else correct++
        index++
        if (index >= items.size) finish() else showCard()
    }

    fun finish() = viewModelScope.launch {
        autoJob?.cancel()
        listenJob?.cancel()
        tts.stop()
        var reward: RewardUi? = null
        if (sessionId != 0L) {
            reviews.finishSession(sessionId, language.learnerId, answerType.name, startedAt, clock.now(), correct, wrong.size)
            sync.request(language.learnerId)
            reward = progress.rewardAfter(language.learnerId, answerType.name, correct, wrong.size, stickersBefore, grown)
        }
        _ui.value = SessionUi.Summary(correct, wrong.distinctBy { it.vocab.id }, reward)
    }

    fun repeatMistakesRoute(): LearnSessionRoute? {
        val s = _ui.value as? SessionUi.Summary ?: return null
        if (s.wrong.isEmpty()) return null
        return route.copy(
            vocabIds = s.wrong.map { it.vocab.id }.toIdString(),
            order = StudyOrder.RANDOM.name,
            practiceAll = true,
        )
    }

    override fun onCleared() {
        autoJob?.cancel()
        tts.stop()
    }

    private companion object {
        const val AUTO_LISTEN_ATTEMPTS = 2
        const val AUTO_AFTER_SPEECH_MS = 300L
        const val AUTO_CORRECT_PAUSE_MS = 1_200L
        const val AUTO_BEFORE_ANSWER_MS = 500L
        const val AUTO_AFTER_ANSWER_MS = 2_000L
    }
}
