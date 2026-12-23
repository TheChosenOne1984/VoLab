package de.volab.app.ui.duel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.duel.DuelContent
import de.volab.app.duel.game.DuelAnswerType
import de.volab.app.duel.game.DuelDirection
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.game.Handicap
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar

@Composable
fun modeName(mode: DuelModeKind): String = stringResource(
    when (mode) {
        DuelModeKind.QUICK -> R.string.duel_mode_quick
        DuelModeKind.TUG -> R.string.duel_mode_tug
        DuelModeKind.RACE -> R.string.duel_mode_race
        DuelModeKind.SUDDEN_DEATH -> R.string.duel_mode_sudden
        DuelModeKind.MEMORY -> R.string.duel_mode_memory
        DuelModeKind.COOP -> R.string.duel_mode_coop
    },
)

@Composable
private fun modeDesc(mode: DuelModeKind): String = stringResource(
    when (mode) {
        DuelModeKind.QUICK -> R.string.duel_mode_quick_desc
        DuelModeKind.TUG -> R.string.duel_mode_tug_desc
        DuelModeKind.RACE -> R.string.duel_mode_race_desc
        DuelModeKind.SUDDEN_DEATH -> R.string.duel_mode_sudden_desc
        DuelModeKind.MEMORY -> R.string.duel_mode_memory_desc
        DuelModeKind.COOP -> R.string.duel_mode_coop_desc
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipChoice(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuelSetupScreen(viewModel: DuelViewModel) {
    val setup by viewModel.setup.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    val newGame by viewModel.newGameWithPeer.collectAsStateWithLifecycle()
    val options = setup.options
    val language = languages.firstOrNull { it.id == setup.languageId }

    Scaffold(topBar = { VoTopBar(title = stringResource(R.string.duel_setup_title), onBack = { viewModel.back() }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle(stringResource(R.string.duel_setup_words)) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    languages.filter { it.vocabCount > 0 }.forEach { lang ->
                        FilterChip(
                            selected = lang.id == setup.languageId,
                            onClick = { viewModel.selectLanguage(lang.id) },
                            label = { Text(lang.displayName) },
                        )
                    }
                }
            }
            if (setup.batches.size > 1) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = setup.batchIds.isEmpty(),
                            onClick = viewModel::allBatches,
                            label = { Text(stringResource(R.string.duel_setup_all_lists)) },
                        )
                        setup.batches.filter { it.vocabCount > 0 }.forEach { b ->
                            FilterChip(selected = b.id in setup.batchIds, onClick = {
                                viewModel.toggleBatch(b.id)
                            }, label = { Text(b.name) })
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.duel_setup_cap), style = MaterialTheme.typography.titleSmall)
                ChipChoice(listOf<Int?>(null) + DuelContent.CAPS, setup.cap, {
                    it?.toString() ?: stringResource(R.string.duel_setup_cap_all)
                }) {
                    viewModel.setCap(it)
                }
                Text(
                    pluralStringResource(R.plurals.duel_setup_word_count, setup.wordCount, setup.wordCount),
                    color = if (setup.canStart) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                if (!setup.canStart) {
                    Text(
                        stringResource(R.string.duel_setup_min_words, DuelContent.MIN_WORDS),
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (setup.tooFewDistinct) {
                    Text(
                        stringResource(R.string.duel_setup_too_few_distinct, DuelContent.MIN_WORDS),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("duel_too_few_distinct"),
                    )
                }
            }

            item { SectionTitle(stringResource(R.string.duel_setup_mode)) }
            DuelModeKind.entries.forEach { mode ->
                item {
                    ModeCard(mode, selected = options.mode == mode) { viewModel.updateOptions { it.copy(mode = mode) } }
                }
            }

            item { SectionTitle(stringResource(R.string.duel_setup_options)) }
            if (options.mode != DuelModeKind.MEMORY && language != null) {
                item {
                    val src = Languages.displayName(language.sourceLocale)
                    val tgt = Languages.displayName(language.targetLocale)
                    Text(stringResource(R.string.duel_setup_direction), style = MaterialTheme.typography.titleSmall)
                    ChipChoice(DuelDirection.entries, options.direction, {
                        when (it) {
                            DuelDirection.SRC_TO_TGT -> "$src → $tgt"
                            DuelDirection.TGT_TO_SRC -> "$tgt → $src"
                            DuelDirection.MIXED -> stringResource(R.string.duel_setup_direction_mixed)
                        }
                    }) { d -> viewModel.updateOptions { it.copy(direction = d) } }
                }
                item {
                    Text(stringResource(R.string.duel_setup_answer), style = MaterialTheme.typography.titleSmall)
                    ChipChoice(DuelAnswerType.entries, options.answerType, {
                        stringResource(
                            if (it ==
                                DuelAnswerType.CHOICE
                            ) {
                                R.string.duel_setup_answer_choice
                            } else {
                                R.string.duel_setup_answer_typed
                            },
                        )
                    }) { a -> viewModel.updateOptions { it.copy(answerType = a) } }
                }
                item {
                    Text(
                        stringResource(
                            if (options.mode ==
                                DuelModeKind.SUDDEN_DEATH
                            ) {
                                R.string.duel_setup_time_start
                            } else {
                                R.string.duel_setup_time
                            },
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    ChipChoice(listOf(5, 10, 15, 20, 30), options.secondsPerQuestion, { stringResource(R.string.duel_seconds, it) }) { s ->
                        viewModel.updateOptions { it.copy(secondsPerQuestion = s) }
                    }
                }
            }
            modeOptions(options, viewModel)

            if (options.mode != DuelModeKind.MEMORY) {
                item { SectionTitle(stringResource(R.string.duel_setup_handicap)) }
                item { Text(stringResource(R.string.duel_setup_handicap_desc), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item {
                    HandicapRow(stringResource(R.string.duel_setup_handicap_me), options.handicap(HOST)) { h ->
                        viewModel.updateOptions { it.withHandicap(HOST, h) }
                    }
                }
                item {
                    HandicapRow(stringResource(R.string.duel_setup_handicap_guest), options.handicap(GUEST)) { h ->
                        viewModel.updateOptions { it.withHandicap(GUEST, h) }
                    }
                }
            }
            item {
                BigButton(
                    text = stringResource(if (newGame) R.string.duel_setup_start_again else R.string.duel_setup_start),
                    icon = Icons.Filled.Wifi,
                    enabled = setup.canStart,
                    onClick = { viewModel.createGame() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

private fun DuelOptions.withHandicap(player: Int, h: Handicap) = copy(handicaps = List(2) { if (it == player) h else handicap(it) })

private fun androidx.compose.foundation.lazy.LazyListScope.modeOptions(options: DuelOptions, viewModel: DuelViewModel) {
    when (options.mode) {
        DuelModeKind.QUICK -> item {
            Text(stringResource(R.string.duel_setup_rounds), style = MaterialTheme.typography.titleSmall)
            ChipChoice(listOf(5, 10, 15, 20), options.rounds, { it.toString() }) { r -> viewModel.updateOptions { it.copy(rounds = r) } }
        }
        DuelModeKind.TUG -> {
            item {
                Text(stringResource(R.string.duel_setup_rope), style = MaterialTheme.typography.titleSmall)
                ChipChoice(listOf(3, 5, 7), options.ropeSteps, {
                    it.toString()
                }) { r -> viewModel.updateOptions { it.copy(ropeSteps = r) } }
            }
            item { TimeLimit(options, viewModel) }
        }
        DuelModeKind.COOP -> {
            item {
                Text(stringResource(R.string.duel_setup_coop_target), style = MaterialTheme.typography.titleSmall)
                ChipChoice(listOf(10, 20, 30, 40), options.coopTarget, {
                    it.toString()
                }) { t -> viewModel.updateOptions { it.copy(coopTarget = t) } }
            }
            item { TimeLimit(options, viewModel) }
        }
        else -> Unit
    }
}

@Composable
private fun TimeLimit(options: DuelOptions, viewModel: DuelViewModel) {
    Text(stringResource(R.string.duel_setup_time_limit), style = MaterialTheme.typography.titleSmall)
    ChipChoice(listOf(60, 120, 180, 300), options.timeLimitSeconds, { stringResource(R.string.duel_minutes, it / 60) }) { s ->
        viewModel.updateOptions { it.copy(timeLimitSeconds = s) }
    }
}

@Composable
private fun ModeCard(mode: DuelModeKind, selected: Boolean, onSelect: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        colors = if (selected) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(modeName(mode), style = MaterialTheme.typography.titleMedium)
                Text(modeDesc(mode), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandicapRow(who: String, handicap: Handicap, onChange: (Handicap) -> Unit) {
    Column {
        Text(who, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(handicap.extraTime, {
                onChange(handicap.copy(extraTime = !handicap.extraTime))
            }, { Text(stringResource(R.string.duel_handicap_time)) })
            FilterChip(handicap.choice, {
                onChange(handicap.copy(choice = !handicap.choice))
            }, { Text(stringResource(R.string.duel_handicap_choice)) })
            FilterChip(handicap.easyDirection, { onChange(handicap.copy(easyDirection = !handicap.easyDirection)) }, {
                Text(stringResource(R.string.duel_handicap_direction))
            })
        }
    }
}
