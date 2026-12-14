package de.volab.app.privacy

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Addendum 01 §1: nothing leaves the device by default. ML Kit's usage statistics would go out through the
 * datatransport "CCT" backend; the manifest removes it (checked here on the merged manifest via Robolectric).
 */
@RunWith(AndroidJUnit4::class)
class MlKitTelemetryTest {
    @Test
    fun cctUploadBackendIsNotRegistered() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        val meta = context.packageManager.getServiceInfo(name, PackageManager.GET_META_DATA).metaData
        val backends = meta?.keySet().orEmpty().filter { it.startsWith("backend:") }
        assertThat(backends).isEmpty()
    }
}
