package de.volab.app.domain.ai

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Debug-only safety net (Addendum 01 §4): while online AI is not set up, no request may leave the app.
 * Throws an [AssertionError] (not an Exception), so no error handler can swallow it: the build crashes loudly.
 * Runs on OkHttp's calling thread (never the main thread), so the blocking settings read is fine.
 */
class OnlineAiGuard(private val enabled: suspend () -> Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!runBlocking { enabled() }) {
            throw AssertionError("Network request while online AI is disabled: ${chain.request().url.host}")
        }
        return chain.proceed(chain.request())
    }
}
