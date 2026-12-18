package de.volab.app.domain.offline

import de.volab.app.domain.ai.LlmJsonParser
import de.volab.app.domain.ai.SuggestFilter
import de.volab.app.domain.ai.SuggestPrompts
import de.volab.app.domain.ai.SuggestRequest
import de.volab.app.domain.ai.VocabCandidate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "KI-Vorschläge" with the AI built into the device: nothing leaves the device. The model answers at most ~1024
 * tokens, so it is asked for [BATCH] words at a time, each time with the words it already gave, until the count is
 * reached. Stops early when the model gives nothing new twice (e.g. it declined an unsuitable topic).
 */
class OnDeviceSuggester @Inject constructor(private val llm: OnDeviceLlm) {
    suspend fun suggest(request: SuggestRequest, onProgress: (Int) -> Unit = {}): List<VocabCandidate> {
        val system = SuggestPrompts.system(request)
        var found = emptyList<VocabCandidate>()
        var idle = 0
        val maxCalls = (request.count + BATCH - 1) / BATCH * 2
        repeat(maxCalls) {
            if (found.size >= request.count || idle >= 2) return found
            val want = minOf(BATCH, request.count - found.size)
            val avoid = found.takeLast(AVOID_MAX).map { it.source }
            val answer = try {
                withTimeoutOrNull(CALL_TIMEOUT_MS) { llm.generate(system, SuggestPrompts.user(request, want, avoid), null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val batch = answer?.let { LlmJsonParser.parse(it) }?.candidates.orEmpty()
            val merged = SuggestFilter.apply(found + batch, request.count)
            if (merged.size == found.size) idle++ else idle = 0
            found = merged
            onProgress(found.size)
        }
        return found
    }

    companion object {
        const val BATCH = 10
        private const val AVOID_MAX = 40
        private const val CALL_TIMEOUT_MS = 60_000L
    }
}
