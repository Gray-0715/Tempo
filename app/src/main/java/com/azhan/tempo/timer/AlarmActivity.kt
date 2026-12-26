package com.azhan.tempo.timer

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.azhan.tempo.TempoApp
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.core.KeepScreenOn
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.LocalTempoOnAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.MicroLabelBig
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTheme
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.TempoPrefs

/**
 * Full-screen takeover shown by the alarm notification's full-screen intent.
 *
 * On Android 14+ this requires the USE_FULL_SCREEN_INTENT permission, which is not
 * auto-granted for apps targeting 34+. Settings surfaces a deep link when it is missing.
 */
class AlarmActivity : ComponentActivity() {

    private var createdAtElapsed = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createdAtElapsed = SystemClock.elapsedRealtime()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        setContent {
            val context = LocalContext.current
            val prefs = remember(context) {
                (context.applicationContext as TempoApp).container.prefs
            }
            val settings by prefs.flow.collectAsState(initial = TempoPrefs())
            val restState by RestTimer.state.collectAsState()

            // Auto-close if the alarm was silenced from the notification shade or watch.
            LaunchedEffect(restState.finished) {
                if (!restState.finished && SystemClock.elapsedRealtime() - createdAtElapsed > 400L) {
                    finishAndRemoveTask()
                }
            }

            TempoTheme(dynamicAccent = settings.dynamicAccent) {
                AlarmTakeover(
                    onDismiss = {
                        Haptics.heavy()
                        RestTimerService.silence(this@AlarmActivity)
                        finishAndRemoveTask()
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Guard against Android's lock-screen wake transition briefly pausing the Activity
        // immediately after onCreate; only silence when the user genuinely leaves after it
        // has settled on screen.
        val settled = SystemClock.elapsedRealtime() - createdAtElapsed > 1_500L
        if (settled && !isChangingConfigurations) {
            RestTimerService.silence(this)
        }
    }
}

@Composable
private fun AlarmTakeover(onDismiss: () -> Unit) {
    KeepScreenOn(true)

    val accent = LocalTempoAccent.current
    val onAccent = LocalTempoOnAccent.current

    val infinite = rememberInfiniteTransition(label = "alarm-pulse")
    val buttonBreath by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alarm-scale"
    )
    val ripple1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alarm-ring-1"
    )
    val ripple2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, delayMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alarm-ring-2"
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "stop-press"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Ink)
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        // Subtle expanding cadence rings behind the headline.
        Canvas(
            modifier = Modifier
                .size(280.dp)
                .align(Alignment.Center)
        ) {
            val maxR = size.minDimension / 2f
            listOf(ripple1, ripple2).forEach { p ->
                val r = maxR * (0.28f + 0.72f * p)
                val alpha = (1f - p) * 0.22f
                drawCircle(
                    color = accent.copy(alpha = alpha),
                    radius = r,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "REST COMPLETE",
                style = MicroLabel,
                color = accent
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Back to it.",
                style = TempoTypography.displayLarge,
                color = TempoColors.TextHi,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(56.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .scale(buttonBreath * pressScale)
                    .clip(RoundedCornerShape(20.dp))
                    .background(accent)
                    .clickable(interactionSource = interaction, indication = null, onClick = onDismiss)
                    .padding(vertical = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "STOP",
                    style = MicroLabelBig,
                    color = onAccent
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "Tap STOP to silence the alarm and go back to the timer.",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow,
                textAlign = TextAlign.Center
            )
        }
    }
}
