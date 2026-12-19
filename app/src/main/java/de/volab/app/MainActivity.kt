package de.volab.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint
import de.volab.app.ui.common.AppLanguage
import de.volab.app.ui.nav.VoLabNavHost
import de.volab.app.ui.theme.VoLabTheme

/**
 * Single activity. A FragmentActivity is required by BiometricPrompt; AppCompatActivity (one) also applies the
 * app language chosen in the settings on Android versions before 13.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppLanguage.update(resources)
        setContent {
            VoLabTheme {
                VoLabNavHost()
            }
        }
    }
}
