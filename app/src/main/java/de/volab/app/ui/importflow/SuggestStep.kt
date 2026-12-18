package de.volab.app.ui.importflow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.domain.ai.SuggestRules
import de.volab.app.domain.ai.TopicPolicy
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind

/** "KI-Vorschläge": grade 1–10, number of words, one topic word. Shows exactly what will be sent. */
@Composable
fun SuggestFormStep(s: ImportStep.SuggestForm, vm: ImportViewModel) {
    val lang = vm.languagePair()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.suggest_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.suggest_intro), style = MaterialTheme.typography.bodyLarge)

        Text(stringResource(R.string.suggest_grade), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SuggestRules.GRADES.forEach { g ->
                FilterChip(selected = s.grade == g, onClick = { vm.updateSuggestForm(grade = g) }, label = { Text("$g") })
            }
        }

        Text(stringResource(R.string.suggest_count), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SuggestRules.COUNTS.forEach { c ->
                FilterChip(selected = s.count == c, onClick = { vm.updateSuggestForm(count = c) }, label = { Text("$c") })
            }
        }

        Text(stringResource(R.string.suggest_topic), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = s.topic,
            onValueChange = { vm.updateSuggestForm(topic = it) },
            label = { Text(stringResource(R.string.suggest_topic_label)) },
            placeholder = { Text(stringResource(R.string.suggest_topic_example)) },
            singleLine = true,
            isError = s.topicProblem != null,
            supportingText = {
                Text(
                    s.topicProblem?.let {
                        stringResource(
                            when (it) {
                                TopicPolicy.Problem.SPACE -> R.string.suggest_topic_one_word
                                TopicPolicy.Problem.TOO_LONG -> R.string.suggest_topic_too_long
                                TopicPolicy.Problem.TOO_SHORT -> R.string.suggest_topic_too_short
                                TopicPolicy.Problem.CHARACTERS -> R.string.suggest_topic_letters
                            },
                            TopicPolicy.MAX_LENGTH,
                        )
                    } ?: stringResource(R.string.suggest_topic_hint, s.topic.length, TopicPolicy.MAX_LENGTH),
                )
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.suggest() }),
            modifier = Modifier.fillMaxWidth().testTag("suggest_topic"),
        )

        val pair = lang?.let { Languages.pairName(it.sourceLocale, it.targetLocale) }.orEmpty()
        val topic = TopicPolicy.clean(s.topic).ifEmpty { stringResource(R.string.suggest_no_topic) }
        if (s.online) {
            NoticeCard(
                title = stringResource(R.string.suggest_sent_title),
                short = stringResource(R.string.suggest_sent_short, pair, s.grade, s.count, topic),
                details = stringResource(R.string.suggest_sent_details),
                kind = NoticeKind.CLOUD,
            )
        } else {
            NoticeCard(
                title = stringResource(R.string.suggest_local_title),
                short = stringResource(R.string.suggest_local_short),
                kind = NoticeKind.INFO,
            )
        }
        BigButton(
            stringResource(R.string.suggest_go),
            onClick = vm::suggest,
            icon = Icons.Filled.AutoAwesome,
            enabled = s.topicProblem == null,
            modifier = Modifier.fillMaxWidth().testTag("suggest_go"),
        )
    }
}

@Composable
fun SuggestingStep(s: ImportStep.Suggesting) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.suggest_thinking), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        LinearProgressIndicator(progress = { s.have.toFloat() / s.total }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.suggest_progress, s.have, s.total), textAlign = TextAlign.Center)
        Text(stringResource(R.string.import_analyzing_local), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
