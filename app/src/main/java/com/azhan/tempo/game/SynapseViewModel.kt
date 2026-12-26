package com.azhan.tempo.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Synapse — the session host.
 *
 * ============================================================================================
 *  HOW THE LOOP WORKS, AND WHY IT DOES NOT JANK
 * ============================================================================================
 *
 * The game tick is one coroutine sitting in a `LaunchedEffect` on the game screen:
 *
 * ```
 *   LaunchedEffect(Unit) {
 *       while (isActive) withFrameNanos { vm.onFrame(it) }   // VSYNC, ~16.6ms / ~8.3ms
 *   }
 * ```
 *
 * Three details make that the right place to put it, and none of them are optional:
 *
 * 1. **It has to be `withFrameNanos` on the UI frame clock.** A `delay(16)` loop wakes up
 *    late, drifts, and every lifespan would be measured against a sloppy clock. `withFrameNanos`
 *    hands us the VSYNC timestamp itself, so target ages are exact. It also means a dropped
 *    frame shows up as a bigger delta rather than as accumulated error.
 *
 * 2. **It has to run on `AndroidUiDispatcher`, not `viewModelScope`.** `withFrameNanos` reads
 *    a `MonotonicFrameClock` out of the coroutine context, and a `viewModelScope.launch`
 *    (Dispatchers.Main) does not have one — it throws. A `LaunchedEffect` is dispatched onto
 *    the composition's frame clock, so the loop belongs to the UI, and the ViewModel stays a
 *    plain state machine that knows nothing about VSYNC. That also makes every method here
 *    callable from a unit test with a synthetic nanosecond clock.
 *
 * 3. **It must write ONE state object once per frame.** [frame] is the only hot state. It is a
 *    single immutable value, so a tick is one `copy()` and one snapshot write. Because the
 *    renderer reads `frame.value` *inside* `Canvas { }`'s draw scope, that write invalidates
 *    only the draw phase — composition and layout are skipped entirely. Nothing in here is a
 *    `mutableStateOf` per target: that would invalidate the composable that owns the target,
 *    and we would be running the composition pipeline 120 times a second.
 *
 * Note also what is *not* achieved with a second coroutine: the rule-shift timer is not a
 * `delay`. It is a deadline (`nextShiftAtNanos`) checked by the same tick that ages the
 * targets, so the shift can never land in the middle of a frame, can never fire twice, and
 * costs a comparison instead of a timer. Everything the game does — spawns, expiries, shifts,
 * banner fades, the session clock — is a deadline evaluated in one pass, in one order, once
 * per frame.
 *
 * ============================================================================================
 *  THE STATE SPLIT
 * ============================================================================================
 *
 *  - [frame]   hot. Changes every frame. Read only from a draw scope.
 *  - [phase]   cold. Changes three times per session. Drives which screen is composed.
 *  - [result]  cold. Written once, when the session ends.
 *
 * Keeping the hot values out of the composition is the whole performance strategy; keeping the
 * cold ones out of the frame is what stops a hit from dragging score bookkeeping through the
 * draw path.
 */
class SynapseViewModel : ViewModel() {

    /** The hot frame state. One writer (this class), one reader (the Canvas draw scope). */
    val frame = mutableStateOf(SynapseFrame())

    /** Cold. Ready -> Running -> Results, and nothing in between. */
    var phase by mutableStateOf(SynapsePhase.Ready)
        private set

    /** Cold. Non-null only once a session has ended. */
    var result by mutableStateOf<SynapseResult?>(null)
        private set

    /**
     * WARM state: everything the HUD shows, written only when one of these values actually
     * changes — a handful of times per second, never per frame.
     *
     * This is what lets the HUD be ordinary Compose in a `Box` overlay, the way every other
     * screen in this app is built, without pulling the composition pipeline into the frame
     * loop. The score changes when something is hit; the frame changes 120 times a second.
     * Different rates, so: different state, and a structural-equality guard on the write.
     */
    var hud by mutableStateOf(SynapseHud())
        private set

    /**
     * The RNG lives in a field rather than being constructed at each call site because the
     * tests pin it. A spawner whose behaviour can only be described as "looks random on my
     * phone" is not testable, and the Go/No-Go mix is exactly the part that must be right.
     */
    private var rng: Random = Random(System.nanoTime())

    /** Every reaction time of the session, for the standard deviation in the summary. */
    private val reactionTimes = ArrayList<Long>(64)

    private var arena: Arena? = null
    private var sessionMs: Long = DEFAULT_SESSION_MS
    private var peakTier: Int = 0

    /** The one subscription to the parent's rest timer. See [observeRest]. */
    private var restWatcher: Job? = null

    /** Test hook: pins the spawn sequence without needing a constructor parameter. */
    internal fun seedRandom(seed: Long) {
        rng = Random(seed)
    }

    /* ---------------------------------------------------------------------------- lifecycle */

    /**
     * Start a session in the given arena. The timelines are NOT pinned here — the first tick
     * does that, because the phone's frame clock is the only clock this class is allowed to
     * trust, and at the moment of the tap we only know a stale VSYNC reading.
     */
    fun start(arena: Arena, sessionMs: Long = DEFAULT_SESSION_MS) {
        if (phase == SynapsePhase.Running) return
        this.arena = arena
        this.sessionMs = sessionMs
        reactionTimes.clear()
        peakTier = 0
        result = null
        frame.value = SynapseFrame()
        syncHud(frame.value)
        phase = SynapsePhase.Running
    }

    /**
     * End the session and freeze the numbers.
     *
     * Called from three places: the session clock running out, the rest timer finishing
     * underneath the game (Step 5), and the user backing out.
     */
    fun finish(reason: EndReason) {
        val f = frame.value
        if (phase != SynapsePhase.Running) return

        val played = if (f.startedAtNanos == 0L) {
            0L
        } else {
            ((f.clockNanos - f.startedAtNanos) / 1_000_000L).coerceAtLeast(0L)
        }

        result = SynapseResult(
            score = f.score,
            hits = f.hits,
            omissions = f.misses,
            falseAlarms = f.falseAlarms,
            rejects = f.rejects,
            whiffs = f.whiffs,
            bestStreak = f.bestStreak,
            peakTier = peakTier,
            meanReactionNanos = f.meanReactionNanos,
            bestReactionNanos = f.bestReactionNanos,
            reactionSpreadNanos = spread(reactionTimes),
            playedMs = played,
            endedBy = reason
        )

        phase = SynapsePhase.Results
        frame.value = f.copy(
            targets = emptyList(),
            effects = emptyList(),
            bannerUntilNanos = 0L
        )
        syncHud(frame.value)
    }

    /* ------------------------------------------------------------------ step 5: the handoff */

    /**
     * STEP 5 — the rest-timer contract.
     *
     * The parent hands in one signal: whether the rest timer has reached 00:00. The moment it has,
     * the round is over — the frame freezes where it stands, every number is kept, and the summary
     * takes over. There is no way to keep playing past the rest, and that is the point.
     *
     * The signal is `finished`, NOT "was running and then stopped". That distinction is the fix for
     * the bug found on the device: the earlier rule silently ignored a round that started while the
     * clock was idle — armed or paused — even though that clock was later going to reach zero.
     * Watching for the zero itself covers every way a rest can end.
     *
     * The first emission is ignored, so opening the arena with a finished alarm already on screen
     * cannot end the round before it starts. It is a single subscription, too: the ViewModel
     * outlives the screen, and re-collecting would leave a pile of watchers behind.
     */
    fun observeRest(restFinished: Flow<Boolean>) {
        restWatcher?.cancel()
        val watch = RestWatch()
        restWatcher = viewModelScope.launch {
            restFinished.collect { finished ->
                if (watch.onRestFinished(finished) && phase == SynapsePhase.Running) {
                    finish(EndReason.RestOver)
                }
            }
        }
    }

    /**
     * The contract's rule, pulled out of the collector so it is testable without a dispatcher:
     * a round ends on a *transition* into finished, never on the state it happened to open in.
     */
    internal class RestWatch {
        private var primed = false
        private var wasFinished = false

        /** @return true when this emission means the round should end now. */
        fun onRestFinished(finished: Boolean): Boolean {
            if (!primed) {
                primed = true
                wasFinished = finished
                return false
            }
            val ended = finished && !wasFinished
            wasFinished = finished
            return ended
        }
    }

    /**
     * Back to the start line, with nothing remembered.
     *
     * Called when the summary is dismissed. The rest watcher survives: the next round needs it.
     */
    fun reset() {
        reactionTimes.clear()
        peakTier = 0
        arena = null
        result = null
        frame.value = SynapseFrame()
        hud = SynapseHud()
        phase = SynapsePhase.Ready
    }

    /* --------------------------------------------------------------------------- the tick */

    /**
     * One VSYNC. Called from the game screen's `withFrameNanos` loop.
     *
     * In [SynapsePhase.Ready] and [SynapsePhase.Results] this returns without writing, which
     * means the draw scope's snapshot read never invalidates and the canvas is simply not
     * redrawn. A game that is waiting on the start button costs nothing.
     */
    fun onFrame(nowNanos: Long) {
        if (phase != SynapsePhase.Running) return
        val next = advance(frame.value, nowNanos) ?: return
        frame.value = next
        syncHud(next)
    }

    /**
     * Publish the HUD values, if they moved.
     *
     * The write is guarded by structural equality: the countdown second only ticks once a
     * second, so this is a no-op on the 59 frames in between, and the HUD composables are
     * left alone. That guard is the entire reason the hot and warm states are separable.
     */
    private fun syncHud(f: SynapseFrame) {
        val next = SynapseHud(
            score = f.score,
            streak = f.streak,
            bestStreak = f.bestStreak,
            rule = f.rule,
            ruleLabel = f.rule.label,
            remainingSeconds = ((f.endsAtNanos - f.clockNanos).coerceAtLeast(0L) / 1_000_000_000L).toInt(),
            bannerUp = f.startedAtNanos != 0L && f.bannerUp,
            omissions = f.misses,
            lastJudgement = f.lastJudgement
        )
        if (next != hud) hud = next
    }

    /**
     * The whole game, one pass, once per frame. Pure apart from [finish] and the RNG.
     *
     * Order matters and is deliberate:
     *
     *   pin -> expire -> banner -> shift -> spawn -> session clock
     *
     * Expiry is evaluated before spawning so a target that dies this frame is already gone
     * before a new one can arrive; the rule shift wipes the arena before anything is spawned
     * under the new rule; and the session clock is checked last, so the final frame of the
     * game still shows the last hit.
     *
     * Returns null when the session ended during this frame, in which case [finish] has
     * already published the final state and the caller must not overwrite it.
     */
    private fun advance(f: SynapseFrame, now: Long): SynapseFrame? {
        val area = arena ?: return null

        var startedAt = f.startedAtNanos
        var endsAt = f.endsAtNanos
        var nextShift = f.nextShiftAtNanos
        var nextSpawn = f.nextSpawnAtNanos
        var banner = f.bannerUntilNanos
        var rule = f.rule
        var targets = f.targets
        var tier = f.tier
        var streak = f.streak
        var misses = f.misses
        var rejects = f.rejects
        var score = f.score
        var lastJudgement = f.lastJudgement
        var seq = f.nextId

        val born = ArrayList<Effect>(4)

        // 1. Pin the timelines to the frame clock, once, on the first tick after start().
        if (startedAt == 0L) {
            startedAt = now
            endsAt = now + sessionMs * 1_000_000L
            nextShift = now + RULE_SHIFT_MS * 1_000_000L
            // The opening banner doubles as the rule announcement, so the first thing the
            // player sees is the instruction — never a shape whose meaning they have to guess.
            banner = now + OPENING_BANNER_MS * 1_000_000L
            nextSpawn = banner
            // Every round opens on a different instruction, so the first thing the player reads
            // is never the same thing twice — no warming up on a remembered rule.
            rule = randomRule()
            // TEMPORARY, for on-device renderer review. See [SynapseDebug].
            if (SynapseDebug.SeedStaticTargets) targets = seedTargets(now, area, rule)
        }

        // 2. Age the targets out. A Go that expires untapped is an omission, and it costs the
        //    streak exactly like a false alarm does — otherwise waiting is a valid strategy.
        if (targets.isNotEmpty()) {
            val alive = ArrayList<Target>(targets.size)
            var omitted = 0
            var rejected = 0
            for (t in targets) {
                if (t.isExpiredAt(now)) {
                    if (t.isGo) {
                        omitted++
                        born += Effect(
                            judgement = Judgement.Omission,
                            xPx = t.xPx,
                            yPx = t.yPx,
                            radiusPx = t.visualRadiusAt(now),
                            bornNanos = now,
                            lifeNanos = Effect.MISS_LIFE_NANOS
                        )
                    } else {
                        // A No-Go expiring untouched is a correct rejection: success by restraint.
                        rejected++
                    }
                } else {
                    alive += t
                }
            }
            if (omitted > 0) {
                misses += omitted
                streak = 0
                // Drop one rung, never to zero: the staircase keeps the flow, and the point of
                // lowering the tier after a mistake is to make the next trial winnable.
                tier = (tier - 1).coerceAtLeast(0)
                score -= omitted * SynapseScoring.OMISSION_PENALTY
                lastJudgement = Judgement.Omission
            }
            rejects += rejected
            targets = alive
        }

        // 3. Retire finished effects.
        var effects = f.effects
        if (effects.isNotEmpty()) effects = effects.filterNot { it.isDeadAt(now) }
        if (born.isNotEmpty()) effects = effects + born

        // 4. The banner has run its course.
        if (banner != 0L && now >= banner) banner = 0L

        // 5. The rule shift. The arena is wiped, for a reason: every shape on screen was born
        //    under the old rule, and judging it by the new one would be a trick rather than a
        //    test. A blank beat plus the instruction is unambiguous — and it is also the only
        //    moment in the game where doing nothing is the correct response.
        if (now >= nextShift) {
            rule = Rule.shifted(rule, rng)
            nextShift = now + RULE_SHIFT_MS * 1_000_000L
            banner = now + SHIFT_BANNER_NANOS
            nextSpawn = banner
            targets = emptyList()
            // The shift's own feedback is the banner: a scrim drawn on the canvas plus the rule
            // label in the HUD. Nothing to queue here, and deliberately no floating text — the
            // canvas stays a shape renderer.
        }

        // 6. Spawn. One deadline, so a slow frame cannot produce a burst of shapes.
        if (SynapseDebug.SeedStaticTargets) {
            // TEMPORARY: keep the arena stocked with the fixed review set instead of spawning.
            if (targets.isEmpty()) targets = seedTargets(now, area, rule)
        } else if (banner == 0L && now >= nextSpawn) {
            val tierSpec = Staircase[tier.coerceIn(Staircase.indices)]
            nextSpawn = now + tierSpec.gapMs * 1_000_000L
            if (targets.size < tierSpec.maxConcurrent) {
                val spawned = spawnTargets(now, tierSpec, rule, area, targets, seq)
                if (spawned.isNotEmpty()) {
                    targets = targets + spawned
                    seq += spawned.size
                }
            }
        }

        // 7. The session clock, last so the closing frame keeps its final hit on screen.
        if (now >= endsAt) {
            // Publish what we have before ending, so the summary includes this frame's work.
            frame.value = f.copy(
                clockNanos = now,
                startedAtNanos = startedAt,
                endsAtNanos = endsAt,
                tier = tier,
                rule = rule,
                bannerUntilNanos = banner,
                targets = targets,
                effects = effects,
                score = score,
                streak = streak,
                bestStreak = maxOf(f.bestStreak, streak),
                misses = misses,
                rejects = rejects,
                nextSpawnAtNanos = nextSpawn,
                nextShiftAtNanos = nextShift,
                nextId = seq,
                lastJudgement = lastJudgement
            )
            finish(EndReason.TimeUp)
            return null
        }

        peakTier = maxOf(peakTier, tier)

        return f.copy(
            clockNanos = now,
            startedAtNanos = startedAt,
            endsAtNanos = endsAt,
            tier = tier,
            rule = rule,
            bannerUntilNanos = banner,
            targets = targets,
            effects = effects,
            score = score,
            streak = streak,
            bestStreak = maxOf(f.bestStreak, streak),
            misses = misses,
            rejects = rejects,
            nextSpawnAtNanos = nextSpawn,
            nextShiftAtNanos = nextShift,
            nextId = seq,
            lastJudgement = lastJudgement
        )
    }

    /**
     * ------------------------------------------------------------------- THE SPAWNER
     *
     * Mix, position, size and life — in that order of importance.
     *
     *  - **Go/No-Go mix.** `rng.nextFloat() >= tier.noGoRate` decides, so the 20/35/40% rates
     *    live in the staircase and not in here. The No-Go pool is curated rather than random:
     *    most No-Gos share the Go's colour and shape and flip only the fill — a hollow ring
     *    beside a solid disc of the same colour is the pair that cannot be separated by a
     *    glance at the periphery, so the rule has to be *held* rather than merely seen. A No-Go
     *    in another colour is a freebie, so it stays rare and exists only to keep the search
     *    honest.
     *
     *  - **Position.** Uniform in a disc whose radius is `tier.spread` of the shortest side,
     *    centred slightly low so nothing is ever hidden behind the HUD band, with rejection
     *    sampling so two live shapes never overlap. Ambiguity is the one thing a Go/No-Go task
     *    cannot afford: a half-overlapped pair has no single correct answer, and an unfair
     *    trial teaches the player to distrust the task instead of to inhibit.
     *
     *  - **Life.** `tier.lifespanMs` jittered by ±8% so the expiry cannot be metronomed.
     *
     * The fairness rule this feeds is in [findTarget]: a No-Go is inert for its first 150ms, so
     * a thumb already travelling towards where a Go was a moment ago is never graded as an
     * impulsive tap on a shape that appeared underneath it.
     */
    private fun spawnTargets(
        nowNanos: Long,
        tier: Difficulty,
        rule: Rule,
        area: Arena,
        live: List<Target>,
        nextId: Int
    ): List<Target> {
        val spawned = ArrayList<Target>(2)

        val first = makeTarget(nextId, nowNanos, tier, rule, area, live) ?: return emptyList()
        spawned += first

        // The hardest trial the game asks for: two shapes at once, one of them a trap, far
        // enough apart that the player has to look, choose, and inhibit the other. Kept rare.
        if (tier.tier >= 2 && rng.nextFloat() < DUAL_SPAWN_CHANCE) {
            makeTarget(nextId + 1, nowNanos, tier, rule, area, live + spawned, forceNoGo = true)
                ?.let { spawned += it }
        }
        return spawned
    }

    /** A fresh instruction: any silhouette, any colour, hollow or solid. */
    private fun randomRule(): Rule = Rule(
        shape = ShapeKind.entries[rng.nextInt(ShapeKind.entries.size)],
        colour = StimColour.entries[rng.nextInt(StimColour.entries.size)],
        hollow = rng.nextBoolean()
    )

    /** One shape: Go or No-Go, placed, sized, and given a life. */
    private fun makeTarget(
        id: Int,
        nowNanos: Long,
        tier: Difficulty,
        rule: Rule,
        area: Arena,
        others: List<Target>,
        forceNoGo: Boolean = false
    ): Target? {
        val radius = area.radiusPx(tier.diameterDp)
        val point = pickPoint(tier, area, radius, others) ?: return null
        val isGo = !forceNoGo && rng.nextFloat() >= tier.noGoRate
        val jitter = 0.92f + 0.16f * rng.nextFloat()
        return Target(
            id = id,
            stimulus = if (isGo) rule.stimulus else distractorFor(rule),
            isGo = isGo,
            xPx = point.x,
            yPx = point.y,
            radiusPx = radius,
            hitRadiusPx = area.hitRadiusPx,
            spawnNanos = nowNanos,
            lifespanNanos = (tier.lifespanMs * jitter).toLong() * 1_000_000L
        )
    }

    /**
     * The No-Go pool.
     *
     * Four kinds of near-miss, on one random draw:
     *
     *  - **25% same silhouette, same colour, flipped fill** — the hardest one. The rule has to be
     *    held rather than glimpsed. It used to be 45%, and that was a mistake: with most traps
     *    sharing the rule's colour, the arena looked like two colours instead of five, and the
     *    search stopped being a search.
     *  - **30% same silhouette, another colour** — the rule's shape, so the shape cannot be the
     *    answer; the colour has to be read.
     *  - **25% another silhouette, the rule's colour** — the mirror of the above: the colour is
     *    right and the shape is not.
     *  - **20% different everything** — the freebie that keeps the search honest.
     *
     * The fills are randomised on the last three, so hollow and solid versions of every colour
     * keep appearing: five colours and three silhouettes, all of them in play from the first
     * second rather than only whatever the current rule happens to name.
     */
    private fun distractorFor(rule: Rule): Stimulus {
        val otherColours = StimColour.entries.filter { it != rule.colour }
        val otherShapes = ShapeKind.entries.filter { it != rule.shape }
        val otherColour = otherColours[rng.nextInt(otherColours.size)]
        val otherShape = otherShapes[rng.nextInt(otherShapes.size)]
        val roll = rng.nextFloat()

        return when {
            roll < HARD_TRAP_UNTIL ->
                Stimulus(rule.shape, rule.colour, hollow = !rule.hollow)
            roll < OTHER_COLOUR_UNTIL ->
                Stimulus(rule.shape, otherColour, hollow = rng.nextBoolean())
            roll < OTHER_SHAPE_UNTIL ->
                Stimulus(otherShape, rule.colour, hollow = rng.nextBoolean())
            else ->
                Stimulus(otherShape, otherColour, hollow = rng.nextBoolean())
        }
    }

    /** A legal spot in the spawn disc, or null when the arena is too crowded this frame. */
    private fun pickPoint(
        tier: Difficulty,
        area: Arena,
        radius: Float,
        others: List<Target>
    ): Point? {
        val sidePad = area.toPx(SIDE_MARGIN_DP)
        val bottomPad = area.toPx(BOTTOM_MARGIN_DP)
        val top = area.toPx(HUD_BAND_DP)
        val usableHeight = (area.heightPx - top - bottomPad).coerceAtLeast(radius * 2f)
        val reach = tier.spread * minOf(area.widthPx - sidePad * 2f, usableHeight) * 0.46f
        val centreY = top + usableHeight / 2f

        repeat(MAX_PLACEMENT_TRIES) {
            val r = reach * sqrt(rng.nextFloat())
            val theta = rng.nextFloat() * 2f * PI.toFloat()
            val x = area.centreX + r * cos(theta)
            val y = centreY + r * sin(theta)

            if (x - radius < sidePad || x + radius > area.widthPx - sidePad) return@repeat
            if (y - radius < top || y + radius > area.heightPx - bottomPad) return@repeat

            val clear = others.all { hypot(it.xPx - x, it.yPx - y) > (it.radiusPx + radius) * 1.6f }
            if (clear) return Point(x, y)
        }
        return null
    }

    /**
     * TEMPORARY — the deterministic three-shape review set for Step 2.
     *
     * One fresh solid Go, one hollow No-Go four-fifths of the way through its life, and one
     * recoloured No-Go almost expired. In a single glance that shows the renderer's three
     * important states — full size, mid-fade, and near-minimum radius — without any of the
     * spawner's randomness in the way. It refills when the arena empties, so the animation
     * keeps looping for as long as the reviewer wants to look at it.
     */
    private fun seedTargets(nowNanos: Long, area: Arena, rule: Rule): List<Target> {
        val radius = area.radiusPx(Staircase[0].diameterDp)
        val life = 6_000_000_000L
        val top = area.toPx(HUD_BAND_DP)
        val midY = top + (area.heightPx - top) / 2f
        val otherColour = StimColour.entries.first { it != rule.colour }

        val shapes = listOf(
            Triple(rule.stimulus, 0L, Point(area.centreX, midY)),
            Triple(
                Stimulus(rule.shape, rule.colour, hollow = !rule.hollow),
                (life * 0.78f).toLong(),
                Point(area.centreX - radius * 3.2f, midY - radius * 2.4f)
            ),
            Triple(
                Stimulus(rule.shape, otherColour, hollow = rule.hollow),
                (life * 0.94f).toLong(),
                Point(area.centreX + radius * 3.2f, midY + radius * 2.6f)
            )
        )

        return shapes.mapIndexed { index, (stimulus, ageNanos, point) ->
            Target(
                id = 10_000 + index,
                stimulus = stimulus,
                isGo = rule.matches(stimulus),
                xPx = point.x,
                yPx = point.y,
                radiusPx = radius,
                hitRadiusPx = area.hitRadiusPx,
                spawnNanos = nowNanos - ageNanos,
                lifespanNanos = life
            )
        }
    }

    /* ---------------------------------------------------------------------------- the tap */

    /**
     * --------------------------- THE TAP (Step 4 feeds this the hardware timestamp)
     * A finger landed here at hardware time [eventTimeNanos].
     *
     * Step 4 supplies the timestamp: taken from the touch event itself
     * (`MotionEvent.getEventTimeNanos()` on API 29+, `PointerInputChange.uptimeMillis` below
     * it) rather than from the moment this function runs, so the reaction time is free of the
     * input queue and the composition that sits in front of it.
     *
     * Step 3 supplies the arithmetic: find the nearest target whose [Target.catches] this
     * point, then grade it —
     *
     *  - nothing under the finger -> [Judgement.Whiff] (small penalty, streak survives: a
     *    slipped thumb should not end a run, but a free tap would make spraying a strategy)
     *  - a No-Go under the finger -> [Judgement.FalseAlarm], which is the error being trained
     *  - a Go: `q = offsetRatioAt(...)`, then
     *      `q <= BULLSEYE_RATIO` -> [Judgement.Bullseye],
     *      `q <= 1f`             -> [Judgement.Edge],
     *      otherwise            -> [Judgement.Graze]
     *    with the points scaled by both precision and speed
     *    (`1 - reaction / lifespan`), so the score rewards being quick *and* accurate.
     *
     * The returned outcome is what Step 4 turns into haptics, and it is deliberately the only
     * thing this function owes the caller: state changes stay in here, physical feedback stays
     * out there.
     */
    fun onTap(xPx: Float, yPx: Float, eventTimeNanos: Long): TapOutcome? {
        if (phase != SynapsePhase.Running) return null
        val f = frame.value

        // Nothing is on the arena while a banner is up, and the player is reading. Returning
        // null swallows the tap completely: an honest nothing beats a penalty for touching the
        // screen while being told what the rule is.
        if (f.startedAtNanos == 0L || f.bannerUp) return null

        return when (val target = findTarget(f, xPx, yPx, eventTimeNanos)) {
            null -> applyWhiff(f, xPx, yPx)
            else -> if (target.isGo) {
                applyHit(f, target, xPx, yPx, eventTimeNanos)
            } else {
                applyFalseAlarm(f, target, xPx, yPx)
            }
        }
    }

    /**
     * The nearest shape that accepts this point.
     *
     * Nearest rather than first, because with a 64dp slop two shapes can both accept the same
     * tap and the one the player meant is the one their thumb is closest to.
     */
    private fun findTarget(f: SynapseFrame, xPx: Float, yPx: Float, eventNanos: Long): Target? {
        var best: Target? = null
        var bestDistance = Float.MAX_VALUE
        for (t in f.targets) {
            // The 150ms grace period. A thumb that was already travelling when a No-Go appeared
            // underneath it must not be graded as an impulsive tap on it — that would punish
            // reaction time rather than measure it.
            if (!t.isGo && eventNanos - t.spawnNanos < NO_GO_GRACE_NANOS) continue

            // The catch radius is the 64dp slop OR the shape itself, whichever is larger. At the
            // gentlest tier the shape (68dp across) is bigger than the slop, and a tap on its
            // outer rim must not be called a whiff on a target the player hit.
            val at = (eventNanos - t.spawnNanos).coerceIn(0L, t.lifespanNanos) + t.spawnNanos
            val reach = maxOf(t.hitRadiusPx, t.visualRadiusAt(at))

            val d = t.distanceTo(xPx, yPx)
            if (d <= reach && d < bestDistance) {
                best = t
                bestDistance = d
            }
        }
        return best
    }

    /**
     * A Go was tapped. This is where precision becomes points.
     *
     * The reaction time is `touch - spawn`, both taken from clocks the input pipeline and the
     * composition cannot delay. It is clamped into the target's lifetime first: expiry is only
     * applied on the next tick, so a tap two milliseconds late would otherwise be graded
     * against a radius that had already collapsed.
     */
    private fun applyHit(
        f: SynapseFrame,
        target: Target,
        xPx: Float,
        yPx: Float,
        eventNanos: Long
    ): TapOutcome {
        val reaction = (eventNanos - target.spawnNanos).coerceIn(0L, target.lifespanNanos)
        val at = target.spawnNanos + reaction
        val offset = target.offsetRatioAt(at, xPx, yPx)

        val judgement = when {
            offset <= BULLSEYE_RATIO -> Judgement.Bullseye
            offset <= 1f -> Judgement.Edge
            else -> Judgement.Graze
        }

        val streak = f.streak + 1
        val points = SynapseScoring.hit(judgement, offset, reaction, target.lifespanNanos, f.tier, f.streak)
        val tier = maxOf(f.tier, SynapseScoring.tierFor(streak))

        reactionTimes += reaction

        frame.value = f.copy(
            targets = f.targets.filterNot { it.id == target.id },
            effects = f.effects + Effect(
                judgement = judgement,
                xPx = target.xPx,
                yPx = target.yPx,
                radiusPx = target.visualRadiusAt(at),
                bornNanos = f.clockNanos,
                lifeNanos = Effect.HIT_LIFE_NANOS
            ),
            score = f.score + points,
            streak = streak,
            bestStreak = maxOf(f.bestStreak, streak),
            hits = f.hits + 1,
            reactionSumNanos = f.reactionSumNanos + reaction,
            hitsForReaction = f.hitsForReaction + 1,
            bestReactionNanos = if (f.bestReactionNanos == 0L) reaction else minOf(f.bestReactionNanos, reaction),
            tier = tier,
            // Keep the tempo up: when the arena is emptied, do not sit idle for a whole tier
            // gap waiting for the next shape — cut the wait in half.
            nextSpawnAtNanos = if (f.targets.size <= 1) {
                minOf(f.nextSpawnAtNanos, f.clockNanos + Staircase[tier].gapMs * 1_000_000L / 2)
            } else {
                f.nextSpawnAtNanos
            },
            lastJudgement = judgement
        )
        syncHud(frame.value)

        return TapOutcome(judgement, xPx, yPx, points, reaction)
    }

    /**
     * A No-Go was tapped. The commission error, and the one this game exists to train away.
     *
     * The shape is consumed so the same trap cannot be tapped twice for two penalties, and the
     * streak resets: a false alarm says the rule was not being held, which is exactly the thing
     * a streak is supposed to measure.
     */
    private fun applyFalseAlarm(
        f: SynapseFrame,
        target: Target,
        xPx: Float,
        yPx: Float
    ): TapOutcome {
        val penalty = -SynapseScoring.falseAlarmPenalty(f.tier)

        frame.value = f.copy(
            targets = f.targets.filterNot { it.id == target.id },
            effects = f.effects + Effect(
                judgement = Judgement.FalseAlarm,
                xPx = target.xPx,
                yPx = target.yPx,
                radiusPx = target.visualRadiusAt(f.clockNanos),
                bornNanos = f.clockNanos,
                lifeNanos = Effect.MISS_LIFE_NANOS
            ),
            score = f.score + penalty,
            streak = 0,
            falseAlarms = f.falseAlarms + 1,
            tier = (f.tier - 1).coerceAtLeast(0),
            lastJudgement = Judgement.FalseAlarm
        )
        syncHud(frame.value)

        return TapOutcome(Judgement.FalseAlarm, xPx, yPx, penalty, null)
    }

    /**
     * Empty space. The score takes the hit; the streak does not.
     *
     * That asymmetry is the whole design of this outcome: a slipped thumb on a sweaty screen is
     * not an attentional error and should not end a run, but a free tap would make spraying the
     * whole arena a winning strategy, since a tap costs nothing and guarantees never missing a
     * Go. Charging points stops the exploit without punishing sweat.
     */
    private fun applyWhiff(f: SynapseFrame, xPx: Float, yPx: Float): TapOutcome {
        val penalty = -SynapseScoring.WHIFF_PENALTY

        frame.value = f.copy(
            effects = f.effects + Effect(
                judgement = Judgement.Whiff,
                xPx = xPx,
                yPx = yPx,
                radiusPx = 18f,
                bornNanos = f.clockNanos,
                lifeNanos = Effect.WHIFF_LIFE_NANOS
            ),
            score = f.score + penalty,
            whiffs = f.whiffs + 1,
            lastJudgement = Judgement.Whiff
        )
        syncHud(frame.value)

        return TapOutcome(Judgement.Whiff, xPx, yPx, penalty, null)
    }

    /* ------------------------------------------------------------------------------- stats */

    /** Population standard deviation. Consistency, not speed — the two are different skills. */
    private fun spread(values: List<Long>): Long {
        if (values.size < 2) return 0L
        val mean = values.sum() / values.size
        val variance = values.sumOf { v ->
            val d = v - mean
            d * d
        } / values.size
        return sqrt(variance.toDouble()).toLong()
    }

    private companion object {
        /** Chance that a top-tier spawn deals a Go/No-Go pair rather than a single shape. */
        const val DUAL_SPAWN_CHANCE = 0.30f

        // The No-Go mix, as cumulative thresholds on one random draw. See [distractorFor].
        const val HARD_TRAP_UNTIL = 0.25f
        const val OTHER_COLOUR_UNTIL = 0.55f
        const val OTHER_SHAPE_UNTIL = 0.80f

        /** Attempts to find a spot that does not overlap a live shape. */
        const val MAX_PLACEMENT_TRIES = 14

        /** The band the HUD occupies. Spawns avoid it, so nothing hides behind the numbers. */
        const val HUD_BAND_DP = 114f

        /** Keep targets clear of curved screen edges and bottom gesture areas. */
        const val SIDE_MARGIN_DP = 12f
        const val BOTTOM_MARGIN_DP = 28f

        /** How long a No-Go is inert after it appears. See [findTarget]. */
        const val NO_GO_GRACE_NANOS = 150_000_000L
    }
}

/**
 * Everything the HUD shows, in one value.
 *
 * Deliberately free of anything that changes per frame: no countdown in milliseconds, no live
 * target count. A HUD that ticked at 120Hz would recompose a Box every frame and undo the
 * whole point of the draw-scope deferral in the arena.
 */
data class SynapseHud(
    val score: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val rule: Rule = Rule(ShapeKind.Circle, StimColour.Cyan, hollow = false),
    val ruleLabel: String = "",
    /**
     * The only clock during play. Tier and mean reaction time used to sit here too and were cut:
     * two time-ish numbers on screen at once, one of them a diagnostic nobody reads mid-round.
     */
    val remainingSeconds: Int = 0,
    /** True while the rule banner is up. Two writes per shift, never more. */
    val bannerUp: Boolean = false,
    /** Monotonic count of expired Go shapes: a repeated omission is still an event. */
    val omissions: Int = 0,
    val lastJudgement: Judgement? = null
)

/**
 * TEMPORARY review switch, carried over from Step 2.
 *
 * With [SeedStaticTargets] on, the arena is held at three fixed shapes — one fresh Go, one
 * hollow No-Go mid-fade, one recoloured No-Go almost expired — so the renderer can be inspected
 * without the spawner's randomness. Flip it off and the real spawner takes over.
 */
object SynapseDebug {
    var SeedStaticTargets: Boolean = false
}

enum class SynapsePhase { Ready, Running, Results }
