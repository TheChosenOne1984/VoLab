package de.volab.app.domain.ai

/** What is sent to the AI provider. Built only after the user saw and confirmed the preview. */
sealed interface ExtractionInput {
    val sourceLocaleHint: String?
    val targetLocaleHint: String?

    /** Redacted, downscaled JPEG without EXIF. */
    class Image(val jpeg: ByteArray, override val sourceLocaleHint: String?, override val targetLocaleHint: String?) : ExtractionInput

    /** OCR result as JSON (lines with bounding boxes); no image leaves the device. */
    class Text(val ocrJson: String, override val sourceLocaleHint: String?, override val targetLocaleHint: String?) : ExtractionInput

    /** "KI-Vorschläge": only languages, grade, count and the topic word are sent. */
    class Topic(val request: SuggestRequest) : ExtractionInput {
        override val sourceLocaleHint: String get() = request.sourceLocale
        override val targetLocaleHint: String get() = request.targetLocale
    }
}

data class VocabCandidate(
    val source: String,
    val target: String,
    val alternatives: List<String> = emptyList(),
    val notes: String = "",
    /** Suggested correct spelling of [source] if it looks misspelled, else "". Never applied automatically. */
    val sourceFix: String = "",
    /** Suggested correct spelling of [target] if it looks misspelled, else "". */
    val targetFix: String = "",
)

/**
 * Result of one extraction. The spec's `List<VocabCandidate>` is extended by the detected
 * locales (also part of the requested schema) so the review screen can warn on a mismatch.
 */
data class Extraction(val candidates: List<VocabCandidate>, val sourceLocale: String? = null, val targetLocale: String? = null)

/** Errors with a clear, user-facing meaning. */
sealed class ExtractionError(message: String) : Exception(message) {
    class InvalidKey : ExtractionError("invalid key")

    class Quota : ExtractionError("quota or credits exhausted")

    /** [retryAfterMs]: the wait the server asked for (Retry-After), if any. */
    class RateLimited(val retryAfterMs: Long? = null) : ExtractionError("rate limited")

    class NoNetwork : ExtractionError("no network")

    class Timeout : ExtractionError("timeout")

    class ModelNoImages : ExtractionError("model does not support images")

    class ModelNotFound : ExtractionError("model not found")

    class NoPrivateProvider : ExtractionError("no provider satisfies the privacy requirements")

    class Blocked : ExtractionError("request blocked by provider (moderation or permissions)")

    class Server(val code: Int, val detail: String? = null) : ExtractionError("server error $code")

    class BadResponse : ExtractionError("unreadable response")

    class Other(val code: Int, val detail: String? = null) : ExtractionError("http $code")
}

interface VocabExtractor {
    suspend fun extract(input: ExtractionInput): Result<Extraction>

    /** Checks key, endpoint and model without sending user data. */
    suspend fun testConnection(): Result<Unit>
}
