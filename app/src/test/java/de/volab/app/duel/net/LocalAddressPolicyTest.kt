package de.volab.app.duel.net

import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAddressPolicyTest {
    private fun ip(s: String) = InetAddress.getByName(s) // literals only: no DNS lookup

    @Test
    fun localAddressesAreAllowed() {
        listOf(
            "127.0.0.1", "10.0.0.5", "172.16.0.1", "172.31.255.254", "192.168.178.20", "169.254.10.1",
            "::1", "fe80::1", "fd12:3456:789a::1", "fc00::1",
        ).forEach { assertTrue(it, LocalAddressPolicy.isLocal(ip(it))) }
    }

    @Test
    fun internetAddressesAreRefused() {
        listOf(
            "8.8.8.8", "1.1.1.1", "172.32.0.1", "172.15.255.255", "100.64.0.1", "192.169.0.1", "11.0.0.1",
            "2001:4860:4860::8888", "2a00:1450::1", "224.0.0.251", "0.0.0.0", "::ffff:8.8.8.8",
        ).forEach { assertFalse(it, LocalAddressPolicy.isLocal(ip(it))) }
    }

    @Test(expected = NotLocalException::class)
    fun connectorRefusesInternetBeforeSendingAnything() = runBlocking {
        DuelConnector.Tcp.connect(ip("8.8.8.8"), 443, 100)
        Unit
    }

    @Test
    fun clockOffsetIsTheMedian() {
        val samples = listOf(
            ClockSync.Sample(0, 1_010, 20), // offset 1000
            ClockSync.Sample(100, 1_115, 130), // 1000
            ClockSync.Sample(200, 1_900, 1_200), // slow packet: 1200
            ClockSync.Sample(300, 1_302, 304), // 1000
            ClockSync.Sample(400, 1_399, 402), // 998
        )
        assertTrue(ClockSync.offset(samples) == 1_000L)
    }
}
