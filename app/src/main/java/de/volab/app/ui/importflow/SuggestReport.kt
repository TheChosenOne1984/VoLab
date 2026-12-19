package de.volab.app.ui.importflow

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.volab.app.BuildConfig
import de.volab.app.R
import de.volab.app.domain.ai.SuggestRequest
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * "Unpassendes Wort melden" (Google Play AI-Generated Content policy: report offensive AI content in the app). There
 * is no VoLab server, so the report is an e-mail the user's own mail app opens, to [BuildConfig.CONTACT_EMAIL]. It
 * holds only the words, languages, grade, topic and which AI made them – nothing about the child.
 */
object SuggestReport {
    data class Mail(val to: String, val subject: String, val body: String)

    fun mail(context: Context, words: List<Pair<String, String>>, request: SuggestRequest, ai: String): Mail {
        val lines = buildList {
            add(context.getString(R.string.report_mail_words))
            words.forEach { (s, t) -> add("- $s – $t") }
            add("")
            add(context.getString(R.string.report_mail_languages, languageName(request.sourceLocale), languageName(request.targetLocale)))
            add(context.getString(R.string.report_mail_grade, request.grade))
            add(context.getString(R.string.report_mail_topic, request.topic.ifEmpty { context.getString(R.string.suggest_no_topic) }))
            add(context.getString(R.string.report_mail_ai, ai))
            add(context.getString(R.string.report_mail_version, BuildConfig.VERSION_NAME))
            add("")
            add(context.getString(R.string.report_mail_comment))
            add("")
        }
        return Mail(BuildConfig.CONTACT_EMAIL, context.getString(R.string.report_mail_subject), lines.joinToString("\n"))
    }

    fun intent(mail: Mail): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(mail.to, "@")))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(mail.to).filter { it.isNotBlank() }.toTypedArray())
        .putExtra(Intent.EXTRA_SUBJECT, mail.subject)
        .putExtra(Intent.EXTRA_TEXT, mail.body)

    private fun languageName(tag: String) = Locale.forLanguageTag(tag).let { it.getDisplayLanguage(Locale.getDefault()).ifBlank { tag } }
}

/** "Unpassendes Wort melden": choose the words, (PIN), then the mail app opens with a prepared message. */
@Composable
internal fun ReportButton(s: ImportStep.Review, vm: ImportViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var askPin by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(listOf<Int>()) }

    fun send() {
        scope.launch {
            val mail = vm.reportMail(chosen.toSet()) ?: return@launch
            chosen = emptyList()
            try {
                context.startActivity(SuggestReport.intent(mail))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.suggest_report_no_mail, Toast.LENGTH_LONG).show()
            }
        }
    }

    OutlinedButton(
        onClick = { choosing = true },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("suggest_report"),
    ) {
        Icon(Icons.Filled.Flag, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.suggest_report))
    }
    if (choosing) {
        val rows = s.rows.filter { it.include }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.suggest_report_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.suggest_report_text))
                    LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                        items(rows.size) { i ->
                            val row = rows[i]
                            val on = row.key in chosen
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(value = on, role = Role.Checkbox) {
                                        chosen = if (on) chosen - row.key else chosen + row.key
                                    }
                                    .testTag("suggest_report_${row.key}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = on, onCheckedChange = null)
                                Text("${row.source} – ${row.target}", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        choosing = false
                        if (vm.reportNeedsPin) askPin = true else send()
                    },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.testTag("suggest_report_send"),
                ) { Text(stringResource(R.string.suggest_report_send)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    choosing = false
                    chosen = emptyList()
                }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (askPin) {
        ParentPinDialog(
            onVerify = vm::checkParentPin,
            onUnlocked = {
                askPin = false
                send()
            },
            onDismiss = { askPin = false },
            textRes = R.string.suggest_report_pin_text,
        )
    }
}
