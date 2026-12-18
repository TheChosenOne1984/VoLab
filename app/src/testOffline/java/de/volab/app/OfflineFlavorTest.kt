package de.volab.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Addendum 01 §4: the `offline` flavor has no online AI and no HTTP client. */
@RunWith(AndroidJUnit4::class)
class OfflineFlavorTest {
    @Test
    fun noOnlineAi() {
        assertThat(Features.ONLINE_AI).isFalse()
    }

    @Test
    fun noHttpClientInTheBuild() {
        assertThat(runCatching { Class.forName("okhttp3.OkHttpClient") }.isSuccess).isFalse()
        assertThat(runCatching { Class.forName("de.volab.app.domain.ai.OpenAiCompatibleExtractor") }.isSuccess).isFalse()
    }

    @Test
    fun onlyTheAiAppHandoffIsOffered() = runBlocking {
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext<android.content.Context>())
        settings.setAiProfile(AiProfile.OPENROUTER)
        assertThat(settings.current().aiProfile).isEqualTo(AiProfile.APP)
    }

    private fun permissions(): List<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions.orEmpty().toList()
    }

    /**
     * Robolectric reads the merged manifest. With the duel (default), INTERNET is there for local sockets only;
     * built with -Pvolab.offlineDuel=false, no library may bring INTERNET back.
     */
    @Test
    fun mergedManifestHasNetworkOnlyForTheDuel() {
        assertThat(permissions()).contains(android.Manifest.permission.CAMERA)
        if (Features.DUEL) {
            assertThat(permissions()).contains(android.Manifest.permission.INTERNET)
            assertThat(permissions()).contains("android.permission.ACCESS_LOCAL_NETWORK")
        } else {
            assertThat(permissions()).doesNotContain(android.Manifest.permission.INTERNET)
            assertThat(permissions()).doesNotContain("android.permission.ACCESS_LOCAL_NETWORK")
        }
    }
}
