package de.volab.app.data.secure

import de.volab.app.data.repo.Clock
import de.volab.app.data.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

sealed interface PinCheck {
    data object Ok : PinCheck

    data class Wrong(val attemptsBeforeLock: Int) : PinCheck

    data class Locked(val untilMillis: Long) : PinCheck

    /**
     * A PIN is set but cannot be read: the device's key store lost the key (rare, e.g. after a system update). No PIN
     * can be right then; saying "wrong" would only run into the wait (audit L4).
     */
    data object Unreadable : PinCheck
}

/**
 * Optional PIN for Settings (Addendum 01): hashing, verification with exponential backoff, and the "unlocked" state.
 * Without a PIN, Settings are open ([isOpen]).
 */
@Singleton
class PinManager @Inject constructor(
    private val secrets: SecretStore,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val bootClock: BootClock,
) {
    private val hasher = PinHasher()

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    val hasPin: StateFlow<Boolean> get() = secrets.hasPin

    suspend fun setPin(pin: String) {
        require(isValidPin(pin))
        val encoded = withContext(Dispatchers.Default) { hasher.hash(pin) }
        secrets.setPinHash(encoded)
        settings.setPinFailures(0, 0)
        _unlocked.value = true
    }

    /**
     * Returns the lock end time (wall clock, for the countdown) if currently locked, otherwise null. Within the same
     * boot the time since boot decides, so moving the device clock forward does not end the wait (audit L3).
     */
    suspend fun lockedUntil(): Long? {
        val (_, until) = settings.pinFailures()
        if (until == 0L) return null
        val now = clock.now()
        val sinceBoot = settings.pinLockElapsed()
        if (sinceBoot != null && sinceBoot.second == bootClock.boot()) {
            val left = sinceBoot.first - bootClock.elapsed()
            return if (left > 0) now + left else null
        }
        return until.takeIf { it > now }
    }

    suspend fun verify(pin: String): PinCheck {
        lockedUntil()?.let { return PinCheck.Locked(it) }
        val stored = secrets.pinHash() ?: return if (secrets.hasPin.value) PinCheck.Unreadable else PinCheck.Wrong(FREE_ATTEMPTS)
        val ok = withContext(Dispatchers.Default) { hasher.verify(pin, stored) }
        if (ok) {
            settings.setPinFailures(0, 0)
            _unlocked.value = true
            return PinCheck.Ok
        }
        val (failures, _) = settings.pinFailures()
        val count = failures + 1
        val lockMs = lockDurationMs(count)
        val until = if (lockMs > 0) clock.now() + lockMs else 0L
        settings.setPinFailures(count, until)
        if (lockMs > 0) settings.setPinLockElapsed(bootClock.elapsed() + lockMs, bootClock.boot())
        return if (lockMs > 0) PinCheck.Locked(until) else PinCheck.Wrong(FREE_ATTEMPTS - count)
    }

    /** Settings may be shown: no PIN set, or unlocked with it. */
    fun isOpen(): Boolean = !hasPin.value || _unlocked.value

    /** Removes the PIN. Biometric unlock only makes sense with a PIN, so it is turned off too. */
    suspend fun removePin() {
        secrets.clearPin()
        settings.setBiometricEnabled(false)
        de.volab.app.ui.common.Biometrics.deleteKey()
        settings.setPinFailures(0, 0)
        _unlocked.value = false
    }

    /** Called after a successful biometric prompt. */
    fun unlockWithBiometric() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }

    companion object {
        const val MIN_LENGTH = 4
        const val MAX_LENGTH = 8
        const val FREE_ATTEMPTS = 5
        private const val BASE_LOCK_MS = 30_000L
        private const val MAX_LOCK_MS = 60 * 60_000L

        fun isValidPin(pin: String) = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it.isDigit() }

        /** 5 free attempts, then 30 s, 60 s, 2 min, ... capped at 1 h. */
        fun lockDurationMs(failures: Int): Long {
            if (failures < FREE_ATTEMPTS) return 0
            val exp = (failures - FREE_ATTEMPTS).coerceAtMost(10)
            return (BASE_LOCK_MS shl exp).coerceAtMost(MAX_LOCK_MS)
        }
    }
}
