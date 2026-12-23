package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.settings.AiService
import de.volab.app.data.settings.ProviderConfig
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Runs against a local MockWebServer: no real network traffic in tests. */
class OpenAiCompatibleExtractorTest {
    private lateinit var server: MockWebServer
    private var config = ProviderConfig()

    private val source = object : ProviderSource {
        override suspend fun config() = config

        override suspend fun apiKey() = "sk-test-SECRET"

        override suspend fun onlineEnabled() = true
    }

    /** Resolves every host (incl. openrouter.ai) to the local mock server. */
    private val client = OkHttpClient.Builder().dns { listOf(InetAddress.getLoopbackAddress()) }.build()

    private fun extractor() = OpenAiCompatibleExtractor(source, client, backoffBaseMs = 1, allowUrl = { true })

    private val okBody = """{"choices":[{"message":{"content":"{\"sourceLocale\":\"de\",\"targetLocale\":\"en\",""" +
        """\"items\":[{\"source\":\"Hund\",\"target\":\"dog\",\"alternatives\":[],\"notes\":\"\"}]}"}}]}"""

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        // Host "openrouter.ai" (resolved to the mock server) so the OpenRouter-only fields are sent.
        config = ProviderConfig(baseUrl = "http://openrouter.ai:${server.port}/api/v1", model = "test/model")
    }

    @After
    fun tearDown() = server.close()

    private fun text() = ExtractionInput.Text("{\"lines\":[]}", "de", "en")

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()

    @Test
    fun `sends structured output, privacy routing and auth header`() = runTest {
        server.enqueue(json(200, okBody))
        val result = extractor().extract(text()).getOrThrow()
        assertThat(result.candidates.single().target).isEqualTo("dog")

        val req = server.takeRequest()
        assertThat(req.url.encodedPath).endsWith("/chat/completions")
        assertThat(req.headers["Authorization"]).isEqualTo("Bearer sk-test-SECRET")
        val body = Json.parseToJsonElement(req.body!!.utf8()).jsonObject
        assertThat(body["model"]!!.jsonPrimitive.content).isEqualTo("test/model")
        assertThat(body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        val provider = body["provider"]!!.jsonObject
        assertThat(provider["data_collection"]!!.jsonPrimitive.content).isEqualTo("deny")
        assertThat(provider["zdr"]!!.jsonPrimitive.boolean).isTrue()
        assertThat(provider["require_parameters"]!!.jsonPrimitive.boolean).isTrue()
    }

    @Test
    fun `topic suggestion sends only the fixed instruction and the four values`() = runTest {
        server.enqueue(json(200, okBody))
        val request = SuggestRequest("de", "en", grade = 6, count = 30, topic = "Tiere")
        extractor().extract(ExtractionInput.Topic(request)).getOrThrow()
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val messages = body["messages"]!!.jsonArray
        val system = messages[0].jsonObject["content"]!!.jsonPrimitive.content
        val user = messages[1].jsonObject["content"]!!.jsonPrimitive.content
        assertThat(system).isEqualTo(SuggestPrompts.system(request))
        assertThat(system).contains("Output ONLY vocabulary")
        assertThat(system).contains("NEVER output swear words")
        assertThat(user).isEqualTo("Create exactly 30 vocabulary pairs for grade 6 on the topic «Tiere».")
        assertThat(body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        // Still the privacy routing of every request.
        assertThat(body["provider"]!!.jsonObject["data_collection"]!!.jsonPrimitive.content).isEqualTo("deny")
    }

    @Test
    fun `image input is sent as data url after the text part`() = runTest {
        server.enqueue(json(200, okBody))
        extractor().extract(ExtractionInput.Image(byteArrayOf(1, 2, 3), "de", "en")).getOrThrow()
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val parts = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertThat(parts[0].jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("text")
        assertThat(parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content).startsWith("data:image/jpeg;base64,AQID")
    }

    @Test
    fun `strict privacy can be disabled and is not sent to other providers`() = runTest {
        config = config.copy(strictProviderPrivacy = false)
        server.enqueue(json(200, okBody))
        extractor().extract(text())
        val provider = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject["provider"] as JsonObject
        assertThat(provider.containsKey("zdr")).isFalse()

        config = ProviderConfig(baseUrl = server.url("/v1").toString().trimEnd('/'), model = "m")
        server.enqueue(json(200, okBody))
        extractor().extract(text())
        assertThat(Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject.containsKey("provider")).isFalse()
    }

    @Test
    fun `falls back to prompt-only json when structured output is unsupported`() = runTest {
        server.enqueue(json(400, """{"error":{"code":400,"message":"response_format json_schema is not supported"}}"""))
        server.enqueue(json(200, okBody))
        assertThat(extractor().extract(text()).isSuccess).isTrue()
        server.takeRequest()
        val second = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertThat(second.containsKey("response_format")).isFalse()
    }

    @OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
    @Test
    fun `slow response body does not block the calling thread`() = runBlocking {
        // Headers arrive at once, the body only later – like OpenRouter while the model thinks.
        server.enqueue(MockResponse.Builder().code(200).body(okBody).bodyDelay(800, TimeUnit.MILLISECONDS).build())
        newSingleThreadContext("fake-main").use { main ->
            val call = async(main) { extractor().extract(text()) }
            // While the body is delayed, the "main" thread must still run other work (UI frames).
            val ranMeanwhile = withContext(main) {
                delay(200)
                !call.isCompleted
            }
            assertThat(ranMeanwhile).isTrue()
            assertThat(call.await().isSuccess).isTrue()
        }
    }

    @Test
    fun `no temperature is sent (reasoning models reject it)`() = runTest {
        server.enqueue(json(200, okBody))
        extractor().extract(text()).getOrThrow()
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertThat(body.containsKey("temperature")).isFalse()
    }

    @Test
    fun `openrouter no endpoint for requested parameters falls back to prompt-only json`() = runTest {
        server.enqueue(
            json(404, """{"error":{"code":404,"message":"No endpoints found that can handle the requested parameters."}}"""),
        )
        server.enqueue(json(200, okBody))
        assertThat(extractor().extract(text()).isSuccess).isTrue()
        server.takeRequest()
        val second = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertThat(second.containsKey("response_format")).isFalse()
        assertThat(second["provider"]!!.jsonObject.containsKey("require_parameters")).isFalse()
    }

    @Test
    fun `openrouter no endpoint for data policy is a privacy error`() = runTest {
        server.enqueue(
            json(404, """{"error":{"code":404,"message":"No endpoints found matching your data policy (Zero data retention)."}}"""),
        )
        val e = extractor().extract(text()).exceptionOrNull()
        assertThat(e).isInstanceOf(ExtractionError.NoPrivateProvider::class.java)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `unknown errors carry the server message as detail`() = runTest {
        server.enqueue(json(418, """{"error":{"code":418,"message":"I'm a teapot"}}"""))
        val e = extractor().extract(text()).exceptionOrNull() as ExtractionError.Other
        assertThat(e.code).isEqualTo(418)
        assertThat(e.detail).isEqualTo("I'm a teapot")
    }

    @Test
    fun `maps errors to clear types`() = runTest {
        // Retryable errors are attempted 3 times, others once.
        suspend fun errorFor(code: Int, attempts: Int = 1): Throwable? {
            repeat(attempts) { server.enqueue(json(code, "{}")) }
            return extractor().extract(text()).exceptionOrNull()
        }
        assertThat(errorFor(401)).isInstanceOf(ExtractionError.InvalidKey::class.java)
        assertThat(errorFor(402)).isInstanceOf(ExtractionError.Quota::class.java)
        assertThat(errorFor(429, attempts = 3)).isInstanceOf(ExtractionError.RateLimited::class.java)
        assertThat(errorFor(500, attempts = 3)).isInstanceOf(ExtractionError.Server::class.java)
    }

    @Test
    fun `retry-after is honoured and a long wait is not retried`() = runTest {
        server.enqueue(MockResponse.Builder().code(429).body("{}").addHeader("Retry-After", "3600").build())
        val e = extractor().extract(text()).exceptionOrNull() as ExtractionError.RateLimited
        assertThat(e.retryAfterMs).isEqualTo(3_600_000L)
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(OpenAiCompatibleExtractor.parseRetryAfter("2")).isEqualTo(2_000L)
        assertThat(OpenAiCompatibleExtractor.parseRetryAfter("Wed, 21 Oct 2026 07:28:00 GMT")).isNull()
    }

    @Test
    fun `redirects are not followed, so nothing goes to another server`() = runTest {
        server.enqueue(MockResponse.Builder().code(307).addHeader("Location", "http://127.0.0.1:${server.port}/elsewhere").build())
        config = ProviderConfig(baseUrl = "http://127.0.0.1:${server.port}/v1", model = "test/model")
        val real = OpenAiCompatibleExtractor(source, OpenAiCompatibleExtractor.defaultClient(), backoffBaseMs = 1, allowUrl = { true })
        assertThat(real.extract(text()).isFailure).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `image not supported is detected`() = runTest {
        config = ProviderConfig(baseUrl = server.url("/v1").toString().trimEnd('/'), model = "m")
        server.enqueue(json(400, """{"error":{"message":"This model does not support image input"}}"""))
        // First attempt is structured; the message is not about response_format, so no fallback.
        val e = extractor().extract(ExtractionInput.Image(byteArrayOf(1), null, null)).exceptionOrNull()
        assertThat(e).isInstanceOf(ExtractionError.ModelNoImages::class.java)
    }

    @Test
    fun `retries server errors with backoff`() = runTest {
        server.enqueue(json(502, "{}"))
        server.enqueue(json(200, okBody))
        assertThat(extractor().extract(text()).isSuccess).isTrue()
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `error inside a 200 response is detected`() = runTest {
        server.enqueue(json(200, """{"error":{"code":402,"message":"insufficient credits"}}"""))
        assertThat(extractor().extract(text()).exceptionOrNull()).isInstanceOf(ExtractionError.Quota::class.java)
    }

    @Test
    fun `unreadable content is a bad response`() = runTest {
        server.enqueue(json(200, """{"choices":[{"message":{"content":"no json here"}}]}"""))
        assertThat(extractor().extract(text()).exceptionOrNull()).isInstanceOf(ExtractionError.BadResponse::class.java)
    }

    @Test
    fun `no network is reported`() = runTest {
        config = ProviderConfig(baseUrl = "https://nonexistent.invalid/v1", model = "m")
        val noDns = OkHttpClient.Builder().dns { throw java.net.UnknownHostException(it) }.build()
        val offline = OpenAiCompatibleExtractor(source, noDns, backoffBaseMs = 1)
        assertThat(offline.extract(text()).exceptionOrNull()).isInstanceOf(ExtractionError.NoNetwork::class.java)
    }

    @Test
    fun `eurouter gets privacy routing but no openrouter-only fields`() = runTest {
        config = ProviderConfig(baseUrl = "http://api.eurouter.ai:${server.port}/api/v1", model = "mistral-small-4")
        server.enqueue(json(200, okBody))
        extractor().extract(text()).getOrThrow()
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertThat(body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        val provider = body["provider"]!!.jsonObject
        assertThat(provider["data_collection"]!!.jsonPrimitive.content).isEqualTo("deny")
        assertThat(provider["zdr"]!!.jsonPrimitive.boolean).isTrue()
        // EUrouter rejects unknown provider fields with 400.
        assertThat(provider.containsKey("require_parameters")).isFalse()
    }

    @Test
    fun `eurouter test connection validates the key first`() = runTest {
        config = ProviderConfig(baseUrl = "http://api.eurouter.ai:${server.port}/api/v1", model = "mistral-small-4")
        server.enqueue(json(200, """{"data":{"name":"x"}}"""))
        server.enqueue(json(200, """{"object":"list","data":[{"id":"mistral-small-4"}]}"""))
        assertThat(extractor().testConnection().isSuccess).isTrue()
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/api/v1/key")
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/api/v1/models")

        // EUrouter error shape: {"error":{"code":..,"message":..,"type":..}}
        server.enqueue(json(401, """{"error":{"code":401,"message":"Invalid API key","type":"authentication_error"}}"""))
        assertThat(extractor().testConnection().exceptionOrNull()).isInstanceOf(ExtractionError.InvalidKey::class.java)
    }

    @Test
    fun `service is detected from the host`() {
        assertThat(ProviderConfig().service).isEqualTo(AiService.OPENROUTER)
        assertThat(ProviderConfig(ProviderConfig.EUROUTER_BASE_URL).service).isEqualTo(AiService.EUROUTER)
        assertThat(ProviderConfig("https://www.eurouter.ai/api/v1").service).isEqualTo(AiService.EUROUTER)
        assertThat(ProviderConfig("https://api.openai.com/v1").service).isEqualTo(AiService.OTHER)
        // Look-alike hosts are not the real services.
        assertThat(ProviderConfig("https://eurouter.ai.evil.example/v1").service).isEqualTo(AiService.OTHER)
        assertThat(ProviderConfig("https://noteurouter.ai/v1").service).isEqualTo(AiService.OTHER)
        assertThat(ProviderConfig("http://192.168.0.10:11434/v1").isRouter).isFalse()
    }

    @Test
    fun `test connection checks key endpoint and model list`() = runTest {
        server.enqueue(json(200, """{"data":{"label":"x"}}"""))
        server.enqueue(json(200, """{"data":[{"id":"test/model"},{"id":"other"}]}"""))
        assertThat(extractor().testConnection().isSuccess).isTrue()
        assertThat(server.takeRequest().url.encodedPath).endsWith("/key")
        assertThat(server.takeRequest().url.encodedPath).endsWith("/models")

        server.enqueue(json(401, "{}"))
        assertThat(extractor().testConnection().exceptionOrNull()).isInstanceOf(ExtractionError.InvalidKey::class.java)

        server.enqueue(json(200, "{}"))
        server.enqueue(json(200, """{"data":[{"id":"other"}]}"""))
        assertThat(extractor().testConnection().exceptionOrNull()).isInstanceOf(ExtractionError.ModelNotFound::class.java)
    }
}
