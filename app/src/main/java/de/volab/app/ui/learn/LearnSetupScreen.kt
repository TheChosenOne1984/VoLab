package de.volab.app.ui.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.LanguageSupport
import de.volab.app.speech.AnswerListener
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.LearnSetupRoute
import de.volab.app.ui.nav.NO_ID
import de.volab.app.ui.nav.toIdString
import javax.inject.Inject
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
) {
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
}

@HiltViewModel
class LearnSetupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: LibraryRepository,
    private val settings: SettingsRepository,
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
        }
    }

    fun toggle(id: Long) {
        val sel = _ui.value.selected
        _ui.value = _ui.value.copy(selected = if (id in sel) sel - id else sel + id)
    }

    fun selectAll(all: Boolean) {
        _ui.value = _ui.value.copy(selected = if (all) _ui.value.batches.map { it.id }.toSet() else emptySet())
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnSetupScreen(onBack: () -> Unit, onStart: (LearnSessionRoute) -> Unit, vm: LearnSetupViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = ui.language
    Scaffold(topBar = { VoTopBar(stringResource(R.string.learn_setup_title), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.learn_what), Modifier.padding(0.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val all = ui.batches.isNotEmpty() && ui.selected.size == ui.batches.size
                    Choice(stringResource(R.string.learn_all_batches), all) { vm.selectAll(!all) }
                    ui.batches.forEach { b -> Choice(b.name, b.id in ui.selected) { vm.toggle(b.id) } }
                }
                Text(
                    pluralStringResource(R.plurals.vocab_count, ui.selectedCount, ui.selectedCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SectionTitle(stringResource(R.string.learn_order), Modifier.padding(0.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(stringResource(R.string.order_spaced), ui.order == StudyOrder.SPACED) { vm.setOrder(StudyOrder.SPACED) }
                    Choice(stringResource(R.string.order_sequential), ui.order == StudyOrder.SEQUENTIAL) {
                        vm.setOrder(StudyOrder.SEQUENTIAL)
                    }
                    Choice(stringResource(R.string.order_random), ui.order == StudyOrder.RANDOM) { vm.setOrder(StudyOrder.RANDOM) }
                }
                if (ui.order == StudyOrder.SPACED) {
                    Text(
                        stringResource(R.string.order_spaced_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (lang != null) {
                    val src = Languages.displayName(lang.sourceLocale)
                    val tgt = Languages.displayName(lang.targetLocale)
                    SectionTitle(stringResource(R.string.learn_direction), Modifier.padding(0.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice("$src → $tgt", ui.direction == StudyDirection.SRC_TO_TGT) { vm.setDirection(StudyDirection.SRC_TO_TGT) }
                        Choice("$tgt → $src", ui.direction == StudyDirection.TGT_TO_SRC) { vm.setDirection(StudyDirection.TGT_TO_SRC) }
                        Choice(stringResource(R.string.direction_mixed), ui.direction == StudyDirection.MIXED) {
                            vm.setDirection(StudyDirection.MIXED)
                        }
                    }
                }

                SectionTitle(stringResource(R.string.learn_answer), Modifier.padding(0.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(stringResource(R.string.answer_flashcard), ui.answerType == AnswerType.FLASHCARD) {
                        vm.setAnswerType(AnswerType.FLASHCARD)
                    }
                    Choice(stringResource(R.string.answer_typed), ui.answerType == AnswerType.TYPED) { vm.setAnswerType(AnswerType.TYPED) }
                    Choice(stringResource(R.string.answer_choice), ui.answerType == AnswerType.MULTIPLE_CHOICE) {
                        vm.setAnswerType(AnswerType.MULTIPLE_CHOICE)
                    }
                    if (ui.speechChoices) {
                        Choice(stringResource(R.string.answer_speech), ui.answerType == AnswerType.SPEECH) {
                            vm.setAnswerType(AnswerType.SPEECH)
                        }
                        Choice(stringResource(R.string.answer_listen), ui.answerType == AnswerType.LISTEN) {
                            vm.setAnswerType(AnswerType.LISTEN)
                        }
                    }
                }
                listOfNotNull(lang?.sourceLocale, lang?.targetLocale)
                    .firstNotNullOfOrNull { tag -> LanguageSupport.voiceSubstitute(tag)?.let { tag to it } }
                    ?.let { (tag, voice) ->
                        Text(
                            stringResource(R.string.tts_substitute_voice, Languages.displayName(tag), Languages.displayName(voice)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                val noSpeechLang = ui.unrecognizableAnswerLanguage
                if (ui.speechAvailable && noSpeechLang != null && lang != null) {
                    val other = if (noSpeechLang == lang.targetLocale) lang.sourceLocale else lang.targetLocale
                    Text(
                        stringResource(R.string.speech_not_for_language, Languages.displayName(noSpeechLang), Languages.displayName(other)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ui.answerType == AnswerType.LISTEN) {
                    Text(
                        stringResource(R.string.answer_listen_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                    BigButton(
                        stringResource(R.string.learn_start),
                        onClick = { vm.start(onStart) },
                        icon = Icons.Filled.PlayArrow,
                        enabled = ui.selectedCount > 0,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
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

/** Speaking modes only where the answers can be recognised. */
private fun SetupUi.withValidAnswerType(fallback: AnswerType) =
    if (answerType in SPEECH_TYPES && !speechChoices) copy(answerType = fallback) else this
