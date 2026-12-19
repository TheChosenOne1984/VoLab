package de.volab.app.ui

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import de.volab.app.domain.ai.SuggestRequest
import de.volab.app.ui.importflow.SuggestReport
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "de")
class SuggestReportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `mail holds the words, the request and the AI - nothing else`() {
        val mail = SuggestReport.mail(context, listOf("Kuh" to "cow"), SuggestRequest("de", "en", 5, 30, "Bauernhof"), "OpenRouter, x/y")
        assertThat(mail.subject).isEqualTo("VoLab: unpassende KI-Vorschläge")
        assertThat(mail.body).contains("- Kuh – cow")
        assertThat(mail.body).contains("Klasse: 5")
        assertThat(mail.body).contains("Thema: Bauernhof")
        assertThat(mail.body).contains("KI: OpenRouter, x/y")
        assertThat(mail.body).contains("Deutsch → Englisch")
    }

    @Test
    fun `no topic is named as such`() {
        val mail = SuggestReport.mail(context, listOf("a" to "b"), SuggestRequest("de", "en", 1, 20, ""), "x")
        assertThat(mail.body).contains("Thema: kein Thema")
    }

    @Test
    fun `intent is a mailto with subject and text`() {
        val intent = SuggestReport.intent(SuggestReport.Mail("kontakt@example.org", "S", "B"))
        assertThat(intent.action).isEqualTo(Intent.ACTION_SENDTO)
        assertThat(intent.data.toString()).isEqualTo("mailto:kontakt@example.org")
        assertThat(intent.getStringArrayExtra(Intent.EXTRA_EMAIL)).asList().containsExactly("kontakt@example.org")
        assertThat(intent.getStringExtra(Intent.EXTRA_SUBJECT)).isEqualTo("S")
        assertThat(intent.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo("B")
    }

    @Test
    fun `without an address the user picks the recipient`() {
        val intent = SuggestReport.intent(SuggestReport.Mail("", "S", "B"))
        assertThat(intent.data.toString()).isEqualTo("mailto:")
        assertThat(intent.getStringArrayExtra(Intent.EXTRA_EMAIL)).isEmpty()
    }
}
