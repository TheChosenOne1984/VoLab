package de.volab.app.data.settings

import de.volab.app.data.secure.SecretStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * One API key per AI service, so a parent can set up several services and switch with one tap.
 * A key saved before per-service keys existed (slot "api_key") belongs to [AppSettings.legacyAiProfile]
 * and is moved to that service's slot the next time its key is changed.
 */
@Singleton
class AiKeyStore @Inject constructor(private val settings: SettingsRepository, private val secrets: SecretStore) {
    data class State(val settings: AppSettings, val withKey: Set<AiProfile>) {
        val active: AiProfile get() = settings.aiProfile

        /** The photo import can use the active service: it has a key, or needs none (own server). */
        val ready: Boolean get() = active in withKey || !active.keyRequired
    }

    val state: Flow<State> = combine(settings.settings, secrets.apiKeySlots) { s, slots ->
        State(s, AiProfile.entries.filter { hasKey(it, s, slots) }.toSet())
    }

    suspend fun ready(): Boolean = state.first().ready

    suspend fun key(profile: AiProfile): String? =
        secrets.apiKey(slot(profile)) ?: if (profile == settings.current().legacyAiProfile) secrets.apiKey(LEGACY) else null

    suspend fun setKey(profile: AiProfile, key: String?) {
        secrets.setApiKey(slot(profile), key)
        if (profile == settings.current().legacyAiProfile) secrets.setApiKey(LEGACY, null)
    }

    suspend fun deleteAll() {
        AiProfile.entries.forEach { secrets.setApiKey(slot(it), null) }
        secrets.setApiKey(LEGACY, null)
    }

    private fun hasKey(p: AiProfile, s: AppSettings, slots: Set<String>) = slot(p) in slots || (p == s.legacyAiProfile && LEGACY in slots)

    private companion object {
        const val LEGACY = SecretStore.API_PREFIX

        fun slot(p: AiProfile) = "${SecretStore.API_PREFIX}_${p.name.lowercase()}"
    }
}
