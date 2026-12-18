package de.volab.app.duel.net

import java.io.Closeable
import java.net.InetAddress
import kotlinx.coroutines.flow.Flow

/**
 * Something found in the local network: a duel ([KIND_DUEL]) or words being shared ([KIND_SHARE], with [title] and
 * [words] for the list).
 */
data class DuelHost(
    val key: String,
    val deviceName: String,
    val proto: Int,
    val address: InetAddress,
    val port: Int,
    val kind: String = KIND_DUEL,
    val title: String = "",
    val words: Int = 0,
) {
    companion object {
        const val KIND_DUEL = "duel"
        const val KIND_SHARE = "share"
    }
}

enum class DiscoveryError { PERMISSION, FAILED }

class DiscoveryException(val error: DiscoveryError) : Exception(error.name)

/**
 * Finding games in the local network (DNS-SD via NsdManager in the app, a fake in tests). No location permission,
 * no Bluetooth: only multicast DNS in the current Wi-Fi.
 */
interface DuelDiscovery {
    /**
     * Announces a game (or shared words) until the returned handle is closed. [extra]: more TXT records (`kind`,
     * `title`, `n`). Throws [DiscoveryException].
     */
    suspend fun advertise(port: Int, deviceName: String, extra: Map<String, String> = emptyMap()): Closeable

    /** The games found so far (empty list first); fails with [DiscoveryException]. */
    fun browse(): Flow<List<DuelHost>>
}
