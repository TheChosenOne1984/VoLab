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
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.learn.SessionPlanner
import de.volab.app.domain.learn.StudyItem
import de.volab.app.domain.match.AnswerMatcher
import de.volab.app.domain.match.MatchQuality
import de.volab.app.domain.srs.Grade
import de.volab.app.domain.srs.Sm2Scheduler
import de.volab.app.domain.srs.SrsScheduler
import de.volab.app.speech.RecognizerKind
import de.volab.app.speech.SpeechInput
import de.volab.app.speech.SpeechResult
import de.volab.app.tts.TtsManager
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.toIdList
import de.volab.app.ui.nav.toIdString
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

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

    data object NoRecognizer : SpeechUi

    data object NeedsPermission : SpeechUi

    data object Failed : SpeechUi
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
)

sealed interface SessionUi {
    data object Loading : SessionUi

    data object NothingDue : SessionUi

    data object Empty : SessionUi

    data class Card(val card: CardUi, val language: LanguageEntity) : SessionUi

    data class Summary(val correct: Int, val wrong: List<StudyItem>) : SessionUi
}

@HiltViewModel
class LearnSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val library: LibraryRepository,
    private val reviews: ReviewRepository,
    private val settingsRepo: SettingsRepository,
    private val tts: TtsManager,
    private val speech: SpeechInput,
    private val clock: Clock,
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

    init {
        viewModelScope.launch { load(practiceAll = route.practiceAll) }
    }

    private suspend fun load(practiceAll: Boolean) {
        language = library.getLanguage(route.languageId) ?: run {
            _ui.value = SessionUi.Empty
            return
        }
        settings = settingsRepo.current()
        matcher = AnswerMatcher(ignoreArticles = settings.ignoreArticles)
        pool = library.getVocabForLanguage(language.id)
        val restrict = route.vocabIds.toIdList().toSet()
        val vocab = if (restrict.isNotEmpty()) {
            pool.filter { it.id in restrict }
        } else {
            library.getVocabForBatches(route.batchIds.toIdList())
        }
        if (vocab.isEmpty()) {
            _ui.value = SessionUi.Empty
            return
        }
        val states = reviews.statesFor(vocab.map { it.id }).associateBy { it.vocabId to it.direction }
        items = SessionPlanner.plan(
            vocab = vocab,
            states = states,
            order = StudyOrder.valueOf(route.order),
            direction = StudyDirection.valueOf(route.direction),
            sessionSize = settings.sessionSize,
            now = clock.now(),
            practiceAll = practiceAll,
        )
        if (items.isEmpty()) {
            _ui.value = SessionUi.NothingDue
            return
        }
        startedAt = clock.now()
        sessionId = reviews.startSession(language.learnerId, answerType.name, startedAt)
        index = 0
        showCard()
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
        _ui.value = SessionUi.Card(CardUi(item, index, items.size, type, options), language)
        if (settings.ttsAutoPlay || type == AnswerType.SPEECH) speakPrompt()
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
                SpeechResult.NoRecognizer -> update { it.copy(speech = SpeechUi.NoRecognizer, typedFallback = true) }
                SpeechResult.NoPermission -> update { it.copy(speech = SpeechUi.NeedsPermission) }
                is SpeechResult.Failed -> update { it.copy(speech = SpeechUi.Failed) }
            }
        }
    }

    fun useTyping() = update { it.copy(typedFallback = true, speech = SpeechUi.Idle) }

    fun permissionDenied() = update { it.copy(speech = SpeechUi.Idle, typedFallback = true) }

    /** "Count as correct" override after a wrong check. */
    fun overrideCorrect() = update { c ->
        val p = c.phase as? Phase.Checked ?: return@update c
        c.copy(phase = p.copy(overridden = true))
    }

    fun next() = viewModelScope.launch {
        val p = card()?.phase as? Phase.Checked ?: return@launch
        val grade = when {
            p.overridden -> Grade.GOOD
            p.quality == MatchQuality.EXACT -> Grade.GOOD
            p.quality == MatchQuality.CLOSE -> Grade.HARD
            else -> Grade.AGAIN
        }
        advance(grade)
    }

    private suspend fun advance(grade: Grade) {
        val c = card() ?: return
        val now = clock.now()
        val state = reviews.statesFor(listOf(c.item.vocab.id)).firstOrNull { it.direction == c.item.direction }
            ?: scheduler.initial(c.item.vocab.id, c.item.direction, now)
        reviews.save(scheduler.next(state, grade, now))
        if (grade == Grade.AGAIN) wrong += c.item else correct++
        index++
        if (index >= items.size) finish() else showCard()
    }

    fun finish() = viewModelScope.launch {
        listenJob?.cancel()
        tts.stop()
        if (sessionId != 0L) {
            reviews.finishSession(sessionId, language.learnerId, answerType.name, startedAt, clock.now(), correct, wrong.size)
        }
        _ui.value = SessionUi.Summary(correct, wrong.distinctBy { it.vocab.id })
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
        tts.stop()
    }
}
