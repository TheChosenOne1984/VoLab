package de.volab.app.domain.sync

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class SyncStateTest {
    private fun rec(kind: String, parent: String?, vararg fields: Pair<String, Pair<String, Stamp>>) = Rec(
        kind,
        buildMap {
            parent?.let { put(Rec.PARENT, Field(JsonPrimitive(it), Stamp(1, "x"))) }
            fields.forEach { (name, v) -> put(name, Field(JsonPrimitive(v.first), v.second)) }
        },
    )

    private fun randomState(r: Random): SyncState {
        val uids = listOf("a", "b", "c", "d")
        val records = HashMap<String, Rec>()
        val tombs = HashMap<String, Stamp>()
        for (uid in uids) {
            when (r.nextInt(3)) {
                0 -> Unit
                1 -> records[uid] = rec(
                    Kind.VOCAB,
                    "batch",
                    "s" to ("v${r.nextInt(3)}" to Stamp(r.nextLong(1, 5), "d${r.nextInt(2)}")),
                    "t" to ("w${r.nextInt(3)}" to Stamp(r.nextLong(1, 5), "d${r.nextInt(2)}")),
                )
                else -> tombs[uid] = Stamp(r.nextLong(1, 5), "d${r.nextInt(2)}")
            }
        }
        return SyncState(records, tombs).merge(SyncState()).let { SyncState().merge(it) }
    }

    @Test
    fun `merge is commutative, associative and idempotent`() {
        val r = Random(7)
        repeat(500) {
            val a = randomState(r)
            val b = randomState(r)
            val c = randomState(r)
            assertThat(a.merge(b)).isEqualTo(b.merge(a))
            assertThat(a.merge(b).merge(c)).isEqualTo(a.merge(b.merge(c)))
            assertThat(a.merge(a)).isEqualTo(SyncState().merge(a))
        }
    }

    @Test
    fun `later stamp wins per field, ties by device`() {
        val a = SyncState(mapOf("v" to rec(Kind.VOCAB, "b", "s" to ("Hund" to Stamp(5, "A")), "t" to ("dog" to Stamp(9, "A")))))
        val b = SyncState(mapOf("v" to rec(Kind.VOCAB, "b", "s" to ("Hund!" to Stamp(6, "B")), "t" to ("hound" to Stamp(9, "B")))))
        val m = a.merge(b).records.getValue("v")
        assertThat((m.f.getValue("s").v as JsonPrimitive).content).isEqualTo("Hund!")
        assertThat((m.f.getValue("t").v as JsonPrimitive).content).isEqualTo("hound")
    }

    @Test
    fun `deletion is final, even against a later edit`() {
        val edited = SyncState(mapOf("v" to rec(Kind.VOCAB, "b", "s" to ("Hund" to Stamp(100, "A")))))
        val deleted = SyncState(tombs = mapOf("v" to Stamp(1, "B")))
        assertThat(edited.merge(deleted).records).isEmpty()
        assertThat(deleted.merge(edited).tombs).containsKey("v")
    }

    @Test
    fun `children of a deleted parent are not live`() {
        val s = SyncState(
            mapOf(
                "L" to rec(Kind.LEARNER, null, "name" to ("Anna" to Stamp(1, "A"))),
                "lang" to rec(Kind.LANGUAGE, "L"),
                "batch" to rec(Kind.BATCH, "lang"),
                "v" to rec(Kind.VOCAB, "batch"),
                "other" to rec(Kind.VOCAB, "missing"),
                "wrongKind" to rec(Kind.VOCAB, "lang"),
            ),
        )
        assertThat(s.live("L").keys).containsExactly("L", "lang", "batch", "v")
        val gone = s.merge(SyncState(tombs = mapOf("batch" to Stamp(2, "B"))))
        assertThat(gone.live("L").keys).containsExactly("L", "lang")
        assertThat(s.live("someoneElse")).isEmpty()
    }

    @Test
    fun `local changes get stamps later than what was seen, unchanged fields keep theirs`() {
        val shadow = SyncState(
            mapOf(
                "L" to rec(Kind.LEARNER, null, "name" to ("Anna" to Stamp(5_000, "B")), "avatar" to ("1" to Stamp(7, "B"))),
            ),
        )
        // This device's clock is behind (updatedAt 10 < 5000): the edit must still win over what it replaced.
        val local = mapOf("L" to LocalRow(Kind.LEARNER, mapOf("name" to JsonPrimitive("Anni"), "avatar" to JsonPrimitive("1")), 10))
        val mine = SyncState.withLocal(shadow, "L", local, "A", now = 20)
        val f = mine.records.getValue("L").f
        assertThat(f.getValue("name").s).isEqualTo(Stamp(5_001, "A"))
        assertThat(f.getValue("avatar").s).isEqualTo(Stamp(7, "B"))
        assertThat(
            SyncState.withLocal(
                shadow,
                "L",
                mapOf(
                    "L" to local.getValue("L").copy(values = mapOf("name" to JsonPrimitive("Anna"), "avatar" to JsonPrimitive("1"))),
                ),
                "A",
                20,
            ),
        )
            .isEqualTo(shadow)
    }

    @Test
    fun `records this version cannot store are kept, not deleted (audit M7)`() {
        // A review from a newer VoLab: its state has no ease ("e") this version could read.
        val newer = Rec(
            Kind.REVIEW,
            mapOf(
                Rec.PARENT to Field(JsonPrimitive("w"), Stamp(1, "B")),
                "s" to Field(buildJsonObject { put("i", 6) }, Stamp(5, "B")),
            ),
        )
        val shadow = SyncState(
            mapOf(
                "L" to rec(Kind.LEARNER, null),
                "lang" to rec(Kind.LANGUAGE, "L"),
                "b" to rec(Kind.BATCH, "lang"),
                "w" to rec(Kind.VOCAB, "b"),
                "w:SRC_TO_TGT" to newer,
            ),
        )
        val keep = SyncCodec.foreign(shadow.live("L"))
        assertThat(keep).containsExactly("w:SRC_TO_TGT")
        val local = (
            mapOf(
                "L" to LocalRow(Kind.LEARNER, emptyMap(), 0),
                "lang" to LocalRow(Kind.LANGUAGE, mapOf(Rec.PARENT to JsonPrimitive("L")), 0),
                "b" to LocalRow(Kind.BATCH, mapOf(Rec.PARENT to JsonPrimitive("lang")), 0),
                "w" to LocalRow(Kind.VOCAB, mapOf(Rec.PARENT to JsonPrimitive("b")), 0),
            )
            )
        val mine = SyncState.withLocal(shadow, "L", local, "A", now = 99, keep = keep)
        assertThat(mine.tombs).isEmpty()
        assertThat(mine.records).containsKey("w:SRC_TO_TGT")
    }

    @Test
    fun `values a newer version added inside a field stay when this version writes it`() {
        val shadow = SyncState(
            mapOf(
                "L" to Rec(
                    Kind.LEARNER,
                    mapOf(
                        "s" to Field(
                            buildJsonObject {
                                put("a", 1)
                                put("new", "x")
                            },
                            Stamp(5, "B"),
                        ),
                    ),
                ),
            ),
        )
        val same = mapOf("L" to LocalRow(Kind.LEARNER, mapOf("s" to buildJsonObject { put("a", 1) }), 0))
        assertThat(SyncState.withLocal(shadow, "L", same, "A", now = 9)).isEqualTo(shadow)
        val changed = mapOf("L" to LocalRow(Kind.LEARNER, mapOf("s" to buildJsonObject { put("a", 2) }), 0))
        val f = SyncState.withLocal(shadow, "L", changed, "A", now = 9).records.getValue("L").f.getValue("s")
        assertThat(f.v).isEqualTo(
            buildJsonObject {
                put("a", 2)
                put("new", "x")
            },
        )
    }

    @Test
    fun `rows gone locally become tombstones, new rows records`() {
        val shadow = SyncState(mapOf("L" to rec(Kind.LEARNER, null), "lang" to rec(Kind.LANGUAGE, "L")))
        val local = mapOf(
            "L" to LocalRow(Kind.LEARNER, emptyMap(), 0),
            "lang2" to LocalRow(Kind.LANGUAGE, mapOf(Rec.PARENT to JsonPrimitive("L")), 50),
        )
        val mine = SyncState.withLocal(shadow, "L", local, "A", now = 99)
        assertThat(mine.tombs).containsExactly("lang", Stamp(99, "A"))
        assertThat(mine.records.keys).containsExactly("L", "lang2")
        assertThat(mine.records.getValue("lang2").f.getValue(Rec.PARENT).s).isEqualTo(Stamp(50, "A"))
    }
}
