package de.volab.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint
import de.volab.app.ui.nav.VoLabNavHost
import de.volab.app.ui.theme.VoLabTheme

/** Single activity. FragmentActivity is required by BiometricPrompt. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            VoLabTheme {
                VoLabNavHost()
            }
        }
    }
}
