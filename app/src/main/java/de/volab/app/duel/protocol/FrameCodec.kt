package de.volab.app.duel.protocol

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import kotlinx.serialization.SerializationException

class ProtocolException(message: String) : IOException(message)

/**
 * Length-prefixed JSON frames: 4-byte big-endian length, then UTF-8 JSON. Oversized, empty or malformed frames are
 * rejected; the connection is then closed (never trust the peer).
 */
object FrameCodec {
    fun encode(message: DuelMessage): ByteArray =
        Protocol.json.encodeToString(DuelMessage.serializer(), message).toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): DuelMessage = try {
        Protocol.json.decodeFromString(DuelMessage.serializer(), bytes.toString(Charsets.UTF_8))
    } catch (e: SerializationException) {
        throw ProtocolException("malformed message")
    } catch (e: IllegalArgumentException) {
        throw ProtocolException("malformed message")
    }

    fun write(out: DataOutputStream, message: DuelMessage) {
        val bytes = encode(message)
        if (bytes.size > Protocol.MAX_FRAME_BYTES) throw ProtocolException("frame too large")
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }

    /** Blocks until a whole frame is read. Throws [EOFException] when the peer closed the connection. */
    fun read(input: DataInputStream, maxBytes: Int = Protocol.MAX_FRAME_BYTES): DuelMessage {
        val size = input.readInt()
        if (size <= 0 || size > maxBytes) throw ProtocolException("bad frame size $size")
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return decode(bytes)
    }
}
