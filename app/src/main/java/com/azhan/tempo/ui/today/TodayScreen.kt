package com.azhan.tempo.ui.today

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.KeepScreenOn
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.MediaKeys
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.MicroLabelBig
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.timer.RestTimer
import com.azhan.tempo.timer.RestTimerService
import com.azhan.tempo.timer.Stopwatch
import com.azhan.tempo.ui.FocusMode
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.IconTapNamed
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import com.azhan.tempo.ui.components.TempoChip
import com.azhan.tempo.ui.components.TempoField
import com.azhan.tempo.ui.components.TempoLogoMark
import com.azhan.tempo.ui.components.TextAction
import com.azhan.tempo.ui.components.ZoomableImage
import com.azhan.tempo.ui.focus.FocusContent
import com.azhan.tempo.ui.shouldShowFocus
import kotlinx.coroutines.delay

/** Chip order for the rest presets. Kept deliberately short — six is plenty. */
private val PRESET_SECONDS = listOf(30, 60, 90, 120, 180, 300)

/**
 * Home.
 *
 * When a rest timer is running this screen transforms entirely into [FocusContent] — no
 * bottom nav, no greeting, no cards. The handle (or the system back button) collapses back
 * to home while the countdown keeps running in the service, and the bottom nav comes back
 * with it.
 */
@Composable
fun TodayScreen(
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLog: () -> Unit,
    vm: TodayViewModel = viewModel()
) {
    val context = LocalContext.current

    val settings by vm.settings.collectAsState()
    val setCount by vm.setCount.collectAsState()
    val sessionStartedAt by vm.sessionStartedAt.collectAsState()
    val monthWorkouts by vm.monthWorkouts.collectAsState()
    val restState by vm.restState.collectAsState()

    val collapsed by FocusMode.collapsed.collectAsState()
    val pinned by FocusMode.pinned.collectAsState()
    val mode by FocusMode.mode.collectAsState()

    // Derived from booleans only: the countdown's 10Hz updates never reach this screen.
    val focused by remember {
        derivedStateOf { shouldShowFocus(restState, collapsed, pinned) }
    }

    // Refreshed on resume so the greeting and calendar date stay current overnight.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // A finished rest always surfaces the takeover, because that is where the alarm is
    // silenced. The buzz is never cut behind the user's back.
    LaunchedEffect(Unit) {
        RestTimer.state.collect { FocusMode.sync(it) }
    }

    // The 30-minute idle rule, re-checked every time the app comes back to the foreground.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        nowMs = System.currentTimeMillis()
        vm.checkIdle()
    }

    // Back goes to the dashboard first; only a second back leaves the app.
    BackHandler(enabled = focused) { FocusMode.collapse() }

    KeepScreenOn(settings.keepAwake && (sessionStartedAt > 0L || focused))

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.setScheduleImage(uri) }

    AnimatedContent(
        targetState = focused,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 14 })
                .togetherWith(fadeOut(tween(150)))
        },
        label = "today-focus"
    ) { isFocused ->
        if (isFocused) {
            FocusContent(
                setCount = setCount,
                readySeconds = settings.restSeconds,
                mode = mode,
                onSelectMode = { if (it == FocusMode.STOPWATCH) vm.openStopwatch() else vm.openTimer() },
                onAddTime = { delta -> RestTimerService.addTime(context, delta) },
                onTogglePause = {
                    when {
                        // Nothing running yet: play starts a rest at the last used length.
                        !restState.active -> vm.startRest(settings.restSeconds)
                        restState.paused -> RestTimerService.resume(context)
                        else -> RestTimerService.pause(context)
                    }
                },
                onResetTimer = { RestTimerService.reset(context) },
                onArmDuration = { ms -> vm.armRest((ms / 1000L).toInt()) },
                onLogSet = { vm.logSet() },
                onUndo = { vm.undo() },
                onResetSet = { vm.resetSets() },
                onExit = { FocusMode.collapse() }
            )
        } else {
            HomeContent(
                settings = settings,
                nowMs = nowMs,
                sessionStartedAt = sessionStartedAt,
                monthWorkouts = monthWorkouts,
                onPickImage = { imagePicker.launch(arrayOf("image/*")) },
                onOpenLibrary = onOpenLibrary,
                onOpenSettings = onOpenSettings,
                onOpenLog = onOpenLog,
                onFinish = { vm.finishWorkout() },
                onNewSession = { vm.newSession() },
                onStartRest = { vm.startRest(it) },
                onOpenTimer = { vm.openTimer() },
                onOpenStopwatch = { vm.openStopwatch() }
            )
        }
    }
}

@Composable
private fun HomeContent(
    settings: TempoPrefs,
    nowMs: Long,
    sessionStartedAt: Long,
    monthWorkouts: Int,
    onPickImage: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLog: () -> Unit,
    onFinish: () -> Unit,
    onNewSession: () -> Unit,
    onStartRest: (Int) -> Unit,
    onOpenTimer: () -> Unit,
    onOpenStopwatch: () -> Unit
) {
    val scroll = rememberScrollState()
    val context = LocalContext.current
    var showCustomRest by remember { mutableStateOf(false) }
    var showFullImage by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        // 1. wordmark + sleek emblem + the two tucked-away entry points
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TempoLogoMark()
            Spacer(Modifier.width(10.dp))
            Text(
                text = "TEMPO",
                style = MicroLabelBig.copy(letterSpacing = 4.5.sp),
                color = TempoColors.TextHi
            )
            Spacer(Modifier.weight(1f))
            IconTap(Icons.Default.FitnessCenter, "Exercise library", onOpenLibrary)
            IconTap(Icons.Default.MoreVert, "Settings", onOpenSettings)
        }

        Spacer(Modifier.height(22.dp))

        // 2. greeting
        Text(
            text = Fmt.greeting(Fmt.nowHour()),
            style = TempoTypography.headlineMedium,
            color = TempoColors.TextHi
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = Fmt.fullDate(nowMs),
            style = TempoTypography.bodySmall,
            color = TempoColors.TextLow
        )

        Spacer(Modifier.height(20.dp))

        // 3. the schedule image, up top where it is actually looked at
        ScheduleImageCard(
            uriString = settings.scheduleImageUri,
            onPick = onPickImage,
            onOpenFull = { showFullImage = true }
        )

        Spacer(Modifier.height(18.dp))

        // 4. timer + stopwatch, with a live "running" readout
        TimerCard(
            lastUsedSeconds = settings.restSeconds,
            sessionStartedAt = sessionStartedAt,
            onFinish = onFinish,
            onNewSession = onNewSession,
            onOpenTimer = onOpenTimer,
            onOpenStopwatch = onOpenStopwatch
        )

        Spacer(Modifier.height(18.dp))

        // 5. rest presets — one tap starts a rest and opens the timer
        RestPresetsCard(
            currentSeconds = settings.restSeconds,
            onStartRest = onStartRest,
            onCustom = { showCustomRest = true }
        )

        Spacer(Modifier.height(18.dp))

        // 6. Spotify strip — media keys only, no SDK, no auth
        SpotifyStrip(
            onOpen = { MediaKeys.openSpotify(context) },
            onPrevious = { MediaKeys.previous(context) },
            onPlayPause = { MediaKeys.playPause(context) },
            onNext = { MediaKeys.next(context) }
        )

        Spacer(Modifier.height(18.dp))

        // 7. this month
        TempoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionLabel("This month")
                    Spacer(Modifier.height(10.dp))
                    AnimatedContent(
                        targetState = monthWorkouts,
                        transitionSpec = {
                            (slideInVertically(tween(200)) { it / 3 } + fadeIn(tween(180)))
                                .togetherWith(slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(140)))
                        },
                        label = "month-workouts"
                    ) { count ->
                        Text(
                            text = Fmt.pluralWorkouts(count),
                            style = TempoTypography.headlineMedium,
                            color = TempoColors.TextHi
                        )
                    }
                }
                GhostButton("View log", onOpenLog)
            }
        }

        Spacer(Modifier.height(30.dp))

        // Clear of the gesture bar / Samsung 3-button nav.
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }

    if (showCustomRest) {
        CustomRestDialog(
            onDismiss = { showCustomRest = false },
            onConfirm = { seconds ->
                showCustomRest = false
                onStartRest(seconds)
            }
        )
    }

    val uri = settings.scheduleImageUri
    if (showFullImage && uri != null) {
        FullScreenImage(uriString = uri, onDismiss = { showFullImage = false })
    }
}

/* ------------------------------------------------------------ timer card */

@Composable
private fun TimerCard(
    lastUsedSeconds: Int,
    sessionStartedAt: Long,
    onFinish: () -> Unit,
    onNewSession: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenStopwatch: () -> Unit
) {
    val accent = LocalTempoAccent.current

    TempoCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Rest timer")
            Spacer(Modifier.weight(1f))
            if (sessionStartedAt > 0L) {
                // Still here for the days you remember to press it; the 30-minute idle
                // sweep closes the workout for you otherwise.
                TextAction(text = "Finish workout", onClick = onFinish)
            } else {
                // Finished a workout and want another one? One tap, no menu.
                TextAction(text = "New session", onClick = onNewSession)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Isolated so only this line repaints while the countdown runs.
        LiveTimerStatus(lastUsedSeconds = lastUsedSeconds)

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GhostButton(
                text = "Timer",
                onClick = onOpenTimer,
                modifier = Modifier.weight(1f).height(60.dp),
                contentColor = accent
            )
            GhostButton(
                text = "Stopwatch",
                onClick = onOpenStopwatch,
                modifier = Modifier.weight(1f).height(60.dp)
            )
        }
    }
}

/**
 * The live "playing" readout on the dashboard.
 *
 * It reads the timer and stopwatch state itself, so a 10Hz countdown repaints one small
 * row rather than the whole home screen.
 */
@Composable
private fun LiveTimerStatus(lastUsedSeconds: Int) {
    val accent = LocalTempoAccent.current
    val state by RestTimer.state.collectAsState()
    val stopwatch by Stopwatch.state.collectAsState()

    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(state.active, state.paused, state.finished, stopwatch.running) {
        while (state.running || stopwatch.running) {
            tick = SystemClock.elapsedRealtime()
            delay(100L)
        }
    }

    val elapsed = stopwatch.elapsed(tick)
    val showStopwatch = !state.active && (stopwatch.running || elapsed > 0L)
    val remainingFraction by animateFloatAsState(
        targetValue = if (state.active && state.totalMs > 0L && !state.finished) {
            (state.remainingMs.toFloat() / state.totalMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 110),
        label = "home-timer-rail"
    )

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                state.active -> {
                    PlayingDot(playing = state.running, accent = accent)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = Fmt.countdown(state.remainingMs),
                        style = MicroLabel.copy(fontSize = 15.sp, letterSpacing = 0.5.sp),
                        color = if (state.running) accent else TempoColors.TextHi
                    )
                    Spacer(Modifier.width(9.dp))
                    SectionLabel(
                        text = when {
                            state.finished -> "done \u00b7 tap timer to stop"
                            state.paused -> "paused"
                            else -> "running"
                        },
                        color = if (state.running || state.finished) accent else TempoColors.TextLow
                    )
                }

                showStopwatch -> {
                    PlayingDot(playing = stopwatch.running, accent = accent)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = Fmt.stopwatch(elapsed),
                        style = MicroLabel.copy(fontSize = 15.sp, letterSpacing = 0.5.sp),
                        color = if (stopwatch.running) accent else TempoColors.TextHi
                    )
                    Spacer(Modifier.width(9.dp))
                    SectionLabel(
                        text = if (stopwatch.running) "stopwatch" else "stopwatch paused",
                        color = if (stopwatch.running) accent else TempoColors.TextLow
                    )
                }

                else -> {
                    PlayingDot(playing = false, accent = accent)
                    Spacer(Modifier.width(9.dp))
                    SectionLabel("ready \u00b7 ${Fmt.preset(lastUsedSeconds)}")
                }
            }
        }

        AnimatedVisibility(
            visible = state.active && !state.finished,
            enter = fadeIn(tween(180)) + expandVertically(),
            exit = fadeOut(tween(140)) + shrinkVertically()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TempoColors.Hairline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(remainingFraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun PlayingDot(playing: Boolean, accent: Color) {
    if (playing) {
        val pulse = rememberInfiniteTransition(label = "playing-dot")
        val haloScale by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 2.1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dot-halo-scale"
        )
        val haloAlpha by pulse.animateFloat(
            initialValue = 0.55f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dot-halo-alpha"
        )
        Box(modifier = Modifier.size(12.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .scale(haloScale)
                    .alpha(haloAlpha)
                    .clip(CircleShape)
                    .background(accent)
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    } else {
        Box(modifier = Modifier.size(12.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color.Transparent)
                    .border(1.dp, TempoColors.TextLow, CircleShape)
            )
        }
    }
}

/* -------------------------------------------------------------- rest presets */

@Composable
private fun RestPresetsCard(
    currentSeconds: Int,
    onStartRest: (Int) -> Unit,
    onCustom: () -> Unit
) {
    val isCustom = currentSeconds !in PRESET_SECONDS

    TempoCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Rest")
            Spacer(Modifier.weight(1f))
            if (currentSeconds in PRESET_SECONDS) {
                SectionLabel("Last used \u00b7 ${Fmt.preset(currentSeconds)}")
            }
        }

        Spacer(Modifier.height(14.dp))

        // Three per row so every chip is exactly the same width.
        PRESET_SECONDS.chunked(3).forEachIndexed { index, row ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { seconds ->
                    TempoChip(
                        label = Fmt.preset(seconds),
                        selected = currentSeconds == seconds,
                        onClick = { onStartRest(seconds) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        TempoChip(
            label = "Custom",
            selected = isCustom,
            onClick = onCustom,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun CustomRestDialog(onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val seconds = text.toIntOrNull()
    val accent = LocalTempoAccent.current

    Dialog(onDismissRequest = onDismiss) {
        TempoCard(radius = 24.dp) {
            SectionLabel("Custom rest")
            Spacer(Modifier.height(14.dp))
            TempoField(
                value = text,
                onValueChange = { input -> text = input.filter { it.isDigit() }.take(4) },
                label = "Seconds",
                keyboardType = KeyboardType.Number,
                placeholder = "150"
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton("Cancel", onDismiss, Modifier.weight(1f))
                GhostButton(
                    text = "Start",
                    onClick = { if (seconds != null) onConfirm(seconds) },
                    modifier = Modifier.weight(1f),
                    contentColor = if (seconds != null) accent else TempoColors.TextLow
                )
            }
        }
    }
}

/* ------------------------------------------------------------ schedule image */

@Composable
private fun ScheduleImageCard(
    uriString: String?,
    onPick: () -> Unit,
    onOpenFull: () -> Unit
) {
    TempoCard(contentPadding = PaddingValues(0.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            if (uriString == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = onPick),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = TempoColors.TextLow,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    SectionLabel("Add your workout schedule")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tap to choose an image",
                        style = TempoTypography.bodySmall,
                        color = TempoColors.TextLow
                    )
                }
            } else {
                AsyncImage(
                    model = uriString,
                    contentDescription = "Workout schedule",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = onOpenFull)
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xB807080A))
                        .border(1.dp, TempoColors.Hairline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "TAP TO ZOOM",
                        style = MicroLabel.copy(fontSize = 8.5.sp),
                        color = TempoColors.TextMid
                    )
                }

                // A tiny pencil instead of the slab that used to say CHANGE.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC07080A))
                        .border(1.dp, TempoColors.Hairline, CircleShape)
                        .clickable(onClick = onPick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Change schedule image",
                        tint = TempoColors.TextHi,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenImage(uriString: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF207080A))
        ) {
            ZoomableImage(
                model = uriString,
                contentDescription = "Workout schedule",
                onScaleChanged = { scale = it },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(8.dp)
            )

            // Zooming needs the drag gestures, so this dialog closes with a button.
            IconTap(
                icon = Icons.Default.Close,
                contentDescription = "Close",
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp),
                tint = TempoColors.TextHi
            )

            Text(
                text = if (scale > 1.05f) "Double-tap to fit" else "Pinch or double-tap to zoom",
                style = MicroLabel,
                color = TempoColors.TextLow,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 20.dp)
            )
        }
    }
}

/* ------------------------------------------------------------------- spotify */

@Composable
private fun SpotifyStrip(
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    TempoCard(
        radius = 20.dp,
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = LocalTempoAccent.current,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(9.dp))
                SectionLabel("Now playing")
            }
            IconTapNamed(Icons.Default.SkipPrevious, "Previous track", onPrevious)
            IconTapNamed(Icons.Default.PlayArrow, "Play or pause", onPlayPause)
            IconTapNamed(Icons.Default.SkipNext, "Next track", onNext)
        }
    }
}
