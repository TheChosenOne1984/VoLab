package de.volab.app.tts

/** What the learning screens need from text-to-speech (replaceable by a fake in tests). */
interface Speaker {
    suspend fun speak(text: String, localeTag: String, rate: Float): Boolean

    suspend fun speakAndWait(text: String, localeTag: String, rate: Float): Boolean

    fun stop()
}
