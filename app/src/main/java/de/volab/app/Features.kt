package de.volab.app

/**
 * Build flavor switches (Addendum 01 §4). `full` contains online AI (Tier 3) and the INTERNET permission,
 * `offline` contains neither: the API client and its OkHttp dependency are not even compiled in.
 */
object Features {
    /** Online AI via API key (OpenRouter, EUrouter, …). False in the `offline` flavor. */
    val ONLINE_AI: Boolean = BuildConfig.ONLINE_AI

    /** On-device AI (Gemini Nano via AICore) for photo import. Both flavors: it needs no network in the app. */
    val ON_DEVICE_AI: Boolean = BuildConfig.ON_DEVICE_AI

    /**
     * Addendum 02: local duel over the Wi-Fi (no internet, no server). True in `full`; in `offline` unless built with
     * `-Pvolab.offlineDuel=false`.
     */
    val DUEL: Boolean = BuildConfig.DUEL_ENABLED

    /**
     * Passing words to other devices over the Wi-Fi (one sender, many receivers). Uses the same local-network
     * permission as the duel, so it is built in exactly when the duel is. QR codes work in every build.
     */
    val WIFI_SHARE: Boolean = DUEL

    /**
     * Sync of a learner between devices over WebDAV (end-to-end encrypted). Needs the internet and OkHttp, so only
     * in `full`, like online AI.
     */
    val SYNC: Boolean = BuildConfig.ONLINE_AI
}
