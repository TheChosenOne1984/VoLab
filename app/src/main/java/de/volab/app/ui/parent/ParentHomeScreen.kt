package de.volab.app.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.ui.common.VoTopBar

enum class ParentSection { LEARNERS, AI, PRIVACY, LEARNING, LANGUAGE, DATA, SECURITY, ABOUT, MANUAL }

@Composable
fun ParentHomeScreen(onClose: () -> Unit, onSection: (ParentSection) -> Unit) {
    BackHandler(onBack = onClose)
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_area), onBack = onClose) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Entry(Icons.Filled.People, R.string.parent_learners, R.string.parent_learners_sub) { onSection(ParentSection.LEARNERS) }
            }
            item { Entry(Icons.Filled.AutoAwesome, R.string.parent_ai, R.string.parent_ai_sub) { onSection(ParentSection.AI) } }
            item {
                Entry(Icons.Filled.PrivacyTip, R.string.parent_privacy, R.string.parent_privacy_sub) { onSection(ParentSection.PRIVACY) }
            }
            item {
                Entry(Icons.Filled.School, R.string.parent_learning, R.string.parent_learning_sub) { onSection(ParentSection.LEARNING) }
            }
            item {
                Entry(Icons.Filled.Language, R.string.parent_language, R.string.parent_language_sub) { onSection(ParentSection.LANGUAGE) }
            }
            item { Entry(Icons.Filled.Storage, R.string.parent_data, R.string.parent_data_sub) { onSection(ParentSection.DATA) } }
            item { Entry(Icons.Filled.Lock, R.string.parent_security, R.string.parent_security_sub) { onSection(ParentSection.SECURITY) } }
            item { Entry(Icons.Filled.Info, R.string.parent_about, R.string.parent_about_sub) { onSection(ParentSection.ABOUT) } }
            item {
                Entry(Icons.AutoMirrored.Filled.MenuBook, R.string.parent_manual, R.string.parent_manual_sub) {
                    onSection(ParentSection.MANUAL)
                }
            }
        }
    }
}

@Composable
private fun Entry(icon: ImageVector, title: Int, subtitle: Int, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(subtitle)) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onClick),
    )
    HorizontalDivider()
}
