package de.volab.app.share

import de.volab.app.duel.protocol.SetupValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One word pair to pass on. Short field names: every byte counts in a QR code. */
@Serializable
data class ShareWord(
    /** Word (source language). */
    val s: String,
    /** Translation (target language). */
    val t: String,
    /** Other accepted translations. */
    val a: List<String> = emptyList(),
    /** Notes, only if the sender chose to include them. */
    val n: String = "",
)

@Serializable
data class ShareList(val name: String, val words: List<ShareWord>)

/**
 * Words passed from one device to another (QR code or Wi-Fi): only texts and list names. No learning progress, no
 * ids, nothing about the learner.
 */
@Serializable
data class SharePackage(
    /** Format version. */
    val v: Int = VERSION,
    val src: String,
    val tgt: String,
    /** The sender's name for the language (used when the receiver creates a new one). */
    val lang: String = "",
    val lists: List<ShareList>,
) {
    val wordCount: Int get() = lists.sumOf { it.words.size }

    companion object {
        const val VERSION = 1
        const val MAX_WORDS = 2_000
        const val MAX_LISTS = 50
        const val MAX_NAME = 60
        const val MAX_NOTE = 500

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
        }
    }
}

/** Checks and cleans what came from another device (never trust the sender). */
object ShareValidator {
    private val LOCALE = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}$")

    fun validate(p: SharePackage): SharePackage? {
        if (p.v != SharePackage.VERSION) return null
        if (!LOCALE.matches(p.src) || !LOCALE.matches(p.tgt)) return null
        if (p.lists.isEmpty() || p.lists.size > SharePackage.MAX_LISTS || p.wordCount > SharePackage.MAX_WORDS) return null
        val lists = p.lists.map { l ->
            ShareList(
                SetupValidator.clean(l.name, SharePackage.MAX_NAME).ifBlank { "?" },
                l.words.map { w ->
                    ShareWord(
                        SetupValidator.clean(w.s),
                        SetupValidator.clean(w.t),
                        w.a.take(10).map { SetupValidator.clean(it) }.filter { it.isNotEmpty() },
                        cleanNote(w.n),
                    )
                }.filter { it.s.isNotEmpty() && it.t.isNotEmpty() },
            )
        }.filter { it.words.isNotEmpty() }
        if (lists.isEmpty()) return null
        return p.copy(lang = SetupValidator.clean(p.lang, SharePackage.MAX_NAME), lists = lists)
    }

    /** Notes may have line breaks; other control characters go. */
    private fun cleanNote(n: String) = n.split('\n').joinToString("\n") { SetupValidator.clean(it, SharePackage.MAX_NOTE) }.trim()
        .take(SharePackage.MAX_NOTE)
}
