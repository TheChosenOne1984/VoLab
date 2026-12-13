package de.volab.app.data.repo

import javax.inject.Inject
import javax.inject.Singleton

/** Injectable time source so scheduling and tests are deterministic. */
interface Clock {
    fun now(): Long
}

@Singleton
class SystemClock @Inject constructor() : Clock {
    override fun now(): Long = System.currentTimeMillis()
}
