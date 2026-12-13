package de.volab.app.speech

/** What the learning screens need from speech recognition (replaceable by a fake in tests). */
interface AnswerListener {
    fun anyRecognizerAvailable(): Boolean

    fun onDeviceAvailable(): Boolean

    suspend fun listen(localeTag: String, cloudAllowed: Boolean): SpeechResult

    /** On-device recognition status for one language (parent area). */
    suspend fun onDeviceStatus(localeTag: String): OnDeviceStatus

    /** Asks the system to download the on-device language pack; started by a parent. */
    suspend fun downloadLanguagePack(localeTag: String): Boolean
}
