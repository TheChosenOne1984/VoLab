package de.volab.app.ui.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.volab.app.BuildConfig
import de.volab.app.R
import de.volab.app.ui.common.VoTopBar

/** Plain-language privacy statement. Mirrors docs/PRIVACY.md. */
@Composable
fun ParentAboutScreen(onBack: () -> Unit) {
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_about), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painterResource(R.drawable.volab_logo_text),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.height(160.dp).align(Alignment.CenterHorizontally),
            )
            Text(
                stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            listOf(
                R.string.about_h_summary to R.string.about_summary,
                R.string.about_h_stored to R.string.about_stored,
                R.string.about_h_sent to R.string.about_sent,
                R.string.about_h_google to R.string.about_google,
                R.string.about_h_not to R.string.about_not,
                R.string.about_h_rights to R.string.about_rights,
            ).forEach { (h, t) ->
                Text(stringResource(h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(stringResource(t), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
