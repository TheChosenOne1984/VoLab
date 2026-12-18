package de.volab.app.domain.offline

import com.google.common.truth.Truth.assertThat
import de.volab.app.domain.ai.SuggestRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class OnDeviceSuggesterTest {
    private class FakeLlm(val answer: (call: Int, prompt: String) -> String) : OnDeviceLlm {
        val prompts = mutableListOf<String>()

        override suspend fun status() = OnDeviceAiStatus.READY

        override fun download(): Flow<Float?> = emptyFlow()

        override suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String {
            prompts += prompt
            return answer(prompts.size, prompt)
        }
    }

    /** Letters only: the filter drops words with digits. */
    private fun name(i: Int) = "" + ('a' + i / 26) + ('a' + i % 26)

    private fun batch(from: Int, n: Int) =
        """{"items":[""" + (from until from + n).joinToString(",") { """{"source":"Wort${name(it)}","target":"word${name(it)}"}""" } + "]}"

    @Test
    fun `asks in batches of ten until the count is reached`() = runTest {
        val llm = FakeLlm { call, _ -> batch((call - 1) * 10, 10) }
        val progress = mutableListOf<Int>()
        val words = OnDeviceSuggester(llm).suggest(SuggestRequest("de", "en", 4, 30, "Tiere")) { progress += it }
        assertThat(words).hasSize(30)
        assertThat(llm.prompts).hasSize(3)
        assertThat(progress).containsExactly(10, 20, 30).inOrder()
        // Later batches list what is already there.
        assertThat(llm.prompts[1]).contains("Do not repeat these words: Wortaa")
        assertThat(llm.prompts[0]).startsWith("Create exactly 10 vocabulary pairs for grade 4 on the topic «Tiere».")
    }

    @Test
    fun `stops when the model gives nothing new (e g declined topic)`() = runTest {
        val llm = FakeLlm { _, _ -> """{"items":[]}""" }
        val words = OnDeviceSuggester(llm).suggest(SuggestRequest("de", "en", 4, 100, "Quatsch"))
        assertThat(words).isEmpty()
        assertThat(llm.prompts).hasSize(2)
    }

    @Test
    fun `repeated words and broken answers do not count`() = runTest {
        val llm = FakeLlm { call, _ -> if (call == 2) "kaputt" else batch(0, 10) }
        val words = OnDeviceSuggester(llm).suggest(SuggestRequest("de", "en", 4, 20))
        assertThat(words).hasSize(10)
        assertThat(llm.prompts).hasSize(3)
    }
}
