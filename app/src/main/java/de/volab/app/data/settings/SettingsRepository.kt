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
import de.volab.app.Features
import de.volab.app.duel.game.DuelOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Non-secret settings. Secrets (API key, PIN hash) live in [de.volab.app.data.secure.SecretStore]. */
@Singleton
class SettingsRepository internal constructor(private val store: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.settingsStore)

    private object Keys {
        // Before per-service profiles: one provider. Still read (never written) to adopt old settings.
        val baseUrl = stringPreferencesKey("provider_base_url")
        val model = stringPreferencesKey("provider_model")
        val strictPrivacy = booleanPreferencesKey("provider_strict_privacy")
        val aiProfile = stringPreferencesKey("ai_profile")

        fun url(p: AiProfile) = stringPreferencesKey("ai_${p.name.lowercase()}_base_url")

        fun model(p: AiProfile) = stringPreferencesKey("ai_${p.name.lowercase()}_model")

        fun strict(p: AiProfile) = booleanPreferencesKey("ai_${p.name.lowercase()}_strict_privacy")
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
        val pinLockedUntilElapsed = longPreferencesKey("pin_locked_until_elapsed")
        val pinLockBoot = intPreferencesKey("pin_lock_boot")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val duelHistory = stringPreferencesKey("duel_history")
        val duelSpeak = booleanPreferencesKey("duel_speak")
        val duelOptions = stringPreferencesKey("duel_options")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        val defaults = AppSettings()
        // Old single-provider settings belong to the profile their address points to.
        val legacy = AiProfile.detect(p[Keys.baseUrl] ?: ProviderConfig.DEFAULT_BASE_URL)
        AppSettings(
            // `offline` flavor: only the hand-over to an AI app exists (it needs no network permission).
            aiProfile = if (Features.ONLINE_AI) p[Keys.aiProfile].toEnum(legacy) else AiProfile.APP,
            profiles = AiProfile.entries.associateWith { profile ->
                val old = profile == legacy
                ProviderConfig(
                    baseUrl = if (profile.urlEditable || old) {
                        p[Keys.url(profile)] ?: p[Keys.baseUrl].takeIf { old } ?: profile.defaultUrl
                    } else {
                        profile.defaultUrl
                    },
                    model = p[Keys.model(profile)] ?: p[Keys.model].takeIf { old } ?: profile.defaultModel,
                    strictProviderPrivacy = p[Keys.strict(profile)] ?: p[Keys.strictPrivacy].takeIf { old } ?: true,
                )
            },
            legacyAiProfile = legacy,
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
            onboardingDone = p[Keys.onboardingDone] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    /** Switches the AI service the photo import uses. */
    suspend fun setAiProfile(profile: AiProfile) = store.edit { it[Keys.aiProfile] = profile.name }

    /** Saves the settings of one AI service (the address only where it is editable). */
    suspend fun setProfileConfig(profile: AiProfile, config: ProviderConfig) = store.edit {
        if (profile.urlEditable) it[Keys.url(profile)] = config.baseUrl.trim().trimEnd('/')
        it[Keys.model(profile)] = config.model.trim()
        it[Keys.strict(profile)] = config.strictProviderPrivacy
    }

    suspend fun setPrivacyMode(mode: PrivacyMode) = store.edit { it[Keys.privacyMode] = mode.name }

    suspend fun setAiConsent(given: Boolean) = store.edit { it[Keys.aiConsent] = given }

    suspend fun setCloudSpeechAllowed(allowed: Boolean) = store.edit { it[Keys.cloudSpeech] = allowed }

    suspend fun setTtsRate(rate: Float) = store.edit { it[Keys.ttsRate] = rate.coerceIn(0.5f, 1.5f) }

    suspend fun setTtsAutoPlay(enabled: Boolean) = store.edit { it[Keys.ttsAutoPlay] = enabled }

    suspend fun setIgnoreArticles(enabled: Boolean) = store.edit { it[Keys.ignoreArticles] = enabled }

    suspend fun setSessionSize(size: Int) = store.edit { it[Keys.sessionSize] = size.coerceIn(5, 100) }

    suspend fun setOnboardingDone() = store.edit { it[Keys.onboardingDone] = true }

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
        it.remove(Keys.pinLockedUntilElapsed)
        it.remove(Keys.pinLockBoot)
    }

    /** The end of the PIN wait in time since boot, with the boot it belongs to (see BootClock). */
    suspend fun pinLockElapsed(): Pair<Long, Int>? {
        val p = store.data.first()
        val until = p[Keys.pinLockedUntilElapsed] ?: return null
        return until to (p[Keys.pinLockBoot] ?: return null)
    }

    suspend fun setPinLockElapsed(untilElapsed: Long, boot: Int) = store.edit {
        it[Keys.pinLockedUntilElapsed] = untilElapsed
        it[Keys.pinLockBoot] = boot
    }

    // --- Duel (Addendum 02): local history, nothing is ever sent ----------------------------------

    /** Played duels, newest first (at most [DuelHistory.MAX]). */
    val duelHistory: Flow<List<DuelHistoryEntry>> = store.data.map { DuelHistory.decode(it[Keys.duelHistory]) }

    suspend fun addDuelHistory(entry: DuelHistoryEntry) = store.edit {
        it[Keys.duelHistory] = DuelHistory.encode(listOf(entry) + DuelHistory.decode(it[Keys.duelHistory]))
    }

    suspend fun clearDuelHistory(learnerId: Long) = store.edit {
        it[Keys.duelHistory] = DuelHistory.encode(DuelHistory.decode(it[Keys.duelHistory]).filter { e -> e.learnerId != learnerId })
    }

    /** Read words aloud in the duel (per device, off by default). */
    val duelSpeak: Flow<Boolean> = store.data.map { it[Keys.duelSpeak] ?: false }

    suspend fun setDuelSpeak(enabled: Boolean) = store.edit { it[Keys.duelSpeak] = enabled }

    /** The host's last game options, as a starting point for the next game. */
    val duelOptions: Flow<DuelOptions> = store.data.map { p ->
        p[Keys.duelOptions]?.let { runCatching { DuelHistory.json.decodeFromString(DuelOptions.serializer(), it) }.getOrNull() }
            ?: DuelOptions()
    }

    suspend fun setDuelOptions(options: DuelOptions) = store.edit {
        it[Keys.duelOptions] = DuelHistory.json.encodeToString(DuelOptions.serializer(), options)
    }

    suspend fun clear() = store.edit { it.clear() }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
