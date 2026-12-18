package de.volab.app.share

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.random.Random
import kotlinx.serialization.SerializationException

/**
 * Words in QR codes, entirely offline: JSON → zlib → Base45, split into parts of [CHUNK] characters, each with a
 * header `VL1:<id>:<part>:<total>:`. Only QR alphanumeric characters are used, so every code stays small. The
 * receiver collects the parts in any order; zlib's checksum detects a damaged transfer.
 */
object QrTransfer {
    const val PREFIX = "VL1"

    /** Characters per code: keeps codes at about QR version 20 or less, easy to scan from a screen. */
    const val CHUNK = 800
    const val MAX_PARTS = 30

    /** Decompressed size limit (protects against "zip bombs"). */
    const val MAX_JSON_BYTES = 600_000

    data class Part(val id: String, val index: Int, val total: Int, val data: String)

    class TooLargeException : Exception("too many QR codes")

    private const val ID_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    fun encode(p: SharePackage, random: Random = Random.Default): List<String> {
        val data = Base45.encode(deflate(SharePackage.json.encodeToString(SharePackage.serializer(), p).toByteArray(Charsets.UTF_8)))
        val chunks = data.chunked(CHUNK).ifEmpty { listOf("") }
        if (chunks.size > MAX_PARTS) throw TooLargeException()
        val id = (1..4).map { ID_CHARS[random.nextInt(ID_CHARS.length)] }.joinToString("")
        return chunks.mapIndexed { i, c -> "$PREFIX:$id:${i + 1}:${chunks.size}:$c" }
    }

    /** How many codes [p] needs (0 = too many). */
    fun partsNeeded(p: SharePackage): Int = runCatching { encode(p).size }.getOrDefault(0)

    fun parse(code: String): Part? {
        val fields = code.trim().split(':', limit = 5)
        if (fields.size != 5 || fields[0] != PREFIX) return null
        val (id, index, total) = Triple(fields[1], fields[2].toIntOrNull() ?: return null, fields[3].toIntOrNull() ?: return null)
        if (id.length != 4 || total !in 1..MAX_PARTS || index !in 1..total) return null
        return Part(id, index, total, fields[4])
    }

    /** The package from all parts, or null if anything is wrong. */
    fun decode(parts: Collection<Part>): SharePackage? {
        val sorted = parts.sortedBy { it.index }
        val first = sorted.firstOrNull() ?: return null
        if (sorted.map { it.index } != (1..first.total).toList() || sorted.any { it.id != first.id || it.total != first.total }) return null
        val bytes = Base45.decode(sorted.joinToString("") { it.data }) ?: return null
        val json = inflate(bytes) ?: return null
        val pkg = try {
            SharePackage.json.decodeFromString(SharePackage.serializer(), json.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        return ShareValidator.validate(pkg)
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        deflater.end()
        return out.toByteArray()
    }

    private fun inflate(bytes: ByteArray): ByteArray? {
        val inflater = Inflater()
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        try {
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null
                out.write(buf, 0, n)
                if (out.size() > MAX_JSON_BYTES) return null
            }
        } catch (e: DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }

    /** Collects scanned codes of one transfer; scanning a code of another transfer starts over. */
    class Collector {
        sealed interface State {
            data object Empty : State

            data class Progress(val have: Int, val total: Int, val missing: List<Int>) : State

            data class Done(val pkg: SharePackage) : State

            data object Invalid : State
        }

        private val parts = mutableMapOf<Int, Part>()
        var state: State = State.Empty
            private set

        /** Returns the new state; codes that are not ours are ignored. */
        fun add(code: String): State {
            if (state is State.Done) return state
            val part = parse(code) ?: return state
            val current = parts.values.firstOrNull()
            if (current != null && (current.id != part.id || current.total != part.total)) parts.clear()
            parts[part.index] = part
            state = if (parts.size == part.total) {
                decode(parts.values)?.let { State.Done(it) } ?: State.Invalid.also { parts.clear() }
            } else {
                State.Progress(parts.size, part.total, (1..part.total).filter { it !in parts })
            }
            return state
        }

        fun reset() {
            parts.clear()
            state = State.Empty
        }
    }
}
