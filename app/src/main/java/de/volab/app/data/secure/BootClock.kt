package de.volab.app.data.secure

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Time since boot, which the user cannot set (audit L3: the PIN wait must not end by moving the device clock
 * forward). [boot] tells whether a stored value is from this boot; after a restart only the wall clock is left.
 */
@Singleton
class BootClock @Inject constructor(@ApplicationContext private val context: Context) {
    fun elapsed(): Long = SystemClock.elapsedRealtime()

    fun boot(): Int = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
}
