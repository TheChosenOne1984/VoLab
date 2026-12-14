package de.volab.app.ocr

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import de.volab.app.domain.offline.LanguageIdentifier
import de.volab.app.privacy.await
import javax.inject.Inject
import javax.inject.Singleton

/** ML Kit language identification, fully on the device (bundled model). Supports Latin ("la"). */
@Singleton
class MlKitLanguageIdentifier @Inject constructor() : LanguageIdentifier {
    override suspend fun identify(text: String): Map<String, Float> {
        if (text.isBlank()) return emptyMap()
        val client = LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.01f).build())
        return try {
            client.identifyPossibleLanguages(text.take(MAX_CHARS)).await()
                .filter { it.languageTag != "und" }
                .associate { it.languageTag to it.confidence }
        } finally {
            client.close()
        }
    }

    private companion object {
        const val MAX_CHARS = 2_000
    }
}
