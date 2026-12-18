package de.volab.app.data.settings

import de.volab.app.duel.game.DuelModeKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
enum class DuelOutcome { WON, LOST, DRAW, TEAM_WON, TEAM_LOST }

/** One played duel, stored only on this device (Addendum 02: device name, date, mode, score; deletable). */
@Serializable
data class DuelHistoryEntry(
    val learnerId: Long,
    val at: Long,
    val opponent: String,
    val mode: DuelModeKind,
    val myScore: Int,
    val theirScore: Int,
    val outcome: DuelOutcome,
)

/** The history is a short JSON list in the settings store: no database table, wiped with all other settings. */
object DuelHistory {
    const val MAX = 50

    val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(DuelHistoryEntry.serializer())

    fun decode(raw: String?): List<DuelHistoryEntry> = raw?.let {
        runCatching { json.decodeFromString(serializer, it) }.getOrNull()
    }.orEmpty()

    fun encode(entries: List<DuelHistoryEntry>): String = json.encodeToString(serializer, entries.take(MAX))
}
