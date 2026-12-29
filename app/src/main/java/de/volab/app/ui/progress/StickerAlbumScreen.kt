package de.volab.app.ui.progress

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.domain.game.LearnerStats
import de.volab.app.domain.game.Rewards
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.Centered
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.StickersRoute
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class StickerAlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val progress: ProgressRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<StickersRoute>()
    private val _stats = MutableStateFlow<LearnerStats?>(null)
    val stats: StateFlow<LearnerStats?> = _stats.asStateFlow()
    val learner: StateFlow<LearnerEntity?> =
        library.observeLearner(route.learnerId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() = viewModelScope.launch {
        val stats = progress.stats(route.learnerId)
        _stats.value = stats
        // A sticker that is no longer reached (fewer flowers after deleting words) comes off the avatar.
        val worn = Sticker.fromName(library.getLearner(route.learnerId)?.badge)
        if (worn != null && !worn.reached(stats)) library.setBadge(route.learnerId, null)
    }

    /** Only stickers the child has can be worn. */
    fun wear(sticker: Sticker?) = viewModelScope.launch {
        val stats = _stats.value ?: return@launch
        if (sticker == null || sticker.reached(stats)) library.setBadge(route.learnerId, sticker)
    }
}

@Composable
fun StickerAlbumScreen(onBack: () -> Unit, vm: StickerAlbumViewModel = hiltViewModel()) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val learner by vm.learner.collectAsStateWithLifecycle()
    val worn = Sticker.fromName(learner?.badge)
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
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
            items(Sticker.entries) { st ->
                val has = st in owned
                StickerCell(st, has, st.progress(s), worn = st == worn, onClick = if (has) ({ chosen = st.name }) else null)
            }
        }
        val pick = Sticker.fromName(chosen)?.takeIf { it in owned }
        val l = learner
        if (pick != null && l != null) {
            WearDialog(
                sticker = pick,
                learner = l,
                worn = pick == worn,
                onWear = {
                    vm.wear(if (pick == worn) null else pick)
                    chosen = null
                },
                onDismiss = { chosen = null },
            )
        }
    }
}

/** Shows the avatar with the sticker on it before the child decides. */
@Composable
private fun WearDialog(sticker: Sticker, learner: LearnerEntity, worn: Boolean, onWear: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Avatar(learner.name, learner.avatar, size = 96.dp, badge = sticker) },
        title = { Text(stringResource(sticker.look().title), textAlign = TextAlign.Center) },
        text = {
            Text(
                stringResource(if (worn) R.string.sticker_worn_text else R.string.sticker_wear_question),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = onWear, modifier = Modifier.testTag("sticker_wear_confirm")) {
                Text(stringResource(if (worn) R.string.sticker_take_off else R.string.sticker_wear))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_back)) } },
    )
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
            if (owned > 0) {
                Text(
                    stringResource(R.string.sticker_wear_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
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
private fun StickerCell(sticker: Sticker, owned: Boolean, progress: Int, worn: Boolean, onClick: (() -> Unit)?) {
    val look = sticker.look()
    val title = stringResource(look.title)
    val desc = stickerGoalText(sticker)
    val lockedText = stringResource(R.string.sticker_locked)
    val wornText = stringResource(R.string.sticker_worn)
    val wearLabel = stringResource(R.string.sticker_wear)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = wearLabel, onClick = onClick) else Modifier,
            )
            .testTag("sticker_${sticker.name}")
            .semantics(mergeDescendants = true) {
                when {
                    !owned -> stateDescription = lockedText
                    worn -> stateDescription = wornText
                }
            },
    ) {
        StickerBadge(sticker, owned, size = 80.dp)
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        if (worn) {
            Text(
                wornText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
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
