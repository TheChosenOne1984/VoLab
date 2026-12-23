package de.volab.app.duel.android

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.DiscoveryException
import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.LocalAddressPolicy
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.SetupValidator
import java.io.Closeable
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * DNS-SD in the local Wi-Fi via NsdManager (Addendum 02): service type `_vokabelduell._tcp`, TXT records `proto`,
 * `app`, `dev`. No location permission and no multicast lock are needed for NsdManager; on Android 17+ it needs the
 * local network permission (FAILURE_PERMISSION_DENIED otherwise).
 */
class NsdDiscovery @Inject constructor(@ApplicationContext private val context: Context) : DuelDiscovery {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val executor = Executor { it.run() }

    /**
     * Before Android 14 the system runs only one resolve per app at a time and has no way to cancel it. If one never
     * answers (the game was gone), every later resolve fails with "already active" until the app restarts – games
     * were not found any more after the first one. Then resolving moves to a new NsdManager (a new client of the
     * system service, via a fresh context); the stuck one is left behind.
     */
    @Volatile private var resolver: NsdManager = nsd

    override suspend fun advertise(port: Int, deviceName: String, extra: Map<String, String>): Closeable {
        var attempt = 0
        while (true) {
            try {
                return register(port, deviceName, extra)
            } catch (e: DiscoveryException) {
                if (e.error == DiscoveryError.PERMISSION || ++attempt >= RETRIES) throw e
                delay(RETRY_MS * attempt)
            }
        }
    }

    private suspend fun register(port: Int, deviceName: String, extra: Map<String, String>): Closeable =
        suspendCancellableCoroutine { cont ->
            val info = NsdServiceInfo().apply {
                serviceName = deviceName.take(MAX_NAME).ifBlank { "VoLab" }
                serviceType = Protocol.SERVICE_TYPE
                setPort(port)
                setAttribute("proto", Protocol.VERSION.toString())
                setAttribute("app", APP)
                setAttribute("dev", deviceName.take(MAX_NAME))
                extra.forEach { (k, v) -> setAttribute(k, v.take(MAX_NAME)) }
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(registered: NsdServiceInfo) {
                    val handle = Closeable { runCatching { nsd.unregisterService(this) } }
                    if (cont.isActive) cont.resume(handle) else handle.close()
                }

                override fun onRegistrationFailed(failed: NsdServiceInfo, errorCode: Int) {
                    if (cont.isActive) cont.resumeWithException(DiscoveryException(errorOf(errorCode)))
                }

                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit

                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            }
            cont.invokeOnCancellation { runCatching { nsd.unregisterService(listener) } }
            try {
                nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (e: RuntimeException) {
                cont.resumeWithException(DiscoveryException(DiscoveryError.FAILED))
            }
        }

    override fun browse(): Flow<List<DuelHost>> = callbackFlow {
        val hosts = LinkedHashMap<String, DuelHost>()
        val found = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val callbacks = mutableListOf<Any>()

        fun publish() = trySend(hosts.values.toList())

        fun update(info: NsdServiceInfo, addresses: List<InetAddress>) {
            val host = toHost(info, addresses)
            if (host == null) hosts.remove(info.serviceName) else hosts[info.serviceName] = host
            publish()
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close(DiscoveryException(errorOf(errorCode)))
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                found.trySend(info)
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                launch {
                    hosts.remove(info.serviceName)
                    publish()
                }
            }
        }
        // Resolve one service at a time (before Android 14 only one resolve may run at once).
        launch {
            for (info in found) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    callbacks += watch(info) { updated, addresses -> launch { update(updated, addresses) } }
                } else {
                    resolveLegacy(info)?.let { update(it, listOfNotNull(legacyHost(it))) }
                }
            }
        }
        publish()
        try {
            nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            close(DiscoveryException(DiscoveryError.FAILED))
        }
        awaitClose {
            runCatching { nsd.stopServiceDiscovery(listener) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                callbacks.forEach { runCatching { nsd.unregisterServiceInfoCallback(it as NsdManager.ServiceInfoCallback) } }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun watch(info: NsdServiceInfo, onUpdate: (NsdServiceInfo, List<InetAddress>) -> Unit): NsdManager.ServiceInfoCallback {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

            override fun onServiceUpdated(updated: NsdServiceInfo) = onUpdate(updated, updated.hostAddresses)

            override fun onServiceLost() = onUpdate(info, emptyList())

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        nsd.registerServiceInfoCallback(info, executor, callback)
        return callback
    }

    @Suppress("DEPRECATION")
    private fun legacyHost(info: NsdServiceInfo): InetAddress? = info.host

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacy(info: NsdServiceInfo): NsdServiceInfo? {
        repeat(RETRIES) { attempt ->
            val manager = resolver
            val result = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                suspendCancellableCoroutine<Result<NsdServiceInfo>> { cont ->
                    try {
                        manager.resolveService(
                            info,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) =
                                    cont.resume(Result.failure(ResolveFailed(errorCode)))

                                override fun onServiceResolved(resolved: NsdServiceInfo) = cont.resume(Result.success(resolved))
                            },
                        )
                    } catch (e: RuntimeException) {
                        cont.resume(Result.failure(e))
                    }
                }
            }
            result?.getOrNull()?.let { return it }
            // No answer, or an earlier resolve still blocks this client: continue with a fresh one.
            if (result == null || (result.exceptionOrNull() as? ResolveFailed)?.code == NsdManager.FAILURE_ALREADY_ACTIVE) {
                freshResolver(manager)
            }
            delay(RETRY_MS * (attempt + 1))
        }
        return null
    }

    private class ResolveFailed(val code: Int) : Exception("resolve failed: $code")

    @Synchronized
    private fun freshResolver(stuck: NsdManager) {
        if (resolver !== stuck) return
        // A new context has its own service cache, so this is a new NsdManager with its own connection.
        val fresh = context.createConfigurationContext(context.resources.configuration).getSystemService(NsdManager::class.java)
        if (fresh != null && fresh !== stuck) resolver = fresh
    }

    private fun toHost(info: NsdServiceInfo, addresses: List<InetAddress>): DuelHost? {
        val attrs = info.attributes
        fun attr(key: String) = attrs[key]?.toString(Charsets.UTF_8)
        if (attr("app") != APP) return null
        // Local addresses only; IPv4 first (works on every Wi-Fi and hotspot).
        val address =
            addresses.filter(LocalAddressPolicy::isLocal).sortedBy { if (it is Inet4Address) 0 else 1 }.firstOrNull() ?: return null
        return DuelHost(
            key = info.serviceName,
            // Names come from any device in the Wi-Fi: no control or direction characters, short (audit L7).
            deviceName = SetupValidator.clean(attr("dev")?.ifBlank { null } ?: info.serviceName, MAX_NAME).ifBlank { "VoLab" },
            proto = attr("proto")?.toIntOrNull() ?: 0,
            address = address,
            port = info.port,
            kind = attr("kind") ?: DuelHost.KIND_DUEL,
            title = SetupValidator.clean(attr("title").orEmpty(), MAX_NAME),
            words = attr("n")?.toIntOrNull() ?: 0,
        )
    }

    private companion object {
        const val APP = "volab"
        const val MAX_NAME = 40
        const val RETRIES = 3
        const val RETRY_MS = 500L
        const val RESOLVE_TIMEOUT_MS = 5_000L

        /** NsdManager.FAILURE_PERMISSION_DENIED (Android 17: local network permission missing). */
        const val FAILURE_PERMISSION_DENIED = 7

        fun errorOf(code: Int) = if (code == FAILURE_PERMISSION_DENIED) DiscoveryError.PERMISSION else DiscoveryError.FAILED
    }
}
