package de.volab.app

/**
 * Build flavor switches (Addendum 01 §4). `full` contains online AI (Tier 3) and the INTERNET permission,
 * `offline` contains neither: the API client and its OkHttp dependency are not even compiled in.
 */
object Features {
    /** Online AI via API key (OpenRouter, EUrouter, …). False in the `offline` flavor. */
    val ONLINE_AI: Boolean = BuildConfig.ONLINE_AI
}
