package de.volab.app.domain.net

import java.io.IOException
import okhttp3.ResponseBody

/** A server sent more than VoLab will ever need. */
class ResponseTooBigException : IOException("response too big")

/**
 * Reads at most [max] bytes (audit L8). A broken or hostile server cannot fill the memory, also when it sends no
 * Content-Length.
 */
fun ResponseBody.bytesAtMost(max: Long): ByteArray {
    if (contentLength() > max) throw ResponseTooBigException()
    val source = source()
    if (source.request(max + 1)) throw ResponseTooBigException()
    return source.buffer.readByteArray()
}

fun ResponseBody.stringAtMost(max: Long): String = bytesAtMost(max).toString(Charsets.UTF_8)
