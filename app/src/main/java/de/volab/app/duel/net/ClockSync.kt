package de.volab.app.duel.net

/**
 * NTP-style clock offset between host and guest: for each ping, offset = guestTime − (sent + received) / 2. The median
 * of several samples is robust against a single slow packet. offset = guest clock − host clock.
 */
object ClockSync {
    const val SAMPLES = 5

    data class Sample(val sentAt: Long, val guestTime: Long, val receivedAt: Long) {
        val offset: Long get() = guestTime - (sentAt + receivedAt) / 2
        val rtt: Long get() = receivedAt - sentAt
    }

    fun offset(samples: List<Sample>): Long {
        require(samples.isNotEmpty())
        val sorted = samples.map { it.offset }.sorted()
        return sorted[sorted.size / 2]
    }
}

/** Monotonic clock in ms (SystemClock.elapsedRealtime in the app). */
fun interface MonoClock {
    fun now(): Long

    companion object {
        val Jvm = MonoClock { System.nanoTime() / 1_000_000 }
    }
}
