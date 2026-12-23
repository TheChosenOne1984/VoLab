package de.volab.app.domain.ai

import de.volab.app.BuildConfig
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.ProviderConfig
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.net.CleartextGuard
import de.volab.app.domain.net.CleartextNotLocalException
import de.volab.app.domain.net.ResponseTooBigException
import de.volab.app.domain.net.stringAtMost
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Supplies the current provider configuration and API key (abstracted for tests). */
interface ProviderSource {
    suspend fun config(): ProviderConfig

    suspend fun apiKey(): String?

    /** Online AI is set up: the active service uses the API and has a key (or needs none). */
    suspend fun onlineEnabled(): Boolean
}

/** The active AI service (see [AiProfile]) and its own key. */
class StoredProviderSource @Inject constructor(private val settings: SettingsRepository, private val keys: AiKeyStore) :
    ProviderSource {
    override suspend fun config() = settings.current().provider

    override suspend fun apiKey() = keys.key(settings.current().aiProfile)

    override suspend fun onlineEnabled() = settings.current().aiProfile.usesApi && keys.ready()
}

/**
 * OpenAI-compatible chat completions client (OpenRouter by default; also EUrouter, OpenAI, proxies,
 * Ollama / LM Studio). Never logs keys or payloads: no logging interceptor is installed.
 */
@Singleton
class OpenAiCompatibleExtractor internal constructor(
    private val source: ProviderSource,
    private val client: OkHttpClient,
    private val backoffBaseMs: Long,
    private val allowUrl: (String) -> Boolean = BaseUrlPolicy::isAllowed,
) : VocabExtractor {
    @Inject constructor(source: StoredProviderSource) : this(
        source,
        // Debug builds: any request while online AI is not set up crashes loudly (Addendum 01 §4).
        defaultClient(guard = if (BuildConfig.DEBUG) OnlineAiGuard { source.onlineEnabled() } else null),
        1_000L,
    )

    override suspend fun extract(input: ExtractionInput): Result<Extraction> = runCatchingCancellable {
        val config = source.config()
        val key = source.apiKey()
        if (!allowUrl(config.baseUrl)) throw ExtractionError.Other(0)
        try {
            requestExtraction(config, key, input, structured = true)
        } catch (e: StructuredOutputUnsupported) {
            requestExtraction(config, key, input, structured = false)
        }
    }

    override suspend fun testConnection(): Result<Unit> = runCatchingCancellable {
        val config = source.config()
        val key = source.apiKey()
        if (!allowUrl(config.baseUrl)) throw ExtractionError.Other(0)
        if (config.isRouter) {
            // Validates the key without spending credits (OpenRouter and EUrouter both offer GET /key).
            call(get("${config.baseUrl}/key", key)) { resp ->
                if (!resp.isSuccessful) throw mapError(resp.code, resp.peekBody(4096).string())
            }
        }
        call(get("${config.baseUrl}/models", key)) { resp ->
            val body = resp.body.stringAtMost(MAX_RESPONSE_BYTES)
            if (!resp.isSuccessful) throw mapError(resp.code, body)
            val ids = runCatching {
                Json.parseToJsonElement(body).jsonObject["data"]?.jsonArray
                    ?.mapNotNull { (it as? JsonObject)?.get("id")?.let { id -> (id as? JsonPrimitive)?.contentOrNull } }
            }.getOrNull()
            if (ids != null && ids.isNotEmpty() && config.model !in ids) throw ExtractionError.ModelNotFound()
        }
    }

    private suspend fun requestExtraction(config: ProviderConfig, key: String?, input: ExtractionInput, structured: Boolean): Extraction {
        // Base64 + JSON of an image is real work: keep it off the main thread.
        val body = withContext(Dispatchers.Default) { buildRequest(config, input, structured).toString() }
        val request = Request.Builder()
            .url("${config.baseUrl}/chat/completions")
            .post(body.toRequestBody(JSON))
            .apply { if (!key.isNullOrBlank()) header("Authorization", "Bearer $key") }
            .build()
        val text = withRetry { call(request) { resp -> handleCompletion(resp, input, structured) } }
        return LlmJsonParser.parse(text) ?: throw ExtractionError.BadResponse()
    }

    private fun handleCompletion(resp: Response, input: ExtractionInput, structured: Boolean): String {
        val body = resp.body.stringAtMost(MAX_RESPONSE_BYTES)
        if (!resp.isSuccessful) {
            val msg = body.lowercase()
            if (structured &&
                resp.code in setOf(400, 404, 422, 503) &&
                !isPrivacyRouting(msg) &&
                (
                    msg.contains("response_format") ||
                        msg.contains("json_schema") ||
                        msg.contains("structured") ||
                        msg.contains("requested parameters") ||
                        resp.code == 503
                    )
            ) {
                throw StructuredOutputUnsupported()
            }
            if (input is ExtractionInput.Image && resp.code in setOf(400, 404, 422) && IMAGE_HINTS.any { msg.contains(it) }) {
                throw ExtractionError.ModelNoImages()
            }
            throw mapError(resp.code, body, retryAfter = resp.header("Retry-After"))
        }
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: throw ExtractionError.BadResponse()
        // Errors can arrive with HTTP 200 (OpenRouter: after generation started).
        (root["error"] as? JsonObject)?.let { err ->
            throw mapError(err["code"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 500, err.toString())
        }
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: throw ExtractionError.BadResponse()
        (choice["error"] as? JsonObject)?.let { err ->
            throw mapError(err["code"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 500, err.toString())
        }
        val content = (choice["message"] as? JsonObject)?.get("content") ?: throw ExtractionError.BadResponse()
        return when (content) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.joinToString("") { part ->
                ((part as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
            }
            else -> ""
        }.ifBlank { throw ExtractionError.BadResponse() }
    }

    internal fun buildRequest(config: ProviderConfig, input: ExtractionInput, structured: Boolean): JsonObject = buildJsonObject {
        put("model", config.model)
        // No "temperature": reasoning models (e.g. gpt-5-mini) reject it, and together with
        // require_parameters OpenRouter would then find no provider at all.
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put(
                    "content",
                    if (input is ExtractionInput.Topic) {
                        SuggestPrompts.system(
                            input.request,
                        )
                    } else {
                        Prompts.system(input.sourceLocaleHint, input.targetLocaleHint)
                    },
                )
            }
            addJsonObject {
                put("role", "user")
                when (input) {
                    is ExtractionInput.Text -> put("content", Prompts.textInstruction() + "\n\n" + input.ocrJson)
                    is ExtractionInput.Topic -> put("content", SuggestPrompts.user(input.request))
                    is ExtractionInput.Image -> putJsonArray("content") {
                        // Text first, then the image (recommended by OpenRouter).
                        addJsonObject {
                            put("type", "text")
                            put("text", Prompts.imageInstruction())
                        }
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(input.jpeg))
                            }
                        }
                    }
                }
            }
        }
        if (structured) {
            putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", "vocabulary")
                    put("strict", true)
                    put("schema", Prompts.schema)
                }
            }
        }
        if (config.isRouter) {
            putJsonObject("provider") {
                if (config.strictProviderPrivacy) {
                    // Only providers that do not store/train on data, and zero data retention.
                    put("data_collection", "deny")
                    put("zdr", true)
                }
                // OpenRouter only: EUrouter answers unknown/unsupported provider fields with 400, and
                // "require_parameters" is not in its documented list. Without it, an unsupported
                // response_format still leads to the prompt-only fallback.
                if (structured && config.isOpenRouter) put("require_parameters", true)
            }
        }
    }

    /**
     * Executes the request AND reads the response on the IO dispatcher. Reading the body is the slow
     * part (OpenRouter sends headers at once and the body only when the model is done), so it must
     * never happen on the caller's (main) thread.
     */
    private suspend fun <T> call(request: Request, block: (Response) -> T): T = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).execute().use(block)
        } catch (e: CleartextNotLocalException) {
            throw ExtractionError.Other(0)
        } catch (e: ResponseTooBigException) {
            throw ExtractionError.BadResponse()
        } catch (e: UnknownHostException) {
            throw ExtractionError.NoNetwork()
        } catch (e: InterruptedIOException) {
            throw ExtractionError.Timeout()
        } catch (e: IOException) {
            throw ExtractionError.NoNetwork()
        }
    }

    private fun get(url: String, key: String?) = Request.Builder().url(url).get()
        .apply { if (!key.isNullOrBlank()) header("Authorization", "Bearer $key") }
        .build()

    /** Retries timeouts, rate limits and server errors: 3 attempts with exponential backoff. */
    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: ExtractionError) {
                val retryable = e is ExtractionError.Timeout || e is ExtractionError.RateLimited || e is ExtractionError.Server
                attempt++
                if (!retryable || attempt >= MAX_ATTEMPTS) throw e
                // The server's Retry-After wins over our own backoff; a wait longer than that is not worth it here.
                val asked = (e as? ExtractionError.RateLimited)?.retryAfterMs
                if (asked != null && asked > MAX_RETRY_AFTER_MS) throw e
                delay(maxOf(backoffBaseMs shl (attempt - 1), asked ?: 0))
            }
        }
    }

    internal fun mapError(code: Int, body: String, retryAfter: String? = null): ExtractionError {
        val msg = body.lowercase()
        if (code in setOf(404, 503) && isPrivacyRouting(msg)) return ExtractionError.NoPrivateProvider()
        val detail = shortDetail(body)
        return when (code) {
            401 -> ExtractionError.InvalidKey()
            402 -> ExtractionError.Quota()
            403 -> if (msg.contains("key") && msg.contains("invalid")) ExtractionError.InvalidKey() else ExtractionError.Blocked()
            404 -> if (msg.contains("model") && !msg.contains("no endpoints")) {
                ExtractionError.ModelNotFound()
            } else {
                ExtractionError.Other(code, detail)
            }
            408, 504, 524 -> ExtractionError.Timeout()
            429 -> if (msg.contains("quota") ||
                msg.contains("insufficient")
            ) {
                ExtractionError.Quota()
            } else {
                ExtractionError.RateLimited(parseRetryAfter(retryAfter))
            }
            503 -> if (msg.contains("routing") || msg.contains("provider") || msg.contains("zdr") || msg.contains("data policy")) {
                ExtractionError.NoPrivateProvider()
            } else {
                ExtractionError.Server(code, detail)
            }
            in 500..599 -> ExtractionError.Server(code, detail)
            else -> ExtractionError.Other(code, detail)
        }
    }

    /** OpenRouter: no endpoint matches the data policy (data_collection deny / ZDR). */
    private fun isPrivacyRouting(msg: String) =
        msg.contains("data policy") || msg.contains("zdr") || msg.contains("zero data retention") || msg.contains("data_collection")

    /**
     * Short, human-readable server message for the "More" details of an error. Only the error
     * message the server returned – never request data, never the key.
     */
    internal fun shortDetail(body: String): String? {
        val message = runCatching {
            val root = Json.parseToJsonElement(body).jsonObject
            val err = root["error"] as? JsonObject
            (err?.get("message") as? JsonPrimitive)?.contentOrNull ?: (root["message"] as? JsonPrimitive)?.contentOrNull
        }.getOrNull() ?: body
        return message.trim().take(MAX_DETAIL).ifBlank { null }
    }

    private class StructuredOutputUnsupported : Exception()

    companion object {
        private val JSON = "application/json".toMediaType()
        private const val MAX_ATTEMPTS = 3

        /** An answer with a word list is a few KB; anything far bigger is not one (audit L8). */
        internal const val MAX_RESPONSE_BYTES = 2L * 1024 * 1024
        internal const val MAX_RETRY_AFTER_MS = 20_000L

        /** Retry-After in seconds (the HTTP-date form is rare for APIs and ignored). */
        internal fun parseRetryAfter(value: String?): Long? = value?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.let { it * 1000 }
        private const val MAX_DETAIL = 300
        private val IMAGE_HINTS = listOf("image", "vision", "modalit", "multimodal")

        fun defaultClient(guard: Interceptor? = null): OkHttpClient = OkHttpClient.Builder()
            .apply { guard?.let(::addInterceptor) }
            .addNetworkInterceptor(CleartextGuard)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            // A redirect could send photos or text to another server (OkHttp drops only the key header): not followed.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: ExtractionError) {
    Result.failure(e)
} catch (e: Exception) {
    Result.failure(ExtractionError.BadResponse())
}
