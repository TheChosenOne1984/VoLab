package de.volab.app.ui.parent

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.ui.common.VoTopBar

/** One chapter of the manual: a title and plain text (paragraphs separated by blank lines, "•" for lists). */
data class ManualChapter(
    val key: String,
    @param:StringRes val title: Int,
    @param:StringRes val body: List<Int>,
    /** Question and answer string pairs, shown with the question in bold. */
    val faq: List<Pair<Int, Int>> = emptyList(),
)

/**
 * The manual's chapters for this build. Chapters about features that are not built in (online AI, sync, duel, Wi-Fi
 * sharing) are left out or shortened, so the offline variant never explains something it does not have.
 */
object Manual {
    fun chapters(): List<ManualChapter> = buildList {
        add(ManualChapter("start", R.string.manual_start_title, listOf(R.string.manual_start_text)))
        add(ManualChapter("words", R.string.manual_words_title, listOf(R.string.manual_words_text)))
        add(ManualChapter("photo", R.string.manual_photo_title, listOf(R.string.manual_photo_text)))
        add(ManualChapter("learn", R.string.manual_learn_title, listOf(R.string.manual_learn_text)))
        add(ManualChapter("plan", R.string.manual_plan_title, listOf(R.string.manual_plan_text)))
        add(ManualChapter("games", R.string.manual_games_title, listOf(R.string.manual_games_text)))
        add(ManualChapter("rewards", R.string.manual_rewards_title, listOf(R.string.manual_rewards_text)))
        add(ManualChapter("voice", R.string.manual_voice_title, listOf(R.string.manual_voice_text)))
        if (Features.DUEL) add(ManualChapter("duel", R.string.manual_duel_title, listOf(R.string.manual_duel_text)))
        add(
            ManualChapter(
                "share",
                R.string.manual_share_title,
                listOfNotNull(R.string.manual_share_text, R.string.manual_share_wifi_text.takeIf { Features.WIFI_SHARE }),
            ),
        )
        add(
            ManualChapter(
                "ai",
                R.string.manual_ai_title,
                if (Features.ONLINE_AI) {
                    listOf(
                        R.string.manual_ai_text,
                        R.string.manual_ai_key_text,
                        R.string.manual_ai_app_text,
                        R.string.manual_ai_suggest_text,
                    )
                } else {
                    listOf(R.string.manual_ai_text, R.string.manual_ai_app_text, R.string.manual_ai_suggest_text)
                },
            ),
        )
        if (Features.SYNC) add(ManualChapter("sync", R.string.manual_sync_title, listOf(R.string.manual_sync_text)))
        add(ManualChapter("checks", R.string.manual_checks_title, listOf(R.string.manual_checks_text)))
        add(ManualChapter("protect", R.string.manual_protect_title, listOf(R.string.manual_protect_text)))
        add(ManualChapter("data", R.string.manual_data_title, listOf(R.string.manual_data_text)))
        add(ManualChapter("privacy", R.string.manual_privacy_title, listOf(R.string.manual_privacy_text)))
        add(
            ManualChapter(
                "faq",
                R.string.manual_faq_title,
                emptyList(),
                listOf(
                    R.string.manual_faq_q1 to R.string.manual_faq_a1,
                    R.string.manual_faq_q2 to R.string.manual_faq_a2,
                    R.string.manual_faq_q3 to R.string.manual_faq_a3,
                    R.string.manual_faq_q4 to R.string.manual_faq_a4,
                    R.string.manual_faq_q5 to R.string.manual_faq_a5,
                ),
            ),
        )
    }
}

/** The manual for parents (Kai, Dez. 2026): every feature in plain words, chapters to open one at a time. */
@Composable
fun ParentManualScreen(onBack: () -> Unit) {
    val chapters = Manual.chapters()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.manual_title), onBack = onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("manual_list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.manual_intro),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            itemsIndexed(chapters, key = { _, c -> c.key }) { i, c ->
                Chapter(i + 1, c, expanded = open == c.key) { open = if (open == c.key) null else c.key }
            }
        }
    }
}

@Composable
private fun Chapter(number: Int, chapter: ManualChapter, expanded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (expanded) R.string.manual_state_open else R.string.manual_state_closed)
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = state }
                .testTag("manual_${chapter.key}")
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$number. " + stringResource(chapter.title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        }
        if (expanded) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).testTag("manual_${chapter.key}_text"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                chapter.body.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
                chapter.faq.forEachIndexed { i, (question, answer) ->
                    if (i > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(question),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(stringResource(answer), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
