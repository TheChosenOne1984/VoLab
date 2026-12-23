package de.volab.app.domain.net

import com.google.common.truth.Truth.assertThat
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertThrows
import org.junit.Test

class BoundedBodyTest {
    @Test
    fun `small bodies are read whole`() {
        assertThat("hallo".toResponseBody().stringAtMost(5)).isEqualTo("hallo")
    }

    @Test
    fun `too big with content length fails early`() {
        assertThrows(ResponseTooBigException::class.java) { ByteArray(11).toResponseBody().bytesAtMost(10) }
    }

    @Test
    fun `too big without content length fails too`() {
        val chunked = Buffer().write(ByteArray(11)).asResponseBody(null, -1)
        assertThrows(ResponseTooBigException::class.java) { chunked.bytesAtMost(10) }
    }
}
