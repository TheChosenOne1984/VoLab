package de.volab.app.speech

/** What the learning screens need from speech recognition (replaceable by a fake in tests). */
interface AnswerListener {
    fun anyRecognizerAvailable(): Boolean

    fun onDeviceAvailable(): Boolean

    suspend fun listen(localeTag: String, cloudAllowed: Boolean): SpeechResult
}
