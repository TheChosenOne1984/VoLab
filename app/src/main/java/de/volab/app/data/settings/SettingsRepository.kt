package de.volab.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Non-secret settings. Secrets (API key, PIN hash) live in [de.volab.app.data.secure.SecretStore]. */
@Singleton
class SettingsRepository internal constructor(private val store: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.settingsStore)

    private object Keys {
        val baseUrl = stringPreferencesKey("provider_base_url")
        val model = stringPreferencesKey("provider_model")
        val strictPrivacy = booleanPreferencesKey("provider_strict_privacy")
        val privacyMode = stringPreferencesKey("privacy_mode")
        val aiConsent = booleanPreferencesKey("ai_consent")
        val cloudSpeech = booleanPreferencesKey("cloud_speech_allowed")
        val ttsRate = floatPreferencesKey("tts_rate")
        val ttsAutoPlay = booleanPreferencesKey("tts_auto_play")
        val ignoreArticles = booleanPreferencesKey("ignore_articles")
        val sessionSize = intPreferencesKey("session_size")
        val lastOrder = stringPreferencesKey("last_order")
        val lastDirection = stringPreferencesKey("last_direction")
        val lastAnswerType = stringPreferencesKey("last_answer_type")
        val biometric = booleanPreferencesKey("biometric_enabled")
        val pinFailures = intPreferencesKey("pin_failures")
        val pinLockedUntil = longPreferencesKey("pin_locked_until")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        val defaults = AppSettings()
        AppSettings(
            provider = ProviderConfig(
                baseUrl = p[Keys.baseUrl] ?: ProviderConfig.DEFAULT_BASE_URL,
                model = p[Keys.model] ?: ProviderConfig.DEFAULT_MODEL,
                strictProviderPrivacy = p[Keys.strictPrivacy] ?: true,
            ),
            privacyMode = p[Keys.privacyMode].toEnum(defaults.privacyMode),
            aiConsentGiven = p[Keys.aiConsent] ?: false,
            cloudSpeechAllowed = p[Keys.cloudSpeech] ?: false,
            ttsRate = p[Keys.ttsRate] ?: defaults.ttsRate,
            ttsAutoPlay = p[Keys.ttsAutoPlay] ?: defaults.ttsAutoPlay,
            ignoreArticles = p[Keys.ignoreArticles] ?: defaults.ignoreArticles,
            sessionSize = p[Keys.sessionSize] ?: defaults.sessionSize,
            lastOrder = p[Keys.lastOrder].toEnum(defaults.lastOrder),
            lastDirection = p[Keys.lastDirection].toEnum(defaults.lastDirection),
            lastAnswerType = p[Keys.lastAnswerType].toEnum(defaults.lastAnswerType),
            biometricEnabled = p[Keys.biometric] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setProvider(config: ProviderConfig) = store.edit {
        it[Keys.baseUrl] = config.baseUrl.trim().trimEnd('/')
        it[Keys.model] = config.model.trim()
        it[Keys.strictPrivacy] = config.strictProviderPrivacy
    }

    suspend fun setPrivacyMode(mode: PrivacyMode) = store.edit { it[Keys.privacyMode] = mode.name }

    suspend fun setAiConsent(given: Boolean) = store.edit { it[Keys.aiConsent] = given }

    suspend fun setCloudSpeechAllowed(allowed: Boolean) = store.edit { it[Keys.cloudSpeech] = allowed }

    suspend fun setTtsRate(rate: Float) = store.edit { it[Keys.ttsRate] = rate.coerceIn(0.5f, 1.5f) }

    suspend fun setTtsAutoPlay(enabled: Boolean) = store.edit { it[Keys.ttsAutoPlay] = enabled }

    suspend fun setIgnoreArticles(enabled: Boolean) = store.edit { it[Keys.ignoreArticles] = enabled }

    suspend fun setSessionSize(size: Int) = store.edit { it[Keys.sessionSize] = size.coerceIn(5, 100) }

    suspend fun setBiometricEnabled(enabled: Boolean) = store.edit { it[Keys.biometric] = enabled }

    suspend fun rememberStudyChoice(order: StudyOrder, direction: StudyDirection, answerType: AnswerType) = store.edit {
        it[Keys.lastOrder] = order.name
        it[Keys.lastDirection] = direction.name
        it[Keys.lastAnswerType] = answerType.name
    }

    // --- PIN rate limiting (not secret; wiping app data wipes everything anyway) -------------
    suspend fun pinFailures(): Pair<Int, Long> {
        val p = store.data.first()
        return (p[Keys.pinFailures] ?: 0) to (p[Keys.pinLockedUntil] ?: 0L)
    }

    suspend fun setPinFailures(count: Int, lockedUntil: Long) = store.edit {
        it[Keys.pinFailures] = count
        it[Keys.pinLockedUntil] = lockedUntil
    }

    suspend fun clear() = store.edit { it.clear() }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
