package com.azhan.tempo.ui.focus

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.KeepScreenOn
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.timer.RestTimer
import com.azhan.tempo.timer.Stopwatch
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.IconRoundButton
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.SegmentedTextToggle
import com.azhan.tempo.ui.components.TempoCard
import com.azhan.tempo.ui.game.SynapseGame
import kotlinx.coroutines.delay

private const val MODE_TIMER = 0
private const val MODE_STOPWATCH = 1

/** Dial geometry. One size for both modes so switching never jiggles the layout. */
private val DIAL_SIZE = 246.dp
private val TICK_COUNT = 60
private val WHEEL_ITEM_HEIGHT = 42.dp

/** The countdown numeral, sitting inside the ring. */
private val DialNumeral = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Light,
    fontSize = 50.sp,
    letterSpacing = (-2.2).sp,
    fontFeatureSettings = "tnum"
)

/** The stopwatch reads smaller — it is a reading, not the main event. */
private val StopwatchNumeral = DialNumeral.copy(fontSize = 40.sp, letterSpacing = (-1.6).sp)

/** Calmer than the standard label: the toggle was shouting. */
private val ToggleLabel = MicroLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp)

/**
 * The timer takeover: one dial, one play button, nothing else competing for attention.
 *
 * The countdown dial has no hand — the ring itself breathes and empties, which is far
 * easier on the eye. Tap the time while the clock is not running to load a different
 * duration; it waits there until play is pressed.
 */
@Composable
fun FocusContent(
    setCount: Int,
    readySeconds: Int,
    mode: Int,
    onSelectMode: (Int) -> Unit,
    onAddTime: (Long) -> Unit,
    onTogglePause: () -> Unit,
    onResetTimer: () -> Unit,
    onArmDuration: (Long) -> Unit,
    onLogSet: () -> Unit,
    onUndo: () -> Unit,
    onResetSet: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by RestTimer.state.collectAsState()
    val stopwatch by Stopwatch.state.collectAsState()

    val accent = LocalTempoAccent.current

    KeepScreenOn(true)

    // The arena takes the whole screen while it is open. The rest countdown keeps running in
    // its service underneath, and closing a round hands the takeover back untouched. The round's
    // numbers stay inside the arena, where they have a whole screen to themselves — a toast about
    // them up here was redundant and ugly.
    var playing by rememberSaveable { mutableStateOf(false) }
    if (playing) {
        SynapseGame(onExit = { playing = false })
        return
    }

    val finished = state.finished
    val running = state.running

    var editingTime by remember { mutableStateOf(false) }

    /** The clock is editable whenever it is not actually counting down. */
    val canEditTime = mode == MODE_TIMER && !running && !finished

    Box(modifier.fillMaxSize().background(TempoColors.Ink)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The handle drops back to the dashboard — tap or swipe down. The countdown keeps running.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clickable(onClick = onExit)
                    .pointerInput(Unit) {
                        var drag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { drag = 0f },
                            onVerticalDrag = { _, delta ->
                                drag += delta
                                if (drag > 28.dp.toPx()) {
                                    drag = -10_000f
                                    onExit()
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(TempoColors.Hairline)
                )
            }

            SegmentedTextToggle(
                options = listOf("Timer", "Stopwatch"),
                selectedIndex = if (mode == MODE_STOPWATCH) 1 else 0,
                onSelect = { onSelectMode(if (it == 1) MODE_STOPWATCH else MODE_TIMER) },
                labelStyle = ToggleLabel
            )

            Spacer(Modifier.weight(1f))

            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.96f, animationSpec = tween(200)))
                        .togetherWith(fadeOut(tween(130)) + scaleOut(targetScale = 0.96f, animationSpec = tween(130)))
                },
                label = "focus-dial-mode"
            ) { currentMode ->
                if (currentMode == MODE_TIMER) {
                    TimerDial(
                        active = state.active,
                        remainingMs = state.remainingMs,
                        totalMs = state.totalMs,
                        readySeconds = readySeconds,
                        finished = finished,
                        accent = accent,
                        timeEnabled = canEditTime,
                        onClickTime = { editingTime = true }
                    )
                } else {
                    StopwatchDial(stopwatch = stopwatch, accent = accent)
                }
            }

            Spacer(Modifier.weight(1f))

            val finishedPulse = if (finished) {
                val infinite = rememberInfiniteTransition(label = "stop-btn-pulse")
                infinite.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.07f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(720, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "stop-scale"
                ).value
            } else {
                1f
            }

            // Reset and play: identical circles, sitting well clear of the toggle above.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconRoundButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = if (mode == MODE_STOPWATCH) {
                        "Reset stopwatch"
                    } else {
                        "Reset timer"
                    },
                    onClick = {
                        if (mode == MODE_STOPWATCH) Stopwatch.reset() else onResetTimer()
                    },
                    size = 62.dp,
                    iconSize = 26.dp
                )

                // Primary. When the rest is over this loads the next rest and kills the
                // alarm — it must never throw the user out of the timer.
                IconRoundButton(
                    icon = if (running || stopwatch.running || finished) {
                        Icons.Default.Pause
                    } else {
                        Icons.Default.PlayArrow
                    },
                    contentDescription = when {
                        finished -> "Stop alarm"
                        mode == MODE_STOPWATCH && stopwatch.running -> "Pause stopwatch"
                        mode == MODE_STOPWATCH -> "Start stopwatch"
                        running -> "Pause timer"
                        else -> "Start timer"
                    },
                    onClick = {
                        when {
                            mode == MODE_STOPWATCH -> Stopwatch.toggle()
                            // Silences the buzz, stays on this screen, clock ready to play.
                            finished -> onResetTimer()
                            else -> onTogglePause()
                        }
                    },
                    modifier = Modifier.scale(finishedPulse),
                    size = 62.dp,
                    iconSize = 26.dp,
                    filled = true
                )
            }

            // One nudge is enough — glides smoothly into view while resting.
            AnimatedVisibility(
                visible = mode == MODE_TIMER && state.active && !finished,
                enter = fadeIn(tween(180)) + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut(tween(140)) + shrinkVertically(shrinkTowards = Alignment.Top)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(14.dp))
                    GhostButton(
                        text = "+30s",
                        onClick = { onAddTime(30_000L) },
                        modifier = Modifier.width(150.dp).height(44.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            SetStrip(setCount = setCount, onReset = onResetSet)

            Spacer(Modifier.height(8.dp))

            // Small and equal: these are corrections, not the main event.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton(
                    text = "\u22121 set",
                    onClick = onUndo,
                    modifier = Modifier.weight(1f).height(52.dp)
                )
                GhostButton(
                    text = "+1 set",
                    onClick = onLogSet,
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentColor = accent
                )
            }

            Spacer(Modifier.height(10.dp))

            // The reflex trainer: a Go/No-Go visual search against the clock. Tapping it takes
            // over the screen for one round and returns here when the round ends.
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable { playing = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SportsEsports,
                    contentDescription = "Synapse mini-game",
                    tint = TempoColors.TextHi,
                    modifier = Modifier.size(22.dp).alpha(0.55f)
                )
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (editingTime) {
        CustomTimeDialog(
            initialMs = if (state.totalMs > 0L) state.totalMs else readySeconds * 1000L,
            onDismiss = { editingTime = false },
            onConfirm = { ms ->
                editingTime = false
                onArmDuration(ms)
            }
        )
    }
}

/* ------------------------------------------------------------------- the dial */

@Composable
private fun TimerDial(
    active: Boolean,
    remainingMs: Long,
    totalMs: Long,
    readySeconds: Int,
    finished: Boolean,
    accent: Color,
    timeEnabled: Boolean,
    onClickTime: () -> Unit
) {
    // When idle before first play, display the ready preset duration instead of a dead 00:00.
    val displayMs = if (active || finished) remainingMs else readySeconds * 1000L
    val totalSeconds = if (active && totalMs > 0L) (totalMs / 1000L).toInt() else readySeconds

    val rawProgress = when {
        finished -> 0f
        !active -> 1f
        totalMs <= 0L -> 0f
        else -> (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }

    // Smoothly interpolate between 100ms service ticks so the countdown arc glides at 120Hz.
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 110, easing = LinearEasing),
        label = "timer-arc-progress"
    )

    val ringPulseAlpha = if (finished) {
        val pulse = rememberInfiniteTransition(label = "dial-finished")
        pulse.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(750, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dial-finished-alpha"
        ).value
    } else {
        0f
    }

    Dial(
        progress = smoothProgress,
        accent = if (!active && !finished) accent.copy(alpha = 0.42f) else accent,
        label = when {
            finished -> "DONE"
            !active -> "READY \u00b7 ${Fmt.preset(readySeconds)}"
            totalSeconds > 0 -> Fmt.preset(totalSeconds)
            else -> null
        },
        handAlpha = null,
        showTipGlow = active && !finished && smoothProgress > 0.01f,
        finishedGlowAlpha = ringPulseAlpha
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = Fmt.countdown(displayMs),
                style = DialNumeral,
                color = if (finished) accent else TempoColors.TextHi,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = timeEnabled, onClick = onClickTime)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
            if (timeEnabled) {
                Text(
                    text = "TAP TO EDIT",
                    style = MicroLabel.copy(fontSize = 8.sp, letterSpacing = 1.4.sp),
                    color = TempoColors.TextLow
                )
            }
        }
    }
}

/**
 * The stopwatch keeps a clock face — a thin, half-transparent hand sweeping once a minute —
 * but the numerals step back so the hand never fights with them.
 */
@Composable
private fun StopwatchDial(stopwatch: Stopwatch.State, accent: Color) {
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(stopwatch.running) {
        while (stopwatch.running) {
            tick = SystemClock.elapsedRealtime()
            delay(50L)
        }
    }

    val elapsed = stopwatch.elapsed(tick)
    val sweep = (elapsed % 60_000L).toFloat() / 60_000f

    Dial(
        progress = sweep,
        accent = accent,
        label = null,
        handAlpha = 0.38f
    ) {
        Text(
            text = Fmt.stopwatch(elapsed),
            style = StopwatchNumeral,
            color = TempoColors.TextHi,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

/**
 * An instrument face: sixty ticks and one flat, crisp ring, with an optional hairline hand.
 *
 * No halo, no blur, no drop shadow — the ring is a single 3dp accent arc on a hairline
 * track, which is all a countdown needs to be readable.
 */
@Composable
private fun Dial(
    progress: Float,
    accent: Color,
    label: String?,
    handAlpha: Float?,
    showTipGlow: Boolean = false,
    finishedGlowAlpha: Float = 0f,
    size: Dp = DIAL_SIZE,
    content: @Composable () -> Unit
) {
    val fraction = progress.coerceIn(0f, 1f)

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val centre = Offset(this.size.width / 2f, this.size.height / 2f)

            val majorTick = 13.dp.toPx()
            val minorTick = 8.dp.toPx()
            val tickStroke = 1.4.dp.toPx()
            val thinStroke = 1.dp.toPx()

            // 1. the tick ring
            val activeTicks = (fraction * TICK_COUNT).toInt()
            for (i in 0 until TICK_COUNT) {
                val isMajor = i % 5 == 0
                val angle = Math.toRadians((i * 6.0) - 90.0)
                val cos = kotlin.math.cos(angle).toFloat()
                val sin = kotlin.math.sin(angle).toFloat()
                val outer = radius - 1.dp.toPx()
                val inner = outer - (if (isMajor) majorTick else minorTick)
                val lit = showTipGlow && i < activeTicks && isMajor

                drawLine(
                    color = when {
                        lit -> accent.copy(alpha = 0.55f)
                        isMajor -> TempoColors.TextLow
                        else -> TempoColors.Hairline
                    },
                    start = Offset(centre.x + cos * inner, centre.y + sin * inner),
                    end = Offset(centre.x + cos * outer, centre.y + sin * outer),
                    strokeWidth = if (isMajor) tickStroke else thinStroke,
                    cap = StrokeCap.Round
                )
            }

            // 2. the ring: a hairline track and one crisp accent arc on top
            val arcRadius = radius - 24.dp.toPx()
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val arcTopLeft = Offset(centre.x - arcRadius, centre.y - arcRadius)

            drawArc(
                color = if (finishedGlowAlpha > 0f) accent.copy(alpha = finishedGlowAlpha * 0.5f) else TempoColors.Hairline,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = if (finishedGlowAlpha > 0f) 3.5.dp.toPx() else 3.dp.toPx())
            )

            if (fraction > 0f) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Restrained glowing leading tip dot while actively counting down.
                if (showTipGlow) {
                    val tipRad = Math.toRadians((360.0 * fraction) - 90.0)
                    val tip = Offset(
                        centre.x + kotlin.math.cos(tipRad).toFloat() * arcRadius,
                        centre.y + kotlin.math.sin(tipRad).toFloat() * arcRadius
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.45f), Color.Transparent),
                            center = tip,
                            radius = 12.dp.toPx()
                        ),
                        radius = 12.dp.toPx(),
                        center = tip
                    )
                    drawCircle(
                        color = accent,
                        radius = 3.4.dp.toPx(),
                        center = tip
                    )
                }
            }

            // 3. the optional hairline hand — thin and half there, never a solid bar over
            //    the numerals.
            if (handAlpha != null) {
                val handAngle = Math.toRadians((360.0 * fraction) - 90.0)
                val handCos = kotlin.math.cos(handAngle).toFloat()
                val handSin = kotlin.math.sin(handAngle).toFloat()
                val handLength = radius - 34.dp.toPx()

                drawLine(
                    color = accent.copy(alpha = handAlpha),
                    start = Offset(
                        centre.x + handCos * 6.dp.toPx(),
                        centre.y + handSin * 6.dp.toPx()
                    ),
                    end = Offset(
                        centre.x + handCos * handLength,
                        centre.y + handSin * handLength
                    ),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(color = accent.copy(alpha = handAlpha), radius = 3.dp.toPx(), center = centre)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (label != null) {
                Text(
                    text = label.uppercase(),
                    style = MicroLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                    color = TempoColors.TextLow
                )
                Spacer(Modifier.height(2.dp))
            }
            // Numeral last, so nothing is ever drawn over it.
            content()
        }
    }
}

/* ------------------------------------------------------------------ the strip */

@Composable
private fun SetStrip(setCount: Int, onReset: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TempoColors.Card)
            .border(1.dp, TempoColors.Hairline, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionLabel("Sets done")
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = setCount,
            transitionSpec = {
                val up = targetState >= initialState
                (slideInVertically(tween(180)) { if (up) it / 2 else -it / 2 } + fadeIn(tween(160)))
                    .togetherWith(slideOutVertically(tween(140)) { if (up) -it / 2 else it / 2 } + fadeOut(tween(120)))
            },
            label = "set-count-roll"
        ) { count ->
            Text(
                text = count.toString().padStart(2, '0'),
                style = MicroLabel.copy(fontSize = MicroLabel.fontSize * 1.5f),
                color = TempoColors.TextHi
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onReset)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "RESET", style = MicroLabel, color = TempoColors.TextMid)
        }
    }
}

/* -------------------------------------------------------------- custom time */

/**
 * The custom-time picker: two snapping wheels, one for minutes and one for seconds.
 * Typing a duration on a phone keyboard was the worst part of the old dialog.
 */
@Composable
private fun CustomTimeDialog(
    initialMs: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val accent = LocalTempoAccent.current

    val startSeconds = ((initialMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        .coerceIn(5, 60 * 60)

    var minutes by remember { mutableIntStateOf(startSeconds / 60) }
    var seconds by remember { mutableIntStateOf(startSeconds % 60) }

    val totalSeconds = (minutes * 60 + seconds).coerceAtLeast(5)

    Dialog(onDismissRequest = onDismiss) {
        TempoCard(radius = 24.dp) {
            SectionLabel("Set the rest")

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = Fmt.countdown(totalSeconds * 1000L),
                    style = TempoTypography.displayLarge.copy(fontFeatureSettings = "tnum"),
                    color = accent
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NumberWheel(
                    value = minutes,
                    range = 0..60,
                    label = "Minutes",
                    onValueChange = { minutes = it },
                    modifier = Modifier.weight(1f)
                )
                NumberWheel(
                    value = seconds,
                    range = 0..59,
                    label = "Seconds",
                    onValueChange = { seconds = it },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton("Cancel", onDismiss, Modifier.weight(1f).height(52.dp))
                GhostButton(
                    text = "Set",
                    onClick = { onConfirm(totalSeconds * 1000L) },
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentColor = accent
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumberWheel(
    value: Int,
    range: IntRange,
    label: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val values = remember(range) { range.toList() }
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = values.indexOf(value).coerceAtLeast(0)
    )

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        SectionLabel(label)
        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(WHEEL_ITEM_HEIGHT * 3)
                .clip(RoundedCornerShape(14.dp))
                .background(TempoColors.CardHi)
                .border(1.dp, TempoColors.Hairline, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            // The band that marks the chosen number.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ITEM_HEIGHT)
                    .background(TempoColors.Card)
            )

            val selectedIndex by remember { derivedStateOf { state.firstVisibleItemIndex } }

            LazyColumn(
                state = state,
                flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
                contentPadding = PaddingValues(vertical = WHEEL_ITEM_HEIGHT),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(values.size) { index ->
                    val selected = index == selectedIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(WHEEL_ITEM_HEIGHT),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = values[index].toString().padStart(2, '0'),
                            style = TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Light,
                                fontSize = if (selected) 26.sp else 20.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (selected) TempoColors.TextHi else TempoColors.TextLow
                        )
                    }
                }
            }
        }

        LaunchedEffect(state) {
            snapshotFlow { state.firstVisibleItemIndex }
                .collect { index ->
                    values.getOrNull(index)?.let(onValueChange)
                }
        }
    }
}
