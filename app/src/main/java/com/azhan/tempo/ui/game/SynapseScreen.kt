package com.azhan.tempo.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.azhan.tempo.TempoApp
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.game.Arena
import com.azhan.tempo.game.DEFAULT_SESSION_MS
import com.azhan.tempo.game.Effect
import com.azhan.tempo.game.EndReason
import com.azhan.tempo.game.Judgement
import com.azhan.tempo.game.RULE_SHIFT_MS
import com.azhan.tempo.game.Rule
import com.azhan.tempo.game.ShapeKind
import com.azhan.tempo.game.SynapseFrame
import com.azhan.tempo.game.SynapsePhase
import com.azhan.tempo.game.SynapseResult
import com.azhan.tempo.game.SynapseViewModel
import com.azhan.tempo.game.Target
import com.azhan.tempo.timer.RestTimer
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive

/**
 * Synapse — the arena.
 *
 * ============================================================================================
 *  THE RENDERING CONTRACT (do not break this while editing)
 * ============================================================================================
 *
 * The whole screen is one `Canvas` plus a `Box` overlay, and the split between them is the
 * performance design, not an aesthetic choice:
 *
 *  - **The Canvas reads the hot frame INSIDE its draw scope.** `frameState.value` is read in
 *    the `onDraw` lambda, so the snapshot read is registered by the draw phase's observer. A
 *    new frame therefore invalidates the DRAW ONLY — composition and layout are skipped
 *    entirely. Moving that one read up into the composable body would make the game run the
 *    full Compose pipeline at VSYNC, which is the exact failure this architecture exists to
 *    avoid.
 *
 *  - **The overlay reads warm state only.** Score, streak, the rule label and the clock are
 *    published by the ViewModel into [SynapseHud], which is written *only when one of those
 *    values actually changes* — a handful of times a second, never per frame.
 *
 *  - **The Canvas draws geometry, never text.** No `TextMeasurer`, no font layout, no
 *    allocation in the frame path: the shapes reuse one `Path`, and feedback is concentric
 *    geometry rather than a "+12". Anything the player needs to read lives in the overlay.
 */

/** A round shorter than this is not a round. Only bites when the rest is nearly over. */
private const val MIN_ROUND_MS = 15_000L

/** How far the round's own clock runs past the rest, so the REST is what ends the round. */
private const val END_GRACE_MS = 2_000L

/** Purely visual pop-in span for freshly spawned targets (hit maths stays untouched). */
private const val SPAWN_POP_NANOS = 110_000_000L

@Composable
fun SynapseGame(
    onExit: (SynapseResult?) -> Unit,
    modifier: Modifier = Modifier,
    sessionMs: Long = DEFAULT_SESSION_MS
) {
    val context = LocalContext.current
    val prefs = remember(context) { (context.applicationContext as TempoApp).container.prefs }
    val settings by prefs.flow.collectAsState(initial = TempoPrefs())

    val vm: SynapseViewModel = viewModel()
    val phase = vm.phase

    // Remember whether this round beat the user's prior personal best.
    var previousBest by remember { mutableIntStateOf(0) }
    var isNewBest by remember { mutableStateOf(false) }

    // The arena is measured in raw pixels, once, and handed to the ViewModel on start. Every
    // target position is then a pixel pair the renderer can use without a density lookup.
    var arenaPx by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val arena = remember(arenaPx, density) {
        Arena(
            widthPx = arenaPx.width.toFloat(),
            heightPx = arenaPx.height.toFloat(),
            density = density.density
        )
    }

    // ------------------------------------------------- STEP 5: THE REST-TIMER CONTRACT
    val restFinished = remember { RestTimer.state.map { it.finished }.distinctUntilChanged() }
    LaunchedEffect(Unit) { vm.observeRest(restFinished) }

    // The forced stop has to be FELT, not just seen: the frame freezes, the phone buzzes its
    // heaviest pattern (when timer vibration is enabled), and the only way out is back to work.
    val alert = rememberSynapseAlert()
    val restOver = phase == SynapsePhase.Results && vm.result?.endedBy == EndReason.RestOver
    LaunchedEffect(restOver) { if (restOver) alert() }

    // Persist personal bests whenever a round finishes cleanly.
    val currentResult = vm.result
    LaunchedEffect(phase, currentResult) {
        if (phase == SynapsePhase.Results && currentResult != null) {
            isNewBest = currentResult.score > previousBest && currentResult.score > 0
            prefs.recordSynapseResult(
                score = currentResult.score,
                meanReactionMs = if (currentResult.hits > 0) currentResult.meanReactionTimeMs else 0L
            )
        }
    }

    /** Launch a round bounded cleanly by any active rest countdown. */
    val launchRound: () -> Unit = {
        previousBest = settings.synapseBestScore
        isNewBest = false
        val rest = RestTimer.current
        val budget = if (rest.running && rest.remainingMs <= sessionMs) {
            rest.remainingMs.coerceAtLeast(MIN_ROUND_MS) + END_GRACE_MS
        } else {
            sessionMs
        }
        vm.start(arena, budget)
    }

    /** Hand the summary back, forget the round. The one exit from the game. */
    val leave: () -> Unit = {
        val finished = vm.result
        vm.reset()
        onExit(finished)
    }

    BackHandler {
        when (phase) {
            // Backing out mid-round ends the session properly rather than losing it.
            SynapsePhase.Running -> vm.finish(EndReason.Quit)
            else -> leave()
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(TempoColors.Ink)
            .windowInsetsPadding(WindowInsets.systemBars)
            .onSizeChanged { arenaPx = it }
    ) {
        when (phase) {
            SynapsePhase.Ready -> StartPanel(
                accent = LocalTempoAccent.current,
                seconds = (sessionMs / 1000L).toInt(),
                bestScore = settings.synapseBestScore,
                bestReactionMs = settings.synapseBestReactionMs,
                onBack = leave,
                onStart = launchRound
            )

            // Note what this composable does NOT read: the HUD. Only `phase` is read here, so
            // a score change cannot drag the arena through composition.
            SynapsePhase.Running -> ArenaStage(vm)

            SynapsePhase.Results -> vm.result?.let { finished ->
                ResultOverlay(
                    result = finished,
                    isNewBest = isNewBest,
                    accent = LocalTempoAccent.current,
                    onPlayAgain = launchRound,
                    onResume = leave
                )
            }
        }
    }
}

/* ------------------------------------------------------------------------------- the arena */

@Composable
private fun ArenaStage(vm: SynapseViewModel) {
    // NOTE: deliberately NOT calling KeepScreenOn here. The parent focus screen owns it.
    val accent = LocalTempoAccent.current

    LaunchedEffect(Unit) {
        while (isActive) {
            withFrameNanos { frameTimeNanos -> vm.onFrame(frameTimeNanos) }
        }
    }

    val alert = TempoColors.Danger
    val haptics = rememberSynapseHaptics()

    // The canvas's state handle. NOT the value — that is read inside the draw scope.
    val frameState = vm.frame

    // One reusable path, so the triangle branch allocates nothing at 120Hz.
    val scratch = remember { Path() }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val outcome = vm.onTap(
                                xPx = down.position.x,
                                yPx = down.position.y,
                                eventTimeNanos = down.uptimeMillis * 1_000_000L
                            )
                            if (outcome != null) haptics(outcome.judgement)
                            down.consume()
                        }
                    }
                }
        ) {
            // =============================== THE HOT READ ===============================
            // Reading the snapshot state HERE, inside DrawScope, invalidates DRAW ONLY —
            // composition and layout are skipped entirely at 120Hz.
            val frame = frameState.value
            drawArena(frame, accent, alert, scratch)
        }

        HudBar(vm, accent)
        BannerOverlay(vm, accent)
        OmissionFeedback(vm, haptics)
    }
}

@Composable
private fun OmissionFeedback(vm: SynapseViewModel, play: (Judgement) -> Unit) {
    val omissions = vm.hud.omissions
    LaunchedEffect(omissions) {
        if (omissions > 0) play(Judgement.Omission)
    }
}

private fun DrawScope.drawArena(
    f: SynapseFrame,
    accent: Color,
    alert: Color,
    scratch: Path
) {
    val now = f.clockNanos

    for (target in f.targets) drawTarget(target, now, scratch)
    for (effect in f.effects) drawEffect(effect, now, accent, alert)
    drawSessionBar(f, accent)
    if (f.bannerUp) drawBannerScrim(f, now)
}

/**
 * One shape, rendered with a crisp 110ms ease-out pop-in and a subtle outer urgency ring
 * during the final 30% of its life — all zero-allocation at 120Hz.
 */
private fun DrawScope.drawTarget(t: Target, now: Long, scratch: Path) {
    val ageNanos = (now - t.spawnNanos).coerceAtLeast(0L)
    val popT = (ageNanos.toFloat() / SPAWN_POP_NANOS.toFloat()).coerceIn(0f, 1f)
    val inv = 1f - popT
    val popEase = 1f - inv * inv * inv
    val popScale = 0.72f + 0.28f * popEase

    val radius = t.visualRadiusAt(now) * popScale
    val alpha = t.alphaAt(now) * (0.35f + 0.65f * popEase)
    val baseColour = Color(t.stimulus.colour.argb)
    val colour = baseColour.copy(alpha = alpha)
    val style = if (t.stimulus.hollow) {
        Stroke(width = (3.2f.dp.toPx()).coerceAtLeast(radius * 0.28f))
    } else {
        Fill
    }
    val centre = Offset(t.xPx, t.yPx)

    // Subtle urgency countdown arc during the final 30% of the target's life.
    val progress = t.progressAt(now)
    if (progress > Target.FADE_FROM) {
        val remainFrac = (1f - progress) / (1f - Target.FADE_FROM)
        val ringR = radius + 6.dp.toPx()
        drawArc(
            color = baseColour.copy(alpha = 0.28f * remainFrac),
            startAngle = -90f,
            sweepAngle = 360f * remainFrac,
            useCenter = false,
            topLeft = Offset(t.xPx - ringR, t.yPx - ringR),
            size = Size(ringR * 2f, ringR * 2f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    when (t.stimulus.shape) {
        ShapeKind.Circle -> drawCircle(color = colour, radius = radius, center = centre, style = style)

        ShapeKind.Square -> drawRoundRect(
            color = colour,
            topLeft = Offset(t.xPx - radius, t.yPx - radius),
            size = Size(radius * 2f, radius * 2f),
            cornerRadius = CornerRadius(radius * 0.18f),
            style = style
        )

        ShapeKind.Triangle -> {
            // Rewind rather than allocate: runs up to five times per frame.
            scratch.rewind()
            scratch.moveTo(t.xPx, t.yPx - radius)
            scratch.lineTo(t.xPx + radius * 0.866f, t.yPx + radius * 0.5f)
            scratch.lineTo(t.xPx - radius * 0.866f, t.yPx + radius * 0.5f)
            scratch.close()
            drawPath(path = scratch, color = colour, style = style)
        }
    }
}

/**
 * Hit, miss, and whiff rings with cubic ease-out expansion so every tap feels physically crisp.
 */
private fun DrawScope.drawEffect(e: Effect, now: Long, accent: Color, alert: Color) {
    val raw = e.progressAt(now)
    val inv = 1f - raw
    val eased = 1f - inv * inv * inv
    val alpha = e.alphaAt(now)

    val colour: Color
    val expansion: Float
    val weightDp: Float

    when (e.judgement) {
        Judgement.Bullseye -> {
            colour = accent
            expansion = 1.65f
            weightDp = 3.5f
        }
        Judgement.Edge -> {
            colour = accent
            expansion = 1.35f
            weightDp = 2.5f
        }
        Judgement.Graze -> {
            colour = TempoColors.TextMid
            expansion = 1.18f
            weightDp = 1.6f
        }
        Judgement.Whiff -> {
            colour = TempoColors.TextLow
            expansion = 1.55f
            weightDp = 1.4f
        }
        Judgement.FalseAlarm -> {
            colour = alert
            expansion = 1.50f
            weightDp = 3.5f
        }
        // Omission: an inward collapse, the visual grammar of "you were too slow".
        else -> {
            colour = alert
            expansion = 0.78f
            weightDp = 2.5f
        }
    }

    val centre = Offset(e.xPx, e.yPx)
    val radius = e.radiusPx * (1f + (expansion - 1f) * eased)

    drawCircle(
        color = colour.copy(alpha = alpha * if (e.judgement == Judgement.Whiff) 0.45f else 0.85f),
        radius = radius,
        center = centre,
        style = Stroke(width = weightDp.dp.toPx())
    )

    // Bullseye leaves a secondary echo ring + precision core flash.
    if (e.judgement == Judgement.Bullseye) {
        drawCircle(
            color = colour.copy(alpha = alpha * 0.32f),
            radius = e.radiusPx * (1f + 0.95f * eased),
            center = centre,
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawCircle(
            color = colour.copy(alpha = alpha * 0.55f),
            radius = e.radiusPx * (0.24f * (1f - 0.3f * eased)),
            center = centre
        )
    }
}

/** The session clock, drawn as a hairline across the very top of the arena. */
private fun DrawScope.drawSessionBar(f: SynapseFrame, accent: Color) {
    val total = (f.endsAtNanos - f.startedAtNanos).coerceAtLeast(1L).toFloat()
    val elapsed = ((f.clockNanos - f.startedAtNanos).coerceIn(0L, total.toLong())).toFloat() / total
    val height = 3.dp.toPx()

    drawRect(
        color = accent.copy(alpha = 0.16f),
        topLeft = Offset.Zero,
        size = Size(size.width, height)
    )
    drawRect(
        color = accent.copy(alpha = 0.75f),
        topLeft = Offset.Zero,
        size = Size(size.width * elapsed, height)
    )
}

/** The rule banner's scrim: quick in, hold, quick out — over a blank arena. */
private fun DrawScope.drawBannerScrim(f: SynapseFrame, now: Long) {
    val p = f.bannerProgressAt(now)
    val envelope = when {
        p < 0.18f -> p / 0.18f
        p > 0.72f -> (1f - p) / 0.28f
        else -> 1f
    }.coerceIn(0f, 1f)

    drawRect(
        color = TempoColors.Ink.copy(alpha = envelope * 0.88f),
        topLeft = Offset.Zero,
        size = size
    )
}

/* --------------------------------------------------------------------------------- the HUD */

private val HudNumber = TempoTypography.displayLarge.copy(
    fontSize = 30.sp,
    fontFeatureSettings = "tnum"
)

/** Mini vector glyph matching the active Go stimulus, used inside the HUD pill and banner. */
@Composable
private fun RuleSwatch(rule: Rule, size: Dp) {
    val path = remember { Path() }
    Canvas(Modifier.size(size)) {
        val colour = Color(rule.colour.argb)
        val r = this.size.minDimension * 0.42f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val style = if (rule.hollow) Stroke(width = (r * 0.36f).coerceAtLeast(2.dp.toPx())) else Fill

        when (rule.shape) {
            ShapeKind.Circle -> drawCircle(color = colour, radius = r, center = Offset(cx, cy), style = style)
            ShapeKind.Square -> drawRoundRect(
                color = colour,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                cornerRadius = CornerRadius(r * 0.2f),
                style = style
            )
            ShapeKind.Triangle -> {
                path.rewind()
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r * 0.866f, cy + r * 0.55f)
                path.lineTo(cx - r * 0.866f, cy + r * 0.55f)
                path.close()
                drawPath(path = path, color = colour, style = style)
            }
        }
    }
}

/**
 * The warm HUD. Ordinary Compose in a Box over the canvas — reads [SynapseHud] only.
 */
@Composable
private fun HudBar(vm: SynapseViewModel, accent: Color) {
    val hud = vm.hud

    // Gentle spring pop whenever the active rule shifts so the peripheral eye catches it.
    var ruleBump by remember { mutableStateOf(false) }
    LaunchedEffect(hud.ruleLabel) {
        if (hud.ruleLabel.isNotEmpty()) {
            ruleBump = true
            delay(170L)
            ruleBump = false
        }
    }
    val pillScale by animateFloatAsState(
        targetValue = if (ruleBump) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "rule-pill-pop"
    )

    var streakBump by remember { mutableStateOf(false) }
    LaunchedEffect(hud.streak) {
        if (hud.streak > 0) {
            streakBump = true
            delay(130L)
            streakBump = false
        }
    }
    val streakScale by animateFloatAsState(
        targetValue = if (streakBump) 1.16f else 1f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
        label = "streak-pop"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column {
                SectionLabel("Score")
                Text(text = hud.score.toString(), style = HudNumber, color = TempoColors.TextHi)
            }

            Spacer(Modifier.weight(1f))

            Column(horizontalAlignment = Alignment.End) {
                SectionLabel("Streak")
                Text(
                    text = hud.streak.toString(),
                    style = HudNumber,
                    color = when (hud.lastJudgement) {
                        Judgement.FalseAlarm, Judgement.Omission -> TempoColors.Danger
                        Judgement.Bullseye -> accent
                        else -> TempoColors.TextHi
                    },
                    modifier = Modifier.graphicsLayer {
                        scaleX = streakScale
                        scaleY = streakScale
                    }
                )
                if (hud.bestStreak > 0) {
                    Text(
                        text = "BEST ${hud.bestStreak}",
                        style = MicroLabel,
                        color = TempoColors.TextLow
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .clip(RoundedCornerShape(50))
                    .background(TempoColors.Card)
                    .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(50))
                    .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RuleSwatch(rule = hud.rule, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = hud.ruleLabel,
                    style = MicroLabel.copy(letterSpacing = 1.2.sp),
                    color = accent
                )
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = "${hud.remainingSeconds}s",
                style = MicroLabel.copy(fontFeatureSettings = "tnum"),
                color = TempoColors.TextMid
            )
        }
    }
}

/** The banner's text half, in its own scope. The scrim behind it is on the canvas. */
@Composable
private fun BannerOverlay(vm: SynapseViewModel, accent: Color) {
    val hud = vm.hud

    AnimatedVisibility(
        visible = hud.bannerUp,
        enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = tween(160)),
        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.96f, animationSpec = tween(140))
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RuleSwatch(rule = hud.rule, size = 44.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "RULE",
                    style = MicroLabel.copy(letterSpacing = 4.sp),
                    color = TempoColors.TextMid
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hud.ruleLabel,
                    style = TempoTypography.displayLarge.copy(fontSize = 28.sp, letterSpacing = 1.5.sp),
                    color = accent,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/* ---------------------------------------------------------------------------- the brackets */

@Composable
private fun StartPanel(
    seconds: Int,
    bestScore: Int,
    bestReactionMs: Long,
    accent: Color,
    onBack: () -> Unit,
    onStart: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        IconTap(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back to timer",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 6.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SYNAPSE",
                style = MicroLabel.copy(letterSpacing = 5.sp),
                color = accent
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Train your visual reaction time. Improve hand-eye coordination. " +
                    "Sharpen decision-making under pressure.",
                style = MicroLabel.copy(fontSize = 12.sp, letterSpacing = 0.4.sp),
                color = TempoColors.TextMid,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Tap the requested shape as fast as you can. Aim for the center to score " +
                    "maximum points.",
                style = MicroLabel.copy(fontSize = 12.sp, letterSpacing = 0.4.sp),
                color = TempoColors.TextHi,
                textAlign = TextAlign.Center
            )

            if (bestScore > 0 || bestReactionMs > 0L) {
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(TempoColors.Card)
                        .border(1.dp, TempoColors.Hairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (bestScore > 0) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            SectionLabel("Best score")
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = bestScore.toString(),
                                style = TempoTypography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = accent
                            )
                        }
                    }
                    if (bestReactionMs > 0L) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            SectionLabel("Fastest avg")
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = reaction(bestReactionMs),
                                style = TempoTypography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = TempoColors.TextHi
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            GhostButton(
                text = "TAP TO START",
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                contentColor = accent
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Up to $seconds seconds. The rule changes every ${RULE_SHIFT_MS / 1000} seconds. " +
                    "Bullseye pays the most.",
                style = MicroLabel.copy(fontSize = 10.sp),
                color = TempoColors.TextLow,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ResultOverlay(
    result: SynapseResult,
    isNewBest: Boolean,
    accent: Color,
    onPlayAgain: () -> Unit,
    onResume: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        val interrupted = result.endedBy == EndReason.RestOver

        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(if (interrupted) "Time's up" else "Round done")
            if (isNewBest) {
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "NEW BEST",
                        style = MicroLabel.copy(fontSize = 9.sp, letterSpacing = 1.4.sp),
                        color = accent
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (interrupted) {
            Text(
                text = "BACK TO WORKOUT",
                style = TempoTypography.displayLarge.copy(fontSize = 30.sp, letterSpacing = 1.sp),
                color = TempoColors.Danger
            )
            Spacer(Modifier.height(16.dp))
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = result.score.toString(),
                style = TempoTypography.displayLarge.copy(fontSize = 54.sp, fontFeatureSettings = "tnum"),
                color = accent
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "POINTS",
                style = MicroLabel.copy(letterSpacing = 2.sp),
                color = TempoColors.TextLow,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("Accuracy", "${(result.accuracy * 100f).roundToInt()}%", Modifier.weight(1f))
            MetricTile("Inhibition", "${(result.inhibitionRate * 100f).roundToInt()}%", Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                label = "Reaction",
                value = if (result.hits > 0) reaction(result.meanReactionTimeMs) else "\u2014",
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "Consistency",
                value = if (result.hits > 1) "\u00b1${reaction(result.rtStandardDeviationMs)}" else "\u2014",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))

        TempoCard(radius = 20.dp) {
            StatRow("Hits", "${result.hits} / ${result.goTrials}")
            StatRow("Missed (Too slow)", result.omissions.toString(), warn = result.omissions > 0)
            StatRow("Wrong Tap", result.falseAlarms.toString(), warn = result.falseAlarms > 0)
            StatRow("Empty taps", result.whiffs.toString())
            StatRow("Best Streak", result.bestStreak.toString())
        }

        Spacer(Modifier.height(18.dp))

        if (!interrupted) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton(
                    text = "PLAY AGAIN",
                    onClick = onPlayAgain,
                    modifier = Modifier.weight(1f).height(56.dp),
                    contentColor = TempoColors.TextHi
                )
                GhostButton(
                    text = "RESUME REST TIMER",
                    onClick = onResume,
                    modifier = Modifier.weight(1.35f).height(56.dp),
                    contentColor = accent
                )
            }
        } else {
            GhostButton(
                text = "BACK TO WORKOUT",
                onClick = onResume,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                contentColor = TempoColors.Danger
            )
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TempoColors.Card)
            .border(1.dp, TempoColors.Hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        SectionLabel(label)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = TempoTypography.displayLarge.copy(fontSize = 26.sp, fontFeatureSettings = "tnum"),
            color = TempoColors.TextHi
        )
    }
}

@Composable
private fun StatRow(label: String, value: String, warn: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MicroLabel, color = TempoColors.TextMid)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = MicroLabel.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
            color = if (warn) TempoColors.Danger else TempoColors.TextHi
        )
    }
}

/** Locale-pinned, because a decimal comma in a reaction time would read as a thousand ms. */
private fun reaction(ms: Long): String = String.format(Locale.US, "%.2fs", ms / 1000f)
