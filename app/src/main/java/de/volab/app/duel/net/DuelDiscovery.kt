package de.volab.app.duel.net

import java.io.Closeable
import java.net.InetAddress
import kotlinx.coroutines.flow.Flow

/** A game found in the local network. */
data class DuelHost(val key: String, val deviceName: String, val proto: Int, val address: InetAddress, val port: Int)

enum class DiscoveryError { PERMISSION, FAILED }

class DiscoveryException(val error: DiscoveryError) : Exception(error.name)

/**
 * Finding games in the local network (DNS-SD via NsdManager in the app, a fake in tests). No location permission,
 * no Bluetooth: only multicast DNS in the current Wi-Fi.
 */
interface DuelDiscovery {
    /** Announces a game until the returned handle is closed. Throws [DiscoveryException]. */
    suspend fun advertise(port: Int, deviceName: String): Closeable

    /** The games found so far (empty list first); fails with [DiscoveryException]. */
    fun browse(): Flow<List<DuelHost>>
}
