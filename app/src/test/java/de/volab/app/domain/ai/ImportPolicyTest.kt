package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.settings.PrivacyMode
import org.junit.Test

class ImportPolicyTest {
    @Test
    fun `local only always blocks`() {
        listOf(true, false).forEach {
            assertThat(ImportPolicy.effective(it, PrivacyMode.LOCAL_ONLY, true, true))
                .isEqualTo(AiImportMode.Blocked(AiBlockReason.PRIVACY_LOCAL_ONLY))
        }
    }

    @Test
    fun `learner without online permission blocks`() {
        assertThat(ImportPolicy.effective(false, PrivacyMode.IMAGES_ALLOWED, true, true))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.LEARNER_OFF))
    }

    @Test
    fun `consent and key are required`() {
        assertThat(ImportPolicy.effective(true, PrivacyMode.IMAGES_ALLOWED, false, true))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.NO_CONSENT))
        assertThat(ImportPolicy.effective(true, PrivacyMode.IMAGES_ALLOWED, true, false))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.NO_API_KEY))
    }

    @Test
    fun `privacy mode decides text or image`() {
        assertThat(ImportPolicy.effective(true, PrivacyMode.TEXT_ONLY, true, true)).isEqualTo(AiImportMode.TextOnly)
        assertThat(ImportPolicy.effective(true, PrivacyMode.IMAGES_ALLOWED, true, true)).isEqualTo(AiImportMode.Image)
    }
}
