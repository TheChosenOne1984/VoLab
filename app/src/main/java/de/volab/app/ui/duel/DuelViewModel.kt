package de.volab.app.ui.duel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.LanguageWithCount
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.DuelHistoryEntry
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.LanguageSupport
import de.volab.app.domain.game.Sticker
import de.volab.app.duel.DuelContent
import de.volab.app.duel.android.DuelEnvironment
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.DiscoveryException
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.session.DuelGame
import de.volab.app.duel.session.DuelGuestSession
import de.volab.app.duel.session.DuelHostSession
import de.volab.app.duel.session.DuelSession
import de.volab.app.duel.session.Peer
import de.volab.app.duel.session.SessionState
import de.volab.app.tts.TtsManager
import de.volab.app.ui.common.Languages
import de.volab.app.ui.nav.DuelRoute
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DuelScreen { LOBBY, SETUP, JOIN, SESSION }

/** Host setup: what to play. [batchIds] empty = the whole language. */
data class DuelSetupUi(
    val languageId: Long? = null,
    val batches: List<BatchWithCount> = emptyList(),
    val batchIds: Set<Long> = emptySet(),
    val cap: Int? = 20,
    val options: DuelOptions = DuelOptions(),
    /** Words available with the current choice (before the cap). */
    val available: Int = 0,
    /** The choice for which starting failed because too few different words were left (duplicates removed). */
    val tooFewDistinctFor: Any? = null,
) {
    val choiceKey: Any get() = Triple(languageId, batchIds, cap)
    val tooFewDistinct: Boolean get() = tooFewDistinctFor == choiceKey
    val wordCount: Int get() = cap?.let { minOf(it, available) } ?: available
    val canStart: Boolean get() = languageId != null && wordCount >= DuelContent.MIN_WORDS
}

data class BrowseUi(val hosts: List<DuelHost> = emptyList(), val since: Long = 0, val error: DiscoveryError? = null)

/** Where the guest can save the received words: languages with the game's two languages (either direction). */
data class SaveTargets(val languages: List<LanguageEntity>, val batches: Map<Long, List<BatchWithCount>>, val newLanguageName: String)

data class SaveResult(val saved: Int, val duplicates: Int)

/**
 * Duel (Addendum 02): lobby → host setup or join list → one session. The session lives as long as this screen;
 * leaving the screen closes all sockets.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DuelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: LibraryRepository,
    private val settings: SettingsRepository,
    private val env: DuelEnvironment,
    private val tts: TtsManager,
    private val wallClock: Clock,
) : ViewModel() {
    val learnerId = savedStateHandle.toRoute<DuelRoute>().learnerId

    val learner: StateFlow<LearnerEntity?> = repo.observeLearner(learnerId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val languages: StateFlow<List<LanguageWithCount>> =
        repo.observeLanguages(learnerId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history: StateFlow<List<DuelHistoryEntry>> = settings.duelHistory.map { all -> all.filter { it.learnerId == learnerId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val speak: StateFlow<Boolean> = settings.duelSpeak.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val screen = MutableStateFlow(DuelScreen.LOBBY)
    val session = MutableStateFlow<DuelSession?>(null)
    val setup = MutableStateFlow(DuelSetupUi())
    val browse = MutableStateFlow(BrowseUi())

    /** The setup is for another game with the guest who is still connected. */
    val newGameWithPeer = MutableStateFlow(false)

    val deviceName: String get() = env.deviceName()
    val clock get() = env.clock

    private var browseJob: Job? = null
    private var batchJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = settings.duelOptions.first()
            setup.update { it.copy(options = saved) }
        }
        // Every finished game goes into the local history (once).
        viewModelScope.launch {
            var recorded: Any? = null
            session.flatMapLatest { s -> s?.state?.map { s to it } ?: emptyFlow() }.collect { (s, state) ->
                if (state is SessionState.Over && state !== recorded) {
                    recorded = state
                    record(s, state)
                }
            }
        }
    }

    private suspend fun record(s: DuelSession, over: SessionState.Over) {
        val me = if (s.isHost) HOST else GUEST
        val scores = over.result.players.map { it.score }
        settings.addDuelHistory(
            DuelHistoryEntry(
                learnerId = learnerId,
                at = wallClock.now(),
                opponent = s.peer.value?.deviceName ?: "?",
                mode = over.result.mode,
                myScore = scores.getOrElse(me) { 0 },
                theirScore = scores.getOrElse(1 - me) { 0 },
                outcome = DuelContent.outcome(over.result, me),
            ),
        )
    }

    fun clearHistory() = viewModelScope.launch { settings.clearDuelHistory(learnerId) }

    fun setSpeak(enabled: Boolean) = viewModelScope.launch { settings.setDuelSpeak(enabled) }

    // --- Host setup ------------------------------------------------------------------------------

    fun openSetup() {
        if (setup.value.languageId == null) languages.value.firstOrNull { it.vocabCount > 0 }?.let { selectLanguage(it.id) }
        screen.value = DuelScreen.SETUP
    }

    fun selectLanguage(id: Long) {
        setup.update { it.copy(languageId = id, batchIds = emptySet(), batches = emptyList()) }
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            repo.observeBatches(id).collect { batches ->
                setup.update { s -> s.copy(batches = batches, batchIds = s.batchIds.filter { b -> batches.any { it.id == b } }.toSet()) }
                recount()
            }
        }
    }

    fun toggleBatch(id: Long) {
        setup.update { s -> s.copy(batchIds = if (id in s.batchIds) s.batchIds - id else s.batchIds + id) }
        recount()
    }

    fun allBatches() {
        setup.update { it.copy(batchIds = emptySet()) }
        recount()
    }

    fun setCap(cap: Int?) = setup.update { it.copy(cap = cap) }

    fun updateOptions(change: (DuelOptions) -> DuelOptions) = setup.update { it.copy(options = change(it.options)) }

    private fun recount() {
        val s = setup.value
        setup.update {
            it.copy(
                available = if (s.batchIds.isEmpty()) {
                    s.batches.sumOf { b -> b.vocabCount }
                } else {
                    s.batches.filter { b ->
                        b.id in
                            s.batchIds
                    }.sumOf { b -> b.vocabCount }
                },
            )
        }
    }

    private suspend fun buildGame(): DuelGame? {
        val s = setup.value
        val language = s.languageId?.let { repo.getLanguage(it) } ?: return null
        val entities = if (s.batchIds.isEmpty()) repo.getVocabForLanguage(language.id) else repo.getVocabForBatches(s.batchIds.toList())
        val words = DuelContent.pick(entities.map { DuelVocab(it.sourceText, it.targetText, it.altTargets) }, s.cap, Random.Default)
        if (words.size < DuelContent.MIN_WORDS) return null
        return DuelGame(s.options, words, language.sourceLocale, language.targetLocale)
    }

    /** Announces the game in the Wi-Fi (or starts the next one with the connected guest). */
    private var createJob: Job? = null

    /** Once: a double tap must not announce a second game (audit M8). */
    fun createGame() {
        if (createJob?.isActive == true) return
        createJob = viewModelScope.launch { createGameOnce() }
    }

    private suspend fun createGameOnce() {
        val game = buildGame() ?: run {
            // Enough words, but not enough different ones once duplicates are removed (audit L19).
            setup.value = setup.value.let { it.copy(tooFewDistinctFor = it.choiceKey) }
            return
        }
        settings.setDuelOptions(setup.value.options)
        val current = session.value
        if (newGameWithPeer.value && current is DuelHostSession && current.state.value is SessionState.Over) {
            current.newGame(game)
        } else {
            val learner = learner.value ?: return
            val host = DuelHostSession(
                viewModelScope,
                Peer(env.deviceName(), learner.avatar, Sticker.fromName(learner.badge)),
                env.appVersion,
                env.discovery,
                env.clock,
                env.timing,
                ignoreArticles = settings.current().ignoreArticles,
            )
            session.value = host
            host.start(game)
        }
        newGameWithPeer.value = false
        screen.value = DuelScreen.SESSION
    }

    // --- Join --------------------------------------------------------------------------------------

    fun openJoin() {
        screen.value = DuelScreen.JOIN
        startBrowsing()
    }

    fun startBrowsing() {
        browseJob?.cancel()
        browse.value = BrowseUi(since = env.clock.now())
        browseJob = viewModelScope.launch {
            env.discovery.browse()
                .catch { e -> browse.update { it.copy(error = (e as? DiscoveryException)?.error ?: DiscoveryError.FAILED) } }
                .collect { hosts ->
                    val duels = hosts.filter { h -> h.kind == DuelHost.KIND_DUEL }
                    browse.update { it.copy(hosts = duels.sortedBy { h -> h.deviceName.lowercase() }) }
                }
        }
    }

    private fun stopBrowsing() {
        browseJob?.cancel()
        browseJob = null
    }

    fun join(host: DuelHost) {
        val learner = learner.value ?: return
        stopBrowsing()
        val guest =
            DuelGuestSession(
                viewModelScope,
                Peer(env.deviceName(), learner.avatar, Sticker.fromName(learner.badge)),
                env.appVersion,
                env.clock,
                env.connector,
                env.timing,
            )
        session.value = guest
        guest.join(host)
        screen.value = DuelScreen.SESSION
    }

    // --- In a session -------------------------------------------------------------------------------

    fun accept() = (session.value as? DuelHostSession)?.accept()

    fun decline() = (session.value as? DuelHostSession)?.decline()

    fun rematch() = (session.value as? DuelHostSession)?.rematch()

    /** Host: choose another game; the guest stays connected and waits. */
    fun newGame() {
        newGameWithPeer.value = true
        screen.value = DuelScreen.SETUP
    }

    fun retryNow() = (session.value as? DuelGuestSession)?.retryNow()

    fun answer(questionId: Int, text: String, reactionMs: Long) = session.value?.answer(questionId, text, reactionMs)

    fun flip(card: Int) = session.value?.flip(card)

    /** Leaves the game (the other side is told) and goes back to the lobby. */
    fun close() {
        session.value?.leave()
        session.value = null
        newGameWithPeer.value = false
        stopBrowsing()
        screen.value = DuelScreen.LOBBY
    }

    fun back(): Boolean = when (screen.value) {
        DuelScreen.LOBBY -> false
        DuelScreen.SETUP -> {
            screen.value = if (newGameWithPeer.value && session.value != null) DuelScreen.SESSION else DuelScreen.LOBBY
            newGameWithPeer.value = false
            true
        }
        DuelScreen.JOIN -> {
            stopBrowsing()
            screen.value = DuelScreen.LOBBY
            true
        }
        DuelScreen.SESSION -> {
            close()
            true
        }
    }

    // --- Read aloud (optional, per device, off by default) -----------------------------------

    fun speakIfOn(text: String, locale: String) {
        if (!speak.value || !LanguageSupport.canSpeak(locale)) return
        viewModelScope.launch { tts.speak(text, locale, settings.current().ttsRate) }
    }

    // --- Guest: save the received words ------------------------------------------------------

    suspend fun saveTargets(): SaveTargets? {
        val game = session.value?.game?.value ?: return null
        val pair = setOf(game.sourceLocale, game.targetLocale)
        val languages = repo.getLanguages(learnerId).filter { setOf(it.sourceLocale, it.targetLocale) == pair }
        val batches = languages.associate { it.id to repo.observeBatches(it.id).first() }
        return SaveTargets(languages, batches, Languages.pairName(game.sourceLocale, game.targetLocale))
    }

    /** [languageId] null = new language; [batchId] null = new list named [batchName]. */
    suspend fun saveWords(languageId: Long?, batchId: Long?, batchName: String): SaveResult? {
        if (learner.value?.importEnabled != true) return null
        val game = session.value?.game?.value ?: return null
        val langId = languageId ?: repo.addLanguage(
            learnerId,
            game.sourceLocale,
            game.targetLocale,
            Languages.pairName(game.sourceLocale, game.targetLocale),
        )
        val language = repo.getLanguage(langId) ?: return null
        val swapped = language.sourceLocale != game.sourceLocale && game.sourceLocale != game.targetLocale
        val existing = repo.getVocabForLanguage(langId).map { it.sourceText to it.targetText }
        val words = DuelContent.toSave(game.vocab, swapped, existing)
        if (words.isNotEmpty()) {
            val batch = batchId ?: repo.addBatch(langId, batchName.trim().ifBlank { "Duell" })
            repo.addVocabList(
                words.map {
                    VocabEntity(
                        batchId = batch,
                        sourceText = it.source,
                        targetText = it.target,
                        altTargets = it.alternatives,
                        createdAt = 0,
                    )
                },
            )
        }
        return SaveResult(words.size, game.vocab.size - words.size)
    }

    override fun onCleared() {
        session.value?.leave()
    }

    companion object {
        /** After this long without a game in the list (or a guest), explain client isolation. */
        const val ISOLATION_HINT_MS = 10_000L
    }
}
