package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

/** Addendum 01 §4: without online AI set up, zero requests (local MockWebServer only, no real network). */
class OnlineAiGuardTest {
    private val server = MockWebServer().apply { start() }

    @After fun stop() = server.shutdown()

    private fun client(enabled: Boolean) = OkHttpClient.Builder().addInterceptor(OnlineAiGuard { enabled }).build()

    @Test
    fun `disabled online AI fails loudly and sends nothing`() {
        server.enqueue(MockResponse().setBody("{}"))
        assertThrows(AssertionError::class.java) {
            client(enabled = false).newCall(Request.Builder().url(server.url("/models")).build()).execute()
        }
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `enabled online AI passes`() {
        server.enqueue(MockResponse().setBody("{}"))
        client(enabled = true).newCall(Request.Builder().url(server.url("/models")).build()).execute().use {
            assertThat(it.code).isEqualTo(200)
        }
        assertThat(server.requestCount).isEqualTo(1)
    }
}
