package com.azhan.tempo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.azhan.tempo.core.TempoTheme
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.timer.RestTimerService
import com.azhan.tempo.ui.FocusMode
import com.azhan.tempo.ui.nav.TempoNav

/**
 * The only Activity in the app.
 *
 * Edge-to-edge is enabled unconditionally and every screen handles its own insets, so
 * nothing ever renders under the notification panel or the gesture bar.
 *
 * The system bars are pinned to the *dark* style (light icons) regardless of whether the
 * phone itself is in light mode. Without that, a Samsung phone in light mode drew dark
 * status-bar icons and a light navigation bar over Tempo's near-black surfaces — the app
 * "blended into" the notification panel and the nav bar.
 */
class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // No translucent scrim over the navigation bar — it reads as a grey band across
            // the bottom of an AMOLED-black screen on Samsung devices.
            window.isNavigationBarContrastEnforced = false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val context = LocalContext.current
            val prefs = remember(context) {
                (context.applicationContext as TempoApp).container.prefs
            }
            val settings by prefs.flow.collectAsState(initial = TempoPrefs())

            TempoTheme(dynamicAccent = settings.dynamicAccent) {
                TempoNav()
            }
        }
    }

    /** The rest notifications carry [RestTimerService.EXTRA_OPEN_FOCUS]. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(RestTimerService.EXTRA_OPEN_FOCUS, false)) {
            FocusMode.requestOpen()
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the file picker or the home screen leaves the user exactly where
        // they were.
    }

    override fun onStop() {
        super.onStop()
        // Note: the timer takeover is deliberately NOT collapsed here. Leaving the app and
        // coming back has to land where the user left off.
    }
}
