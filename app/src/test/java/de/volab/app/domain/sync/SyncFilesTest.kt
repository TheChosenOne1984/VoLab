package de.volab.app.domain.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncFilesTest {
    private val key = SyncFiles.newKey()
    private val payload = SyncFiles.Payload(
        learner = "L",
        state = SyncState(mapOf("L" to Rec(Kind.LEARNER, mapOf("name" to Field(JsonPrimitive("Anna Geheim"), Stamp(1, "A")))))),
    )

    @Test
    fun `round trip, and the content is not readable on the server`() {
        val bytes = SyncFiles.encode(key, "abcdefgh.vls", payload)
        assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("Anna")
        assertThat(SyncFiles.decode(key, "abcdefgh.vls", bytes)).isEqualTo(payload)
    }

    @Test
    fun `wrong key, changed bytes and swapped file names are refused`() {
        val bytes = SyncFiles.encode(key, "abcdefgh.vls", payload)
        assertThrows(SyncError.WrongKey::class.java) { SyncFiles.decode(SyncFiles.newKey(), "abcdefgh.vls", bytes) }
        val tampered = bytes.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 1).toByte() }
        assertThrows(SyncError.WrongKey::class.java) { SyncFiles.decode(key, "abcdefgh.vls", tampered) }
        assertThrows(SyncError.WrongKey::class.java) { SyncFiles.decode(key, "zzzzzzzz.vls", bytes) }
        assertThrows(SyncError.Format::class.java) { SyncFiles.decode(key, "abcdefgh.vls", "hello world, not VoLab at all".toByteArray()) }
    }

    @Test
    fun `device file names are random and checked`() {
        val a = SyncFiles.newDeviceFile()
        assertThat(SyncFiles.isDeviceFile(a)).isTrue()
        assertThat(a).isNotEqualTo(SyncFiles.newDeviceFile())
        assertThat(SyncFiles.isDeviceFile("../etc/passwd.vls")).isFalse()
        assertThat(SyncFiles.isDeviceFile("notes.txt")).isFalse()
    }

    @Test
    fun `recovery code round trip, forgiving input, typos caught`() {
        val folderId = SyncFiles.newFolderId()
        val code = RecoveryCode.encode(folderId, key)
        val parts = RecoveryCode.parse(code)!!
        assertThat(parts.folder).isEqualTo(SyncFiles.folderName(folderId))
        assertThat(parts.key).isEqualTo(key)
        assertThat(RecoveryCode.parse(code.lowercase().replace(" ", "-"))!!.key).isEqualTo(key)
        assertThat(RecoveryCode.folderId(parts.folder)).isEqualTo(folderId)
        // One wrong character is noticed.
        val i = code.indexOfFirst { it != ' ' }
        val typo = code.replaceRange(i, i + 1, if (code[i] == 'A') "B" else "A")
        assertThat(RecoveryCode.parse(typo)).isNull()
        assertThat(RecoveryCode.parse("ABCD")).isNull()
        assertThat(parts.toString()).doesNotContain(code.take(8))
    }

    @Test
    fun `pairing code round trip, its toString shows no secrets`() {
        val invite = SyncInvite.of("https://cloud.example/dav/", "anna", "pa55word", "VoLab-ABCDEFGH", key)
        val text = SyncInvite.encode(invite)
        assertThat(text).startsWith(SyncInvite.PREFIX)
        val back = SyncInvite.parse(text)!!
        assertThat(back.p).isEqualTo("pa55word")
        assertThat(back.key).isEqualTo(key)
        assertThat(back.toString()).doesNotContain("pa55word")
        assertThat(SyncTarget.of(back).toString()).doesNotContain("pa55word")
        assertThat(SyncInvite.parse("VLKEY1:abc")).isNull()
        assertThat(SyncInvite.parse(SyncInvite.PREFIX + "!!!")).isNull()
    }

    @Test
    fun base32() {
        val data = byteArrayOf(0, 1, 2, -1, 127, -128, 42)
        assertThat(Base32.decode(Base32.encode(data))).isEqualTo(data)
        assertThat(Base32.decode("not base32 !")).isNull()
    }
}
