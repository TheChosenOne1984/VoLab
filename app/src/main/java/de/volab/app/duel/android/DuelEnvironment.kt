package de.volab.app.duel.android

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.duel.net.DuelConnector
import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.protocol.SetupValidator
import javax.inject.Inject

/** What the duel needs from the device; replaced by loopback fakes in UI tests. */
interface DuelEnvironment {
    val discovery: DuelDiscovery
    val connector: DuelConnector
    val clock: MonoClock
    val timing: DuelTiming

    /** The name other players see: the system device name, never the child's name. */
    fun deviceName(): String

    val appVersion: String
}

class AndroidDuelEnvironment @Inject constructor(@ApplicationContext private val context: Context, override val discovery: NsdDiscovery) :
    DuelEnvironment {
    override val connector = DuelConnector.Tcp
    override val clock = MonoClock { SystemClock.elapsedRealtime() }
    override val timing = DuelTiming()

    override fun deviceName(): String {
        val name = runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        return SetupValidator.deviceName(name?.ifBlank { null } ?: Build.MODEL)
    }

    override val appVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"
}
