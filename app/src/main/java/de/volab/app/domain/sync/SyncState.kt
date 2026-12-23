package de.volab.app.domain.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * When a field value was set and on which device. Later [t] wins; on a tie the larger device id, so every device
 * decides the same way.
 */
@Serializable
data class Stamp(val t: Long, val d: String) : Comparable<Stamp> {
    override fun compareTo(other: Stamp): Int = compareValuesBy(this, other, Stamp::t, Stamp::d)
}

@Serializable
data class Field(val v: JsonElement, val s: Stamp)

/** One synced row: its kind (see [Kind]) and its fields, each with its own [Stamp]. */
@Serializable
data class Rec(val k: String, val f: Map<String, Field>) {
    /** Uid of the parent row (learner of a language, language of a lesson, …), or null for the learner. */
    val parent: String? get() = (f[PARENT]?.v as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        const val PARENT = "p"
    }
}

/** Kinds of synced rows, parents before children. */
object Kind {
    const val LEARNER = "learner"
    const val LANGUAGE = "language"
    const val BATCH = "batch"
    const val VOCAB = "vocab"
    const val REVIEW = "review"
    const val SESSION = "session"

    /** Which kind a parent of [kind] must be (null: no parent). */
    fun parentKind(kind: String): String? = when (kind) {
        LANGUAGE, SESSION -> LEARNER
        BATCH -> LANGUAGE
        VOCAB -> BATCH
        REVIEW -> VOCAB
        else -> null
    }

    val ORDER = listOf(LEARNER, LANGUAGE, BATCH, VOCAB, REVIEW, SESSION)
}

/**
 * Everything of one learner as a state-based CRDT: per field "last writer wins", deletions are final (tombstones).
 * [merge] is commutative, associative and idempotent, so devices end up with the same data however often and in
 * whichever order they exchange their states. Each device uploads its whole merged state as its own file; nobody
 * ever overwrites another device's file.
 */
@Serializable
data class SyncState(val records: Map<String, Rec> = emptyMap(), val tombs: Map<String, Stamp> = emptyMap()) {
    fun merge(other: SyncState): SyncState {
        if (other.records.isEmpty() && other.tombs.isEmpty()) return this
        val tombs = HashMap(tombs)
        other.tombs.forEach { (uid, s) -> tombs.merge(uid, s) { a, b -> maxOf(a, b) } }
        val records = HashMap<String, Rec>()
        for (uid in records.keys + this.records.keys + other.records.keys) {
            if (uid in tombs) continue
            val a = this.records[uid]
            val b = other.records[uid]
            records[uid] = when {
                a == null -> b!!
                b == null -> a
                else -> mergeRec(a, b)
            }
        }
        return SyncState(records, tombs)
    }

    private fun mergeRec(a: Rec, b: Rec): Rec {
        val fields = HashMap(a.f)
        b.f.forEach { (name, fb) -> fields.merge(name, fb) { x, y -> if (wins(y, x)) y else x } }
        // The kind never changes; keep the smaller one if two devices disagree (cannot happen with random uids).
        return Rec(minOf(a.k, b.k), fields)
    }

    /** Later stamp wins; equal stamps (should not happen) are decided by the value, so every device agrees. */
    private fun wins(y: Field, x: Field): Boolean {
        val c = y.s.compareTo(x.s)
        return c > 0 || (c == 0 && y.v.toString() > x.v.toString())
    }

    /**
     * Rows that exist for real: not deleted and every parent up to the learner [learnerUid] exists with the right
     * kind. Children of a deleted parent disappear with it (like the cascade in the database).
     */
    fun live(learnerUid: String): Map<String, Rec> {
        val result = HashMap<String, Rec>()
        val byKind = records.entries.groupBy { it.value.k }
        for (kind in Kind.ORDER) {
            for ((uid, rec) in byKind[kind].orEmpty()) {
                val ok = when (val pk = Kind.parentKind(kind)) {
                    null -> uid == learnerUid
                    else -> rec.parent?.let { result[it]?.k == pk } == true
                }
                if (ok) result[uid] = rec
            }
        }
        return result
    }

    /** Highest stamp time in this state (to report "last change"). */
    fun latest(): Long = maxOf(records.values.maxOfOrNull { r -> r.f.values.maxOf { it.s.t } } ?: 0, tombs.values.maxOfOrNull { it.t } ?: 0)

    companion object {
        /**
         * Turns the current local rows into changes on top of [shadow] (the state this device merged last time):
         * - a field whose value differs from the shadow gets a new stamp from [device]. Its time is the row's
         *   `updatedAt`, but always later than the shadow's stamp: the local value was written after that one was
         *   seen, so it must win over it (a hybrid clock per field: wrong device clocks cannot undo a newer edit);
         * - a live row of the shadow that is gone locally becomes a tombstone;
         * - unchanged fields keep their stamps, so a device that changed nothing changes nothing.
         */
        /**
         * [keep]: live records this version cannot store locally (from a newer VoLab, see [SyncCodec.foreign]). They
         * are missing from [local] for that reason only, so they are kept, never taken as deleted (audit M7).
         */
        fun withLocal(
            shadow: SyncState,
            learnerUid: String,
            local: Map<String, LocalRow>,
            device: String,
            now: Long,
            keep: Set<String> = emptySet(),
        ): SyncState {
            val records = HashMap(shadow.records)
            val tombs = HashMap(shadow.tombs)
            for ((uid, row) in local) {
                if (uid in tombs) continue
                val old = shadow.records[uid]
                val fields = HashMap(old?.f.orEmpty())
                var changed = false
                for ((name, local) in row.values) {
                    val prev = old?.f?.get(name)
                    // Sub-values this version does not know (a newer VoLab added them) stay as they are (audit M7).
                    val prevObject = prev?.v as? JsonObject
                    val value = if (prevObject != null && local is JsonObject) JsonObject(prevObject + local) else local
                    if (prev != null && prev.v == value) continue
                    val t = maxOf(row.updatedAt, (prev?.s?.t ?: 0) + 1, 1)
                    fields[name] = Field(value, Stamp(t, device))
                    changed = true
                }
                if (changed || old == null) records[uid] = Rec(row.kind, fields)
            }
            for (uid in shadow.live(learnerUid).keys) {
                if (uid !in local && uid !in keep) {
                    tombs[uid] = Stamp(maxOf(now, 1), device)
                    records.remove(uid)
                }
            }
            return SyncState(records, tombs)
        }
    }
}

/** A local row as field values (see [SyncCodec]) plus the time it was last changed on this device. */
data class LocalRow(val kind: String, val values: Map<String, JsonElement>, val updatedAt: Long)
