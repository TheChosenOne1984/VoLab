package de.volab.app.domain.ai

/**
 * AI chat apps VoLab may hand a vocabulary photo or text to ("own AI app" with a subscription). Only these are
 * offered, so nothing goes to a messenger or e-mail by mistake. Package names checked against Google Play
 * (Dec 2026). Must match the `<queries>` entries in AndroidManifest.xml.
 *
 * Not included: DeepSeek (no subscription to use, data processed in China) and Microsoft Copilot (no stable
 * package of its own). Adding an app = one entry here and one `<package>` in the manifest.
 */
object AiApps {
    data class Known(val packageName: String, val name: String)

    val KNOWN = listOf(
        Known("com.openai.chatgpt", "ChatGPT"),
        Known("com.anthropic.claude", "Claude"),
        Known("com.google.android.apps.bard", "Gemini"),
        Known("ai.mistral.chat", "Le Chat (Mistral)"),
        Known("ai.perplexity.app.android", "Perplexity"),
    )

    fun isKnown(packageName: String) = KNOWN.any { it.packageName == packageName }

    val names: String get() = KNOWN.joinToString(", ") { it.name }
}
