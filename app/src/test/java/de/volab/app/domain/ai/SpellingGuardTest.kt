package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpellingGuardTest {
    @Test
    fun `accepts pure spelling fixes`() {
        assertThat(SpellingGuard.accept("to experiance", "to experience")).isEqualTo("to experience")
        assertThat(SpellingGuard.accept("Fahrad", "Fahrrad")).isEqualTo("Fahrrad")
    }

    @Test
    fun `rejects added or removed words`() {
        assertThat(SpellingGuard.accept("to experiance", "to experience pleasure")).isEmpty()
        assertThat(SpellingGuard.accept("to go", "go")).isEmpty()
    }

    @Test
    fun `rejects different words`() {
        assertThat(SpellingGuard.accept("cat", "dog")).isEmpty()
        assertThat(SpellingGuard.accept("Haus", "Gebäude")).isEmpty()
    }

    @Test
    fun `empty or unchanged suggestion means no hint`() {
        assertThat(SpellingGuard.accept("dog", "")).isEmpty()
        assertThat(SpellingGuard.accept("dog", null)).isEmpty()
        assertThat(SpellingGuard.accept("dog", " dog ")).isEmpty()
    }
}
