package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.ui.common.AppLanguage
import de.volab.app.ui.common.VoTopBar

/** German, English or the device's language. Takes effect at once; Android redraws the screen in the new language. */
@Composable
fun ParentLanguageScreen(onBack: () -> Unit) {
    var choice by remember { mutableStateOf(AppLanguage.choice()) }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_language), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.selectableGroup()) {
                AppLanguage.Choice.entries.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected = c == choice, role = Role.RadioButton) {
                                choice = c
                                AppLanguage.set(c)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = c == choice, onClick = null)
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text(stringResource(c.label()), style = MaterialTheme.typography.titleMedium)
                            if (c == AppLanguage.Choice.SYSTEM) {
                                Text(
                                    stringResource(R.string.app_language_system_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.app_language_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun AppLanguage.Choice.label() = when (this) {
    AppLanguage.Choice.SYSTEM -> R.string.app_language_system
    AppLanguage.Choice.GERMAN -> R.string.app_language_de
    AppLanguage.Choice.ENGLISH -> R.string.app_language_en
}
