package de.volab.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.domain.game.LearnerStats
import de.volab.app.domain.game.Rewards
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.common.Centered
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.StickersRoute
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class StickerAlbumViewModel @Inject constructor(savedStateHandle: SavedStateHandle, private val progress: ProgressRepository) :
    ViewModel() {
    private val route = savedStateHandle.toRoute<StickersRoute>()
    private val _stats = MutableStateFlow<LearnerStats?>(null)
    val stats: StateFlow<LearnerStats?> = _stats.asStateFlow()

    fun refresh() = viewModelScope.launch { _stats.value = progress.stats(route.learnerId) }
}

@Composable
fun StickerAlbumScreen(onBack: () -> Unit, vm: StickerAlbumViewModel = hiltViewModel()) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Scaffold(
        topBar = {
            VoTopBar(stringResource(R.string.stickers_title), onBack = onBack) {
                HelpButton(
                    title = stringResource(R.string.help_stickers_title),
                    kid = stringResource(R.string.help_stickers_kid),
                    more = stringResource(R.string.help_stickers_more, Rewards.MID_ROUND, Rewards.FULL_ROUND, Rewards.PERFECT_MIN),
                )
            }
        },
    ) { padding ->
        val s = stats ?: return@Scaffold Centered(Modifier.padding(padding)) { CircularProgressIndicator() }
        val owned = Rewards.stickers(s)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { StatsCard(s, owned.size) }
            items(Sticker.entries) { StickerCell(it, it in owned, it.progress(s)) }
        }
    }
}

@Composable
private fun StatsCard(s: LearnerStats, owned: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(Icons.Filled.Star, StarGold, s.stars.toString(), pluralStringResource(R.plurals.reward_stars, s.stars, s.stars))
                Stat(
                    Icons.Filled.LocalFireDepartment,
                    Color(0xFFFF7043),
                    s.currentStreak.toString(),
                    pluralStringResource(R.plurals.reward_streak, s.currentStreak, s.currentStreak),
                )
                Stat(
                    Icons.Filled.CalendarMonth,
                    Color(0xFF5C6BC0),
                    s.learningDays.toString(),
                    pluralStringResource(R.plurals.progress_days, s.learningDays, s.learningDays),
                )
                Stat(Icons.Filled.Bolt, Color(0xFF29B6F6), s.bestBlitz.toString(), stringResource(R.string.blitz_best, s.bestBlitz))
            }
            if (s.bestStreak > 1) {
                Text(
                    pluralStringResource(R.plurals.progress_best_streak, s.bestStreak, s.bestStreak),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                stringResource(R.string.stickers_count, owned, Sticker.entries.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Stat(icon: ImageVector, tint: Color, value: String, desc: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics { contentDescription = desc }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(4.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun StickerCell(sticker: Sticker, owned: Boolean, progress: Int) {
    val look = sticker.look()
    val title = stringResource(look.title)
    val desc = stickerGoalText(sticker)
    val lockedText = stringResource(R.string.sticker_locked)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics(mergeDescendants = true) { if (!owned) stateDescription = lockedText },
    ) {
        StickerBadge(sticker, owned, size = 80.dp)
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Text(
            desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // Long goals: show how far it is, so a locked sticker is a target and not just a grey circle.
        if (!owned && sticker.goal > 1) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress.toFloat() / sticker.goal },
                modifier = Modifier.widthIn(max = 96.dp).fillMaxWidth(),
            )
            Text(
                stringResource(R.string.sticker_progress, progress, sticker.goal),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
