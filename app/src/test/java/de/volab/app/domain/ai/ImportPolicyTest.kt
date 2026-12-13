package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.ImportPermission
import de.volab.app.data.settings.PrivacyMode
import org.junit.Test

class ImportPolicyTest {
    @Test
    fun `local only always blocks`() {
        ImportPermission.entries.forEach {
            assertThat(ImportPolicy.effective(it, PrivacyMode.LOCAL_ONLY, true, true))
                .isEqualTo(AiImportMode.Blocked(AiBlockReason.PRIVACY_LOCAL_ONLY))
        }
    }

    @Test
    fun `learner off blocks`() {
        assertThat(ImportPolicy.effective(ImportPermission.OFF, PrivacyMode.IMAGES_ALLOWED, true, true))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.LEARNER_OFF))
    }

    @Test
    fun `consent and key are required`() {
        assertThat(ImportPolicy.effective(ImportPermission.IMAGE, PrivacyMode.IMAGES_ALLOWED, false, true))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.NO_CONSENT))
        assertThat(ImportPolicy.effective(ImportPermission.IMAGE, PrivacyMode.IMAGES_ALLOWED, true, false))
            .isEqualTo(AiImportMode.Blocked(AiBlockReason.NO_API_KEY))
    }

    @Test
    fun `the stricter setting wins`() {
        assertThat(ImportPolicy.effective(ImportPermission.IMAGE, PrivacyMode.TEXT_ONLY, true, true)).isEqualTo(AiImportMode.TextOnly)
        assertThat(
            ImportPolicy.effective(ImportPermission.TEXT_ONLY, PrivacyMode.IMAGES_ALLOWED, true, true),
        ).isEqualTo(AiImportMode.TextOnly)
        assertThat(ImportPolicy.effective(ImportPermission.IMAGE, PrivacyMode.IMAGES_ALLOWED, true, true)).isEqualTo(AiImportMode.Image)
    }
}
