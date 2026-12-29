package de.volab.app.domain.sync

import de.volab.app.data.db.BatchEntity
import de.volab.app.data.db.Direction
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.game.Sticker
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Database rows ↔ synced fields. Only learning data is synced; per-device switches of a learner (import, online
 * AI), PIN, keys and settings never are. A review state is one field (the whole SM-2 state), so the latest review
 * wins as a whole; a session is one field too.
 */
object SyncCodec {
    fun reviewUid(vocabUid: String, direction: Direction) = "$vocabUid:${direction.name}"

    fun learner(e: LearnerEntity) = LocalRow(
        Kind.LEARNER,
        mapOf(
            "name" to str(e.name),
            "avatar" to JsonPrimitive(e.avatar),
            "created" to JsonPrimitive(e.createdAt),
            // Null (no badge) is sent too, so taking the badge off reaches the other devices.
            "badge" to (e.badge?.let(::str) ?: JsonNull),
        ),
        e.updatedAt,
    )

    fun language(e: LanguageEntity, learnerUid: String) = LocalRow(
        Kind.LANGUAGE,
        mapOf(P to str(learnerUid), "src" to str(e.sourceLocale), "tgt" to str(e.targetLocale), "name" to str(e.displayName)),
        e.updatedAt,
    )

    fun batch(e: BatchEntity, languageUid: String) = LocalRow(
        Kind.BATCH,
        mapOf(P to str(languageUid), "name" to str(e.name), "created" to JsonPrimitive(e.createdAt), "sort" to JsonPrimitive(e.sortIndex)),
        e.updatedAt,
    )

    fun vocab(e: VocabEntity, batchUid: String) = LocalRow(
        Kind.VOCAB,
        mapOf(
            P to str(batchUid),
            "s" to str(e.sourceText),
            "t" to str(e.targetText),
            "alt" to JsonArray(e.altTargets.map(::str)),
            "notes" to str(e.notes),
            "created" to JsonPrimitive(e.createdAt),
        ),
        e.updatedAt,
    )

    fun review(e: ReviewStateEntity, vocabUid: String) = LocalRow(
        Kind.REVIEW,
        mapOf(
            P to str(vocabUid),
            "s" to buildJsonObject {
                put("e", e.ease)
                put("i", e.intervalDays)
                put("due", e.dueAt)
                put("r", e.reps)
                put("l", e.lapses)
                put("q", e.lastResult)
            },
        ),
        e.updatedAt,
    )

    fun session(e: SessionEntity, learnerUid: String) = LocalRow(
        Kind.SESSION,
        mapOf(
            P to str(learnerUid),
            "s" to buildJsonObject {
                put("m", e.mode)
                put("a", e.startedAt)
                put("e", e.endedAt)
                put("c", e.correct)
                put("w", e.wrong)
            },
        ),
        e.updatedAt,
    )

    // --- back to rows ---------------------------------------------------------------------------------------------

    fun toLearner(r: Rec, base: LearnerEntity) = base.copy(
        name = r.str("name") ?: base.name,
        avatar = r.int("avatar") ?: base.avatar,
        createdAt = r.long("created") ?: base.createdAt,
        // Kept as written, even a sticker only a newer VoLab knows (it is just not drawn here, see Sticker.fromName):
        // replacing it would send a change back. Missing field (older VoLab): the local value stays.
        badge = if ("badge" in r.f) r.str("badge")?.take(Sticker.MAX_NAME) else base.badge,
    )

    fun toLanguage(uid: String, r: Rec, learnerId: Long, base: LanguageEntity?) = LanguageEntity(
        id = base?.id ?: 0,
        learnerId = learnerId,
        sourceLocale = r.str("src") ?: base?.sourceLocale.orEmpty(),
        targetLocale = r.str("tgt") ?: base?.targetLocale.orEmpty(),
        displayName = r.str("name") ?: base?.displayName.orEmpty(),
        uid = uid,
        updatedAt = maxOf(base?.updatedAt ?: 0, r.latest()),
    )

    fun toBatch(uid: String, r: Rec, languageId: Long, base: BatchEntity?) = BatchEntity(
        id = base?.id ?: 0,
        languageId = languageId,
        name = r.str("name") ?: base?.name.orEmpty(),
        createdAt = r.long("created") ?: base?.createdAt ?: 0,
        sortIndex = r.int("sort") ?: base?.sortIndex ?: 0,
        uid = uid,
        updatedAt = maxOf(base?.updatedAt ?: 0, r.latest()),
    )

    fun toVocab(uid: String, r: Rec, batchId: Long, base: VocabEntity?) = VocabEntity(
        id = base?.id ?: 0,
        batchId = batchId,
        sourceText = r.str("s") ?: base?.sourceText.orEmpty(),
        targetText = r.str("t") ?: base?.targetText.orEmpty(),
        altTargets = (r.f["alt"]?.v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: base?.altTargets.orEmpty(),
        notes = r.str("notes") ?: base?.notes.orEmpty(),
        createdAt = r.long("created") ?: base?.createdAt ?: 0,
        uid = uid,
        updatedAt = maxOf(base?.updatedAt ?: 0, r.latest()),
    )

    /**
     * Live records this version cannot store (a newer VoLab wrote values it does not understand). They are missing
     * locally for that reason only and must never count as deleted (audit M7). Languages, lessons and words always
     * fit (unknown fields fall back to defaults); unknown kinds are not live at all.
     */
    fun foreign(live: Map<String, Rec>): Set<String> = live.entries.filter { (uid, rec) ->
        when (rec.k) {
            Kind.REVIEW -> toReview(uid, rec, 0) == null
            Kind.SESSION -> toSession(uid, rec, 0, null) == null
            else -> false
        }
    }.mapTo(HashSet()) { it.key }

    /** Null if the record has no usable state (e.g. from a newer VoLab with other fields). */
    fun toReview(uid: String, r: Rec, vocabId: Long): ReviewStateEntity? {
        val direction = Direction.entries.firstOrNull { uid.endsWith(":${it.name}") } ?: return null
        val s = r.f["s"]?.v as? JsonObject ?: return null
        return ReviewStateEntity(
            vocabId = vocabId,
            direction = direction,
            ease = s.num("e")?.doubleOrNull ?: return null,
            intervalDays = s.num("i")?.intOrNull ?: return null,
            dueAt = s.num("due")?.longOrNull ?: return null,
            reps = s.num("r")?.intOrNull ?: 0,
            lapses = s.num("l")?.intOrNull ?: 0,
            lastResult = s.num("q")?.intOrNull,
            updatedAt = r.latest(),
        )
    }

    fun toSession(uid: String, r: Rec, learnerId: Long, base: SessionEntity?): SessionEntity? {
        val s = r.f["s"]?.v as? JsonObject ?: return null
        return SessionEntity(
            id = base?.id ?: 0,
            learnerId = learnerId,
            mode = (s["m"] as? JsonPrimitive)?.contentOrNull ?: return null,
            startedAt = s.num("a")?.longOrNull ?: return null,
            endedAt = s.num("e")?.longOrNull,
            correct = s.num("c")?.intOrNull ?: 0,
            wrong = s.num("w")?.intOrNull ?: 0,
            uid = uid,
            updatedAt = maxOf(base?.updatedAt ?: 0, r.latest()),
        )
    }

    private const val P = Rec.PARENT

    private fun str(s: String) = JsonPrimitive(s)

    private fun JsonObject.num(name: String): JsonPrimitive? = (this[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun Rec.prim(name: String): JsonPrimitive? = (f[name]?.v as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun Rec.str(name: String) = prim(name)?.takeIf { it.isString }?.content

    private fun Rec.int(name: String) = prim(name)?.intOrNull

    private fun Rec.long(name: String) = prim(name)?.longOrNull

    private fun Rec.latest() = f.values.maxOfOrNull { it.s.t } ?: 0
}
