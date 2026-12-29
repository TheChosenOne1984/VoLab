package de.volab.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.VoTopBar
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class HomeViewModel @Inject constructor(repo: LibraryRepository) : ViewModel() {
    /** null while loading. */
    val learners: StateFlow<List<LearnerEntity>?> = repo.observeLearners()
        .map<List<LearnerEntity>, List<LearnerEntity>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun HomeScreen(onLearner: (Long) -> Unit, onParent: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val learners by viewModel.learners.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            VoTopBar(
                title = stringResource(R.string.home_title),
                onBack = null,
                logo = true,
                actions = {
                    IconButton(onClick = onParent, modifier = Modifier.size(KidTouchTarget)) {
                        Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.parent_area))
                    }
                },
            )
        },
    ) { padding ->
        val list = learners
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState(
                icon = Icons.Filled.People,
                text = stringResource(R.string.home_empty),
                modifier = Modifier.padding(padding),
            ) {
                BigButton(stringResource(R.string.parent_area_open), onClick = onParent, icon = Icons.Filled.Lock)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.home_who),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                items(list, key = { it.id }) { learner -> LearnerTile(learner) { onLearner(learner.id) } }
            }
        }
    }
}

@Composable
private fun LearnerTile(learner: LearnerEntity, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(learner.name, learner.avatar, size = 96.dp, badge = Sticker.fromName(learner.badge))
            Spacer(Modifier.size(12.dp))
            Text(
                learner.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
