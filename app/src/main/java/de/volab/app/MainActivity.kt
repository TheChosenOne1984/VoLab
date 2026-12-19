package de.volab.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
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
                // Edge-to-edge: Android no longer shrinks the window for the keyboard (adjustResize has no effect),
                // so every screen gets the keyboard's height as bottom padding here. Scrollable screens then scroll
                // the focused field into view; the navigation-bar inset inside is not added twice.
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
                    VoLabNavHost()
                }
            }
        }
    }
}
