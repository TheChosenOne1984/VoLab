package de.volab.app.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import de.volab.app.data.repo.GardenPlant
import de.volab.app.data.repo.ProgressRepository
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.game.PlantStage
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Centered
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.GardenRoute
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.nav.toIdString
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
class GardenViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val progress: ProgressRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val route = savedStateHandle.toRoute<GardenRoute>()
    private val _plants = MutableStateFlow<List<GardenPlant>?>(null)
    val plants: StateFlow<List<GardenPlant>?> = _plants.asStateFlow()

    fun refresh() = viewModelScope.launch {
        // Flowers first, seeds last: the garden looks best at the top.
        _plants.value =
            progress.garden(route.languageId).sortedWith(
                compareByDescending<GardenPlant> {
                    it.stage
                }.thenBy { it.vocab.sourceText.lowercase() },
            )
    }

    /**
     * "Jetzt gießen": exactly the thirsty words, each in the direction that is due ("Gemischt" prefers it), with the
     * last used way of answering. Speaking and games fall back to the flash card: they are not right for every
     * language and direction, and the garden is about reviewing.
     */
    fun water(onRoute: (LearnSessionRoute) -> Unit) = viewModelScope.launch {
        val thirsty = _plants.value.orEmpty().filter { it.thirsty }.map { it.vocab.id }
        if (thirsty.isEmpty()) return@launch
        val last = settings.settings.first().lastAnswerType
        val type = if (last in WATER_TYPES) last else AnswerType.FLASHCARD
        onRoute(
            LearnSessionRoute(
                languageId = route.languageId,
                batchIds = "",
                order = StudyOrder.SPACED.name,
                direction = StudyDirection.MIXED.name,
                answerType = type.name,
                vocabIds = thirsty.toIdString(),
            ),
        )
    }

    private companion object {
        val WATER_TYPES = setOf(AnswerType.FLASHCARD, AnswerType.TYPED, AnswerType.MULTIPLE_CHOICE, AnswerType.SCRAMBLE)
    }
}

/** Vocabulary garden: every word as a plant, grown by the review state. */
@Composable
fun GardenScreen(onBack: () -> Unit, onWater: (LearnSessionRoute) -> Unit, vm: GardenViewModel = hiltViewModel()) {
    val plants by vm.plants.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    Scaffold(
        topBar = {
            VoTopBar(stringResource(R.string.garden_title), onBack = onBack) {
                HelpButton(
                    title = stringResource(R.string.help_garden_title),
                    kid = stringResource(R.string.help_garden_kid),
                    more = stringResource(R.string.help_garden_more),
                )
            }
        },
    ) { padding ->
        val list = plants
        when {
            list == null -> Centered(Modifier.padding(padding)) { CircularProgressIndicator() }
            list.isEmpty() -> EmptyState(Icons.Filled.LocalFlorist, stringResource(R.string.garden_empty), Modifier.padding(padding))
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) { GardenHeader(list) { vm.water(onWater) } }
                items(list, key = { it.vocab.id }) { PlantCell(it) }
            }
        }
    }
}

@Composable
private fun GardenHeader(plants: List<GardenPlant>, onWater: () -> Unit) {
    val thirsty = plants.count { it.thirsty }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.garden_desc), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PlantStage.entries.reversed().forEach { stage ->
                val n = plants.count { it.stage == stage }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Plant(stage, seed = stage.ordinal.toLong(), Modifier.size(40.dp))
                    Text("$n", style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(stage.label()), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (thirsty > 0) {
            BigButton(
                "${stringResource(R.string.garden_water)} ($thirsty)",
                onClick = onWater,
                icon = Icons.Filled.WaterDrop,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlantCell(p: GardenPlant) {
    val stageName = stringResource(p.stage.label())
    val thirstyText = stringResource(R.string.garden_thirsty)
    val state = listOfNotNull(stageName, thirstyText.takeIf { p.thirsty }).joinToString(", ")
    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFEFF7E8),
            // The light card stays light in dark mode, so the text must stay dark too (audit M11).
            contentColor = Color(0xFF1B2E1B),
        ),
        modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = state },
    ) {
        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Plant(p.stage, p.vocab.id, Modifier.size(72.dp))
                if (p.thirsty) {
                    Icon(
                        Icons.Filled.WaterDrop,
                        contentDescription = null,
                        tint = Color(0xFF2196F3),
                        modifier = Modifier.size(20.dp).align(Alignment.TopEnd),
                    )
                }
            }
            Text(
                p.vocab.sourceText,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                p.vocab.targetText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

fun PlantStage.label() = when (this) {
    PlantStage.SEED -> R.string.garden_stage_seed
    PlantStage.SPROUT -> R.string.garden_stage_sprout
    PlantStage.PLANT -> R.string.garden_stage_plant
    PlantStage.BUD -> R.string.garden_stage_bud
    PlantStage.FLOWER -> R.string.garden_stage_flower
}

private val PetalColors =
    listOf(Color(0xFFEC407A), Color(0xFFAB47BC), Color(0xFFFF7043), Color(0xFFFFCA28), Color(0xFF42A5F5), Color(0xFFEF5350))
private val Leaf = Color(0xFF43A047)
private val Stem = Color(0xFF2E7D32)
private val Pot = Color(0xFFC1693C)
private val Soil = Color(0xFF5D4037)

/** A small plant in a pot, drawn by stage. [seed] picks the flower colour, so each word keeps its own. */
@Composable
fun Plant(stage: PlantStage, seed: Long, modifier: Modifier) {
    val petal = PetalColors[(seed % PetalColors.size).toInt().let { if (it < 0) -it else it }]
    Canvas(modifier) { drawPlant(stage, petal) }
}

private fun DrawScope.drawPlant(stage: PlantStage, petal: Color) {
    val w = size.width
    val h = size.height
    // Pot
    val potTop = h * 0.72f
    val pot = Path().apply {
        moveTo(w * 0.28f, potTop)
        lineTo(w * 0.72f, potTop)
        lineTo(w * 0.66f, h * 0.98f)
        lineTo(w * 0.34f, h * 0.98f)
        close()
    }
    drawPath(pot, Pot)
    drawRoundRect(
        Pot,
        topLeft = Offset(w * 0.24f, potTop - h * 0.05f),
        size = Size(w * 0.52f, h * 0.08f),
        cornerRadius = CornerRadius(
            w * 0.03f,
        ),
    )
    drawOval(Soil, topLeft = Offset(w * 0.3f, potTop - h * 0.04f), size = Size(w * 0.4f, h * 0.05f))
    val base = Offset(w / 2, potTop - h * 0.02f)

    fun stem(height: Float) = drawLine(Stem, base, Offset(w / 2, base.y - h * height), strokeWidth = w * 0.035f)

    fun leaf(y: Float, left: Boolean, len: Float) {
        val cx = w / 2 + (if (left) -1 else 1) * w * len / 2
        rotate(if (left) -30f else 30f, pivot = Offset(cx, base.y - h * y)) {
            drawOval(Leaf, topLeft = Offset(cx - w * len / 2, base.y - h * y - h * 0.045f), size = Size(w * len, h * 0.09f))
        }
    }
    when (stage) {
        PlantStage.SEED -> drawOval(Color(0xFF8D6E63), topLeft = Offset(w * 0.44f, base.y - h * 0.06f), size = Size(w * 0.12f, h * 0.08f))
        PlantStage.SPROUT -> {
            stem(0.14f)
            leaf(0.14f, true, 0.16f)
            leaf(0.14f, false, 0.16f)
        }
        PlantStage.PLANT -> {
            stem(0.34f)
            leaf(0.14f, true, 0.22f)
            leaf(0.22f, false, 0.22f)
            leaf(0.32f, true, 0.18f)
            leaf(0.34f, false, 0.16f)
        }
        PlantStage.BUD -> {
            stem(0.5f)
            leaf(0.14f, true, 0.24f)
            leaf(0.24f, false, 0.24f)
            leaf(0.36f, true, 0.2f)
            val top = Offset(w / 2, base.y - h * 0.54f)
            drawOval(petal, topLeft = Offset(top.x - w * 0.07f, top.y - h * 0.08f), size = Size(w * 0.14f, h * 0.14f))
            drawOval(Leaf, topLeft = Offset(top.x - w * 0.08f, top.y), size = Size(w * 0.16f, h * 0.06f))
        }
        PlantStage.FLOWER -> {
            stem(0.5f)
            leaf(0.14f, true, 0.24f)
            leaf(0.24f, false, 0.24f)
            leaf(0.36f, true, 0.2f)
            val c = Offset(w / 2, base.y - h * 0.56f)
            val r = w * 0.11f
            for (i in 0 until 6) {
                val a = Math.toRadians(i * 60.0)
                drawCircle(
                    petal,
                    radius = r,
                    center = Offset(
                        c.x + (r * 1.1f * Math.cos(a)).toFloat(),
                        c.y + (r * 1.1f * Math.sin(a)).toFloat(),
                    ),
                )
            }
            drawCircle(Color(0xFFFFD54F), radius = r * 0.9f, center = c)
            drawCircle(Color(0xFFF9A825), radius = r * 0.9f, center = c, style = Stroke(w * 0.015f))
        }
    }
}
