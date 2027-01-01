package de.volab.app.ui.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.db.Direction
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.LanguageSupport
import de.volab.app.domain.learn.SessionPlanner
import de.volab.app.speech.AnswerListener
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.LearnSetupRoute
import de.volab.app.ui.nav.NO_ID
import de.volab.app.ui.nav.toIdString
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class SetupUi(
    val language: LanguageEntity? = null,
    val batches: List<BatchWithCount> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val order: StudyOrder = StudyOrder.SPACED,
    val direction: StudyDirection = StudyDirection.SRC_TO_TGT,
    val answerType: AnswerType = AnswerType.FLASHCARD,
    val speechAvailable: Boolean = false,
    /** "Schlau wiederholen": words due or new per direction in the chosen lessons (null while counting). */
    val openByDirection: Map<Direction, Int>? = null,
) {
    /**
     * Nothing to review in the chosen direction, but in the other one (e.g. the garden shows thirsty plants):
     * the direction to offer and its count, or null.
     */
    val otherDirectionDue: Pair<StudyDirection, Int>?
        get() {
            val open = openByDirection ?: return null
            if (order != StudyOrder.SPACED || answerType == AnswerType.MATCH || answerType == AnswerType.BLITZ) return null
            val (mine, other) = when (direction) {
                StudyDirection.SRC_TO_TGT -> Direction.SRC_TO_TGT to StudyDirection.TGT_TO_SRC
                StudyDirection.TGT_TO_SRC -> Direction.TGT_TO_SRC to StudyDirection.SRC_TO_TGT
                StudyDirection.MIXED -> return null
            }
            val otherCount = open[if (mine == Direction.SRC_TO_TGT) Direction.TGT_TO_SRC else Direction.SRC_TO_TGT] ?: 0
            return if (open[mine] == 0 && otherCount > 0) other to otherCount else null
        }

    val selectedCount: Int get() = batches.filter { it.id in selected }.sumOf { it.vocabCount }

    /** Language of the answers that no recogniser understands (Latin), or null if speaking works. */
    val unrecognizableAnswerLanguage: String?
        get() {
            val l = language ?: return null
            val answers = when (direction) {
                StudyDirection.SRC_TO_TGT -> listOf(l.targetLocale)
                StudyDirection.TGT_TO_SRC -> listOf(l.sourceLocale)
                StudyDirection.MIXED -> listOf(l.targetLocale, l.sourceLocale)
            }
            return answers.firstOrNull { !LanguageSupport.canRecognize(it) }
        }

    val speechChoices: Boolean get() = speechAvailable && unrecognizableAnswerLanguage == null

    /** Language that is never read aloud (Latin), or null. */
    val unspeakableLanguage: String?
        get() = listOfNotNull(language?.sourceLocale, language?.targetLocale).firstOrNull { !LanguageSupport.canSpeak(it) }

    /** "Listen & speak" reads the question aloud: the question language must be speakable too. */
    val listenChoice: Boolean
        get() {
            val l = language ?: return false
            val prompts = when (direction) {
                StudyDirection.SRC_TO_TGT -> listOf(l.sourceLocale)
                StudyDirection.TGT_TO_SRC -> listOf(l.targetLocale)
                StudyDirection.MIXED -> listOf(l.sourceLocale, l.targetLocale)
            }
            return speechChoices && prompts.all { LanguageSupport.canSpeak(it) }
        }
}

@HiltViewModel
class LearnSetupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: LibraryRepository,
    private val settings: SettingsRepository,
    private val reviews: ReviewRepository,
    private val clock: Clock,
    speech: AnswerListener,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<LearnSetupRoute>()
    private val _ui = MutableStateFlow(SetupUi(speechAvailable = speech.anyRecognizerAvailable()))
    val ui: StateFlow<SetupUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            val s = settings.settings.first()
            val batches = repo.observeBatches(route.languageId).first().filter { it.vocabCount > 0 }
            val selected = if (route.batchId != NO_ID &&
                batches.any { it.id == route.batchId }
            ) {
                setOf(route.batchId)
            } else {
                batches.map { it.id }.toSet()
            }
            _ui.value = _ui.value.copy(
                language = repo.getLanguage(route.languageId),
                batches = batches,
                selected = selected,
                order = s.lastOrder,
                direction = s.lastDirection,
                answerType = s.lastAnswerType,
            ).withValidAnswerType(fallback = AnswerType.FLASHCARD)
            countOpen()
        }
    }

    private var countJob: Job? = null

    /** Counts per direction what "Schlau wiederholen" would offer, for the hint "the other direction has words". */
    private fun countOpen() {
        countJob?.cancel()
        val selected = _ui.value.selected.toList()
        countJob = viewModelScope.launch {
            val vocab = repo.getVocabForBatches(selected)
            val states = reviews.statesFor(vocab.map { it.id }).associateBy { it.vocabId to it.direction }
            val now = clock.now()
            val open = Direction.entries.associateWith { SessionPlanner.openCount(vocab, states, it, now) }
            _ui.value = _ui.value.copy(openByDirection = open)
        }
    }

    fun toggle(id: Long) {
        val sel = _ui.value.selected
        _ui.value = _ui.value.copy(selected = if (id in sel) sel - id else sel + id)
        countOpen()
    }

    fun selectAll(all: Boolean) {
        _ui.value = _ui.value.copy(selected = if (all) _ui.value.batches.map { it.id }.toSet() else emptySet())
        countOpen()
    }

    fun setOrder(o: StudyOrder) {
        _ui.value = _ui.value.copy(order = o)
    }

    fun setDirection(d: StudyDirection) {
        _ui.value = _ui.value.copy(direction = d).withValidAnswerType(fallback = AnswerType.TYPED)
    }

    fun setAnswerType(a: AnswerType) {
        _ui.value = _ui.value.copy(answerType = a)
    }

    fun start(onRoute: (LearnSessionRoute) -> Unit) = viewModelScope.launch {
        val u = _ui.value
        settings.rememberStudyChoice(u.order, u.direction, u.answerType)
        onRoute(
            LearnSessionRoute(
                languageId = route.languageId,
                batchIds = u.batches.filter { it.id in u.selected }.map { it.id }.toIdString(),
                order = u.order.name,
                direction = u.direction.name,
                answerType = u.answerType.name,
            ),
        )
    }
}

/**
 * Compact layout: "Los!" sits in a fixed bar at the bottom, so it is reachable without scrolling whatever is chosen.
 * Order and direction are one-line segmented switches, answer types are icon tiles (two rows). Only the lesson
 * chips can grow; if they do, the options scroll – the button stays.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnSetupScreen(onBack: () -> Unit, onStart: (LearnSessionRoute) -> Unit, vm: LearnSetupViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = ui.language
    Scaffold(
        topBar = { VoTopBar(stringResource(R.string.learn_setup_title), onBack = onBack) },
        bottomBar = { StartBar(ui.selectedCount) { vm.start(onStart) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SetupLabel(stringResource(R.string.learn_what))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    val all = ui.batches.isNotEmpty() && ui.selected.size == ui.batches.size
                    Choice(stringResource(R.string.learn_all_batches), all) { vm.selectAll(!all) }
                    ui.batches.forEach { b -> Choice(b.name, b.id in ui.selected) { vm.toggle(b.id) } }
                }

                if (ui.answerType != AnswerType.BLITZ) SetupLabel(stringResource(R.string.learn_order))
                if (ui.answerType != AnswerType.BLITZ) {
                    Segments(
                        listOf(
                            stringResource(R.string.order_spaced) to StudyOrder.SPACED,
                            stringResource(R.string.order_sequential) to StudyOrder.SEQUENTIAL,
                            stringResource(R.string.order_random) to StudyOrder.RANDOM,
                        ),
                        ui.order,
                        vm::setOrder,
                    )
                }
                if (ui.order == StudyOrder.SPACED && ui.answerType != AnswerType.BLITZ) Hint(stringResource(R.string.order_spaced_desc))

                if (lang != null) {
                    val src = Languages.displayName(lang.sourceLocale)
                    val tgt = Languages.displayName(lang.targetLocale)
                    SetupLabel(stringResource(R.string.learn_direction))
                    Segments(
                        listOf(
                            "$src → $tgt" to StudyDirection.SRC_TO_TGT,
                            "$tgt → $src" to StudyDirection.TGT_TO_SRC,
                            stringResource(R.string.direction_mixed) to StudyDirection.MIXED,
                        ),
                        ui.direction,
                        vm::setDirection,
                    )
                    ui.otherDirectionDue?.let { (dir, n) ->
                        val name = if (dir == StudyDirection.SRC_TO_TGT) "$src → $tgt" else "$tgt → $src"
                        Text(
                            pluralStringResource(R.plurals.learn_other_direction_due, n, n, name),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        OutlinedButton(
                            onClick = { vm.setDirection(dir) },
                            modifier = Modifier.heightIn(min = KidTouchTarget).testTag("learn_switch_direction"),
                        ) { Text(stringResource(R.string.learn_switch_direction, name)) }
                    }
                }

                SetupLabel(stringResource(R.string.learn_answer))
                val types = buildList {
                    add(Triple(AnswerType.FLASHCARD, R.string.answer_flashcard, Icons.Filled.Style))
                    add(Triple(AnswerType.TYPED, R.string.answer_typed, Icons.Filled.Keyboard))
                    add(Triple(AnswerType.MULTIPLE_CHOICE, R.string.answer_choice, Icons.Filled.Checklist))
                    add(Triple(AnswerType.SCRAMBLE, R.string.answer_scramble, Icons.Filled.Abc))
                    if (ui.speechChoices) {
                        add(Triple(AnswerType.SPEECH, R.string.answer_speech, Icons.Filled.Mic))
                        if (ui.listenChoice) add(Triple(AnswerType.LISTEN, R.string.answer_listen, Icons.Filled.Headphones))
                    }
                }
                TileGrid(types, ui.answerType, vm::setAnswerType)
                SetupLabel(stringResource(R.string.learn_games))
                TileGrid(
                    listOf(
                        Triple(AnswerType.MATCH, R.string.game_match, Icons.Filled.Extension),
                        Triple(AnswerType.BLITZ, R.string.game_blitz, Icons.Filled.Bolt),
                    ),
                    ui.answerType,
                    vm::setAnswerType,
                )
                if (ui.answerType == AnswerType.MATCH) Hint(stringResource(R.string.game_match_desc))
                if (ui.answerType == AnswerType.BLITZ) Hint(stringResource(R.string.game_blitz_desc))
                if (ui.answerType == AnswerType.LISTEN) Hint(stringResource(R.string.answer_listen_desc))
                val noSpeechLang = ui.unrecognizableAnswerLanguage
                if (ui.speechAvailable && noSpeechLang != null && lang != null) {
                    val other = if (noSpeechLang == lang.targetLocale) lang.sourceLocale else lang.targetLocale
                    Hint(
                        stringResource(R.string.speech_not_for_language, Languages.displayName(noSpeechLang), Languages.displayName(other)),
                    )
                }
                ui.unspeakableLanguage?.let { tag -> Hint(stringResource(R.string.tts_not_for_language, Languages.displayName(tag))) }
            }
        }
    }
}

@Composable
private fun StartBar(count: Int, onStart: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                pluralStringResource(R.plurals.vocab_count, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            BigButton(
                stringResource(R.string.learn_start),
                onClick = onStart,
                icon = Icons.Filled.PlayArrow,
                enabled = count > 0,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SetupLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp).semantics { heading() })
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segments(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (label, value) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
                modifier = Modifier.heightIn(min = KidTouchTarget),
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

@Composable
private fun TileGrid(types: List<Triple<AnswerType, Int, ImageVector>>, selected: AnswerType, onSelect: (AnswerType) -> Unit) {
    types.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            row.forEach { (type, label, icon) ->
                AnswerTile(stringResource(label), icon, selected == type, Modifier.weight(1f)) { onSelect(type) }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun AnswerTile(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        selected = selected,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        modifier = modifier.heightIn(min = 64.dp).semantics { role = Role.RadioButton },
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.titleSmall) },
        modifier = Modifier.heightIn(min = KidTouchTarget),
    )
}

private val SPEECH_TYPES = setOf(AnswerType.SPEECH, AnswerType.LISTEN)

/** Speaking modes only where the answers can be recognised (and, for "listen", the questions can be read aloud). */
private fun SetupUi.withValidAnswerType(fallback: AnswerType) = when {
    answerType in SPEECH_TYPES && !speechChoices -> copy(answerType = fallback)
    answerType == AnswerType.LISTEN && !listenChoice -> copy(answerType = fallback)
    else -> this
}
