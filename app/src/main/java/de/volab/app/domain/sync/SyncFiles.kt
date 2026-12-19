package de.volab.app.domain.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Why a sync did not work. [code] is stored (short, no personal data) and mapped to a message in the UI. */
sealed class SyncError(val code: String) : Exception(code) {
    class Network : SyncError("network")

    class Auth : SyncError("auth")

    class NotFound : SyncError("not_found")

    class Server(val status: Int) : SyncError("server_$status")

    /** A file could not be decrypted: wrong key (other sync space) or changed on the server. */
    class WrongKey : SyncError("wrong_key")

    /** A file is not a VoLab sync file or from a newer VoLab. */
    class Format : SyncError("format")

    /** The address is not allowed (plain http outside the local network). */
    class Address : SyncError("address")

    /** Nothing to connect to yet: the folder has no VoLab data. */
    class Empty : SyncError("empty")

    /** The learner of these files is already on this device. */
    class AlreadyHere : SyncError("already_here")

    /** Login or key missing on this device: the sync has to be set up again. */
    class Setup : SyncError("setup")

    /** The data kept changing while syncing; the next run will do it. */
    class Busy : SyncError("busy")

    /** The address is not a WebDAV folder: e.g. it leads to a login page (redirect) or answers with a web page. */
    class NotWebDav : SyncError("not_webdav")

    /**
     * Nothing can be made or found at the address, but these addresses look right: subfolders of it (IServ: "Home"),
     * or, with [found], WebDAV addresses VoLab found nearby. Full addresses, one of them is probably meant.
     */
    class ChooseFolder(val urls: List<String>, val found: Boolean = false) : SyncError(if (found) "found_webdav" else "choose_folder")
}

/**
 * One device's file on the server: `VLS1` | 12-byte nonce | AES-256-GCM(gzip(JSON)). The file name is bound in as
 * associated data, so a file cannot be swapped for another one unnoticed. The key never leaves the devices (only
 * inside the pairing QR code and the recovery code).
 */
object SyncFiles {
    const val EXT = ".vls"
    const val FORMAT = 1
    private val MAGIC = "VLS1".toByteArray()
    private const val NONCE = 12
    private const val TAG_BITS = 128

    /** Upper bound for one decrypted file (a learner with tens of thousands of words stays far below). */
    const val MAX_PLAIN = 32 * 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    @Serializable
    data class Payload(val v: Int = FORMAT, val learner: String, val state: SyncState)

    fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun encode(key: ByteArray, name: String, payload: Payload): ByteArray {
        val plain = gzip(json.encodeToString(Payload.serializer(), payload).toByteArray())
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad(name))
        return MAGIC + nonce + cipher.doFinal(plain)
    }

    fun decode(key: ByteArray, name: String, bytes: ByteArray): Payload {
        if (bytes.size < MAGIC.size + NONCE + 16 || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw SyncError.Format()
        val nonce = bytes.copyOfRange(MAGIC.size, MAGIC.size + NONCE)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad(name))
        val plain = try {
            cipher.doFinal(bytes, MAGIC.size + NONCE, bytes.size - MAGIC.size - NONCE)
        } catch (_: AEADBadTagException) {
            throw SyncError.WrongKey()
        }
        val payload = try {
            json.decodeFromString(Payload.serializer(), String(gunzip(plain), Charsets.UTF_8))
        } catch (e: SyncError) {
            throw e
        } catch (_: Exception) {
            throw SyncError.Format()
        }
        if (payload.v > FORMAT) throw SyncError.Format()
        return payload
    }

    private fun aad(name: String) = "VLS1/$name".toByteArray()

    private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    private fun gunzip(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(b)).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_PLAIN) throw SyncError.Format()
            }
        }
        return out.toByteArray()
    }

    private val DEVICE_FILE = Regex("[a-z2-7]{8,32}\\.vls")

    /** Only files named like VoLab names them are read (names come from the server). */
    fun isDeviceFile(name: String) = DEVICE_FILE.matches(name)

    /** Random name for this device's file: says nothing about the device or the child. */
    fun newDeviceFile(): String = Base32.encode(ByteArray(10).also(random::nextBytes)).lowercase() + EXT

    /** Random folder name; its 5 random bytes are part of the recovery code. */
    fun newFolderId(): ByteArray = ByteArray(FOLDER_BYTES).also(random::nextBytes)

    fun folderName(id: ByteArray) = "VoLab-" + Base32.encode(id)

    const val FOLDER_BYTES = 5

    internal val b64: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
}

/** RFC 4648 base32 without padding. Reading forgives lower case, spaces, dashes and 0/1/8 for O/I/B. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun decode(text: String): ByteArray? {
        val clean = text.uppercase().filterNot { it == ' ' || it == '-' || it == '\n' }
            .map { c ->
                when (c) {
                    '0' -> 'O'
                    '1' -> 'I'
                    '8' -> 'B'
                    else -> c
                }
            }
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}

/**
 * Everything another device needs to join: where (address, user, password, folder) and the key. Shown once as a
 * QR code for 60 seconds on a screen that blocks screenshots, like the AI key.
 */
@Serializable
data class SyncInvite(val u: String, val n: String, val p: String, val f: String, val k: String) {
    val key: ByteArray get() = Base64.getUrlDecoder().decode(k)

    override fun toString() = "SyncInvite($u, $f)"

    companion object {
        const val PREFIX = "VLSYNC1:"
        private val json = Json { ignoreUnknownKeys = true }

        fun of(url: String, user: String, password: String, folder: String, key: ByteArray) =
            SyncInvite(url, user, password, folder, SyncFiles.b64.encodeToString(key))

        fun encode(invite: SyncInvite): String =
            PREFIX + SyncFiles.b64.encodeToString(json.encodeToString(serializer(), invite).toByteArray())

        fun parse(text: String): SyncInvite? {
            if (!text.startsWith(PREFIX)) return null
            return runCatching {
                val inv = json.decodeFromString(serializer(), String(Base64.getUrlDecoder().decode(text.removePrefix(PREFIX))))
                inv.takeIf { it.key.size == 32 && it.u.isNotBlank() && it.f.startsWith("VoLab-") }
            }.getOrNull()
        }
    }
}

/**
 * Recovery code: folder id + key + 2-byte checksum in base32, in groups of four. With it (and the WebDAV login) a
 * new device can join even when no old device is left. Typos are caught by the checksum.
 */
object RecoveryCode {
    private const val KEY = 32

    data class Parts(val folder: String, val key: ByteArray) {
        override fun toString() = "Parts($folder)"
    }

    fun encode(folderId: ByteArray, key: ByteArray): String {
        require(folderId.size == SyncFiles.FOLDER_BYTES && key.size == KEY)
        val body = folderId + key
        val crc = crc16(body)
        return Base32.encode(body + byteArrayOf((crc shr 8).toByte(), crc.toByte())).chunked(4).joinToString(" ")
    }

    fun parse(text: String): Parts? {
        val bytes = Base32.decode(text) ?: return null
        if (bytes.size != SyncFiles.FOLDER_BYTES + KEY + 2) return null
        val body = bytes.copyOfRange(0, bytes.size - 2)
        val crc = ((bytes[bytes.size - 2].toInt() and 0xFF) shl 8) or (bytes[bytes.size - 1].toInt() and 0xFF)
        if (crc != crc16(body)) return null
        return Parts(SyncFiles.folderName(body.copyOfRange(0, SyncFiles.FOLDER_BYTES)), body.copyOfRange(SyncFiles.FOLDER_BYTES, body.size))
    }

    /** Folder id back from the folder name (for showing the code again later). */
    fun folderId(folder: String): ByteArray? = Base32.decode(folder.removePrefix("VoLab-"))?.takeIf { it.size == SyncFiles.FOLDER_BYTES }

    /** CRC-16/CCITT-FALSE. */
    private fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
        }
        return crc and 0xFFFF
    }
}

/** The files of one sync folder on a WebDAV server (implemented with OkHttp in the `full` flavor). */
interface WebDav {
    /** All files in the folder; [SyncError.NotFound] if the folder does not exist. */
    suspend fun list(): List<RemoteFile>

    suspend fun get(name: String): ByteArray

    suspend fun put(name: String, bytes: ByteArray)

    /** Creates the folder (no error if it is there already). */
    suspend fun makeFolder()

    /** Deletes a file (no error if it is gone already). */
    suspend fun delete(name: String)

    /** Folders directly inside the address the user entered (not inside the sync folder), to suggest one. */
    suspend fun subfolders(): List<String>
}

data class RemoteFile(val name: String, val etag: String?)

interface WebDavFactory {
    fun create(url: String, user: String, password: String, folder: String): WebDav

    /**
     * Those of [urls] that answer like a WebDAV server (without a password: "multi-status" or "please log in"),
     * in the given order. Used to find the right address when the entered one is not WebDAV.
     */
    suspend fun findWebDav(urls: List<String>): List<String> = emptyList()
}
