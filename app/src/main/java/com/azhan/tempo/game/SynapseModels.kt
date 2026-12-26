package com.azhan.tempo.game

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

/* ==========================================================================================
 *  Synapse — the data model.
 *
 *  TWO RULES GOVERN THIS FILE.
 *
 *  1. Everything is immutable. The entire frame lives in ONE snapshot state object. A target
 *     is never a `mutableStateOf` of its own — if it were, spawning a shape would invalidate
 *     the composable that owns it, and we would recompose 60-120 times a second instead of
 *     redrawing. Copying a fourteen-field data class a few dozen times a second is free;
 *     running the Compose composition pipeline at VSYNC is not.
 *
 *  2. Nothing here imports Compose. Colours travel as ARGB longs and the renderer converts
 *     them with `Color(argb)`. That keeps the geometry and the rule logic unit-testable on
 *     the JVM — no device, no screenshot, no Robolectric — which matters because the
 *     hit-detection maths is the part of this game that has to be *provably* right.
 *
 *  The psychology is encoded in the field names. A Go/No-Go task has four outcomes, not two:
 *  a hit, an omission (a Go that expired), a false alarm (a No-Go that got tapped) and a
 *  correct rejection (a No-Go that expired untouched). Only counting "right" and "wrong"
 *  would hide the exact failure mode this game exists to train — impulsive tapping.
 * ========================================================================================== */

/* ------------------------------------------------------------------------------- stimuli */

/** Silhouettes. Three is plenty: more shapes shifts the task from search to memory. */
enum class ShapeKind { Circle, Square, Triangle }

/**
 * The stimulus palette.
 *
 * Five colours, and every one of them is a word a person would actually say out loud: cyan,
 * green, purple, pink, white. The rule is delivered as a sentence — "solid purple circles" — and
 * it has to be read in a fraction of a second while shapes are already moving, so a name nobody
 * uses costs the player a beat every single time it appears. That is why Violet is now Purple,
 * and why Lime is gone rather than renamed.
 *
 * Chosen for how they look in the corner of an eye rather than how they look straight on, so that
 * none of them can be confused with anything else on screen.
 *
 * **Lime is gone.** It used to be in here as a "useful trap" because it matched the app's
 * accent — which was a mistake: the accent is the colour of the HUD, the progress bar and the hit
 * rings, so a lime rule made the entire screen lime and the arena read as one colour. Green
 * replaces it: unmistakable next to cyan, purple, pink and white, and impossible to mistake for
 * the accent.
 *
 * Red is absent for the opposite reason: red is reserved for mistakes (a wrong tap, a shape let
 * go), so a red shape would collide with the feedback rather than with the chrome.
 *
 * Blue is not here either, though it was the next candidate: at peripheral resolution a blue disc
 * and a cyan one are close enough to argue about, and a false alarm caused by a colour the eye
 * cannot resolve measures the palette instead of the player.
 */
enum class StimColour(val argb: Long) {
    Cyan(0xFF2EE6FF),
    Green(0xFF3DDC6B),
    Purple(0xFFB57BFF),
    Pink(0xFFFF5FD2),
    White(0xFFFFFFFF)
}

/** One shape as it appears on screen: the full description, not a diff. */
data class Stimulus(
    val shape: ShapeKind = ShapeKind.Circle,
    val colour: StimColour = StimColour.Cyan,
    val hollow: Boolean = false
)

/**
 * The current instruction — the ONE stimulus that is a Go. Everything that is not this is a
 * No-Go.
 *
 * Modelled as a single template rather than as a set of predicates (`shape == X && colour ==
 * Y`) because a template is exhaustive: it defines the Go *and* implies every No-Go, so there
 * is no way to write a spawn that matches no rule at all. The failure mode we must avoid is a
 * shape whose correct response is ambiguous, because that is not a hard trial, it is an unfair
 * one — and an unfair trial teaches nothing except distrust of the task.
 */
data class Rule(
    val shape: ShapeKind,
    val colour: StimColour,
    val hollow: Boolean
) {

    val stimulus: Stimulus get() = Stimulus(shape, colour, hollow)

    fun matches(stimulus: Stimulus): Boolean =
        stimulus.shape == shape && stimulus.colour == colour && stimulus.hollow == hollow

    /** Two rules differ by 1..3 attributes. Used to keep a shift legible — see [shifted]. */
    fun distanceTo(other: Rule): Int =
        (if (shape != other.shape) 1 else 0) +
            (if (colour != other.colour) 1 else 0) +
            (if (hollow != other.hollow) 1 else 0)

    /** "SOLID CYAN CIRCLES" — flashed when the rule moves, and shown in the HUD. */
    val label: String
        get() {
            val parts = ArrayList<String>(3)
            parts += if (hollow) "HOLLOW" else "SOLID"
            parts += colour.name.uppercase()
            parts += shape.name.uppercase() + "S"
            return parts.joinToString(" ")
        }

    companion object {
        /**
         * The next instruction.
         *
         * One attribute moves at a time — colour, or shape, or fill — never all three. A total
         * change is not a ruleshift, it is a new game: the user stops set-shifting and starts
         * re-learning, which is a different (and much cheaper) cognitive operation. Varying a
         * single feature is what forces the inhibition of the rule that was correct four
         * seconds ago.
         */
        /**
         * The next instruction.
         *
         * TWO attributes move — never one, never three.
         *
         * One attribute was the original rule, and it looked repetitive for a reason: the Go shape
         * is drawn in the rule's own shape, colour AND fill, so a colour-only shift leaves the
         * arena full of the same hollow triangle in a new colour, and a shape-only shift does the
         * same in reverse. Moving two means every single shift is visible in the silhouette, the
         * fill, or both — the round walks hollow triangle → solid square → hollow circle instead
         * of repainting one shape four times.
         *
         * Three is not a shift at all: it is a new game, and the player stops set-shifting and
         * starts re-learning, which is a different and much cheaper cognitive operation.
         */
        fun shifted(from: Rule, rng: Random): Rule {
            val otherColour = StimColour.entries.filter { it != from.colour }.random(rng)
            val otherShape = ShapeKind.entries.filter { it != from.shape }.random(rng)
            return when (rng.nextInt(3)) {
                0 -> from.copy(colour = otherColour, shape = otherShape)
                1 -> from.copy(colour = otherColour, hollow = !from.hollow)
                else -> from.copy(shape = otherShape, hollow = !from.hollow)
            }
        }
    }
}

/* -------------------------------------------------------------------------------- targets */

/**
 * One shape in flight.
 *
 * This is the object the whole game loop moves, copies and expires, so it holds plain values
 * and precomputed pixels — no dp, no density lookups, no colour objects. Anything that would
 * require a `Density` at draw time was resolved once, at spawn time, in [Arena].
 */
data class Target(
    val id: Int,
    val stimulus: Stimulus,
    /** Resolved at spawn: the rule may shift again before this target dies. */
    val isGo: Boolean,
    val xPx: Float,
    val yPx: Float,
    /** Visual radius at spawn, in px. */
    val radiusPx: Float,
    /**
     * The generous tap radius, in px — 64dp across, regardless of how small the shape gets.
     * Sweaty thumbs and one-handed reaches are the design constraint, so the *logic* is
     * kinder than the *visual*. Precision is still trained, because the score is graded on
     * distance to the centre, not on whether the tap landed.
     */
    val hitRadiusPx: Float,
    val spawnNanos: Long,
    val lifespanNanos: Long
) {

    /** 0f at spawn, 1f at expiry. */
    fun progressAt(nowNanos: Long): Float {
        if (lifespanNanos <= 0L) return 1f
        return ((nowNanos - spawnNanos).toFloat() / lifespanNanos.toFloat()).coerceIn(0f, 1f)
    }

    fun isExpiredAt(nowNanos: Long): Boolean = nowNanos - spawnNanos >= lifespanNanos

    /**
     * The shape shrinks as it ages. This is a *timing cue*, not a difficulty knob: the shrink
     * is small (to 90% of spawn size) and the tap target does not change with it, so a target
     * never becomes unfairly small to hit — it only becomes visibly urgent.
     */
    fun visualRadiusAt(nowNanos: Long): Float =
        radiusPx * (1f - (1f - SHRINK_FLOOR) * progressAt(nowNanos))

    /** Full opacity until [FADE_FROM], then dims. The fade is the "this is about to go" cue. */
    fun alphaAt(nowNanos: Long): Float {
        val p = progressAt(nowNanos)
        if (p <= FADE_FROM) return 1f
        return 1f - 0.55f * ((p - FADE_FROM) / (1f - FADE_FROM))
    }

    fun distanceTo(x: Float, y: Float): Float = hypot(x - xPx, y - yPx)

    /** True when a tap at this point is close enough to count as an attempt at this target. */
    fun catches(x: Float, y: Float): Boolean = distanceTo(x, y) <= hitRadiusPx

    /**
     * Where the tap landed relative to the visible shape: 0f dead centre, 1f exactly on the
     * rim, >1f inside the graceful slop ring but outside the shape. This one number is the
     * entire precision-grading input.
     */
    fun offsetRatioAt(nowNanos: Long, x: Float, y: Float): Float =
        distanceTo(x, y) / visualRadiusAt(nowNanos).coerceAtLeast(1f)

    companion object {
        /** How small a target gets at the very end of its life. */
        const val SHRINK_FLOOR = 0.90f

        /** Fraction of the lifespan after which the fade starts. */
        const val FADE_FROM = 0.70f
    }
}

/* ------------------------------------------------------------------------------ judgements */

/**
 * The six things that can happen in a trial.
 *
 * [Omission] is the only one the player does nothing to cause, and it is the reason the game
 * cannot be beaten by waiting: a Go that expires untapped costs the streak exactly like a
 * false alarm does.
 */
enum class Judgement {
    /** Dead centre: full points, crisp click. */
    Bullseye,

    /** Inside the shape, off centre: partial points, softer click. */
    Edge,

    /** Inside the generous slop ring but outside the shape: minimum points, streak survives. */
    Graze,

    /** A No-Go was tapped. The error this game exists to train away. */
    FalseAlarm,

    /** Empty space was tapped. Not fatal, but it must cost something, or spraying works. */
    Whiff,

    /** A Go expired untapped. */
    Omission
}

/**
 * What the input layer gets back from a tap.
 *
 * Returned rather than read from state so that Step 4 can fire haptics from the *outcome*
 * without inspecting the frame, and so the arithmetic of the touch timestamp stays in one
 * place.
 */
data class TapOutcome(
    val judgement: Judgement,
    val xPx: Float,
    val yPx: Float,
    val points: Int,
    /**
     * Touch time minus spawn time, in nanoseconds. Null when there was nothing to react to.
     *
     * This is real reaction time only because the touch time is taken from the hardware event
     * (`MotionEvent.getEventTimeNanos` / `PointerInputChange.uptimeMillis`), not from the
     * moment Compose got round to handling the gesture. See Step 4.
     */
    val reactionNanos: Long?
)

/**
 * How the score is computed. Pure functions, so the trade-offs are pinned down by tests rather
 * than by feel: precision pays more than speed, speed pays more than nothing, and a long
 * streak is worth chasing but never worth a false alarm.
 */
object SynapseScoring {

    /** Empty space. Enough to make spraying self-defeating, not enough to end a run. */
    const val WHIFF_PENALTY = 2

    /** Letting a Go expire. Cheaper than a false alarm, but not by much. */
    const val OMISSION_PENALTY = 4

    /** Tapping a No-Go — the error the game exists to train away. Scales with the tier. */
    fun falseAlarmPenalty(tier: Int): Int = 6 + 2 * tier

    /**
     * Points for a hit.
     *
     * `base` grows with the tier so later, harder trials are worth more. `precision` is the
     * hand-eye axis: dead centre pays 1.6x, the rim pays 0.6x, the graceful slop ring pays
     * almost nothing. `speed` is the reaction-time axis, worth up to 1.8x for an instant
     * response, which is what stops the player from trading all their time for accuracy.
     * `streak` multiplies up to 1.4x, which makes a long clean run the thing worth protecting.
     */
    fun hit(
        judgement: Judgement,
        offsetRatio: Float,
        reactionNanos: Long,
        lifespanNanos: Long,
        tier: Int,
        streak: Int
    ): Int {
        if (judgement != Judgement.Bullseye && judgement != Judgement.Edge && judgement != Judgement.Graze) {
            return 0
        }

        val base = 10f * (tier + 1)

        val precision = when (judgement) {
            Judgement.Bullseye -> 1.6f
            // 1.6x at the bullseye edge, decaying to 0.6x at the rim.
            Judgement.Edge -> 1.6f - 1.0f * (((offsetRatio - BULLSEYE_RATIO) / (1f - BULLSEYE_RATIO)).coerceIn(0f, 1f))
            else -> 0.15f
        }

        val reactionFraction = (reactionNanos.toFloat() / lifespanNanos.toFloat()).coerceIn(0f, 1f)
        val speed = 1f + 0.8f * (1f - reactionFraction)

        val streakMultiplier = 1f + 0.02f * streak.coerceAtMost(20)

        return (base * precision * speed * streakMultiplier).roundToInt()
    }

    /**
     * The tier a streak has earned. Used with "never go down without a mistake".
     *
     * The first step is early on purpose: four clean answers is enough to prove the rule is being
     * held, and waiting until six made the opening rung drag. The top rung is at twelve rather than
     * fifteen for the same reason — a good player should spend most of the round on the hard tier,
     * not queuing for it.
     */
    fun tierFor(streak: Int): Int = when {
        streak >= 12 -> 2
        streak >= 4 -> 1
        else -> 0
    }
}

/* ------------------------------------------------------------------------------ difficulty */

/**
 * One rung of the adaptive staircase.
 *
 * [diameterDp] is the *visual* size at spawn; the tap radius is always [HITBOX_DIAMETER_DP].
 * [spread] is how far from the centre a target may appear, as a fraction of the way to the
 * edge: 0f is a tight central cluster, 1f uses the whole arena. That number is the divided
 * attention dial — central spawns only require foveal search, edge spawns require the
 * peripheral detection that useful-field-of-view training is about.
 */
data class Difficulty(
    val tier: Int,
    /** Never below the 48dp one-handed floor. */
    val diameterDp: Float,
    val lifespanMs: Long,
    val noGoRate: Float,
    val spread: Float,
    /** How many shapes may be in the air at once. */
    val maxConcurrent: Int,
    /** Gap between spawns. */
    val gapMs: Long
)

/** The 64dp tap slop, every tier, always: 48dp of shape plus 8dp of grace on each side. */
const val HITBOX_DIAMETER_DP = 64f

/** Inner 30% of the radius is a bullseye. */
const val BULLSEYE_RATIO = 0.30f

/* ------------------------------------------------------------------------- the cadence */

/** A session is sized for a rest between sets: a minute and a half, or the rest itself if shorter. */
const val DEFAULT_SESSION_MS = 90_000L

/** How often the rule moves. Short enough that a comfortable rhythm never forms. */
const val RULE_SHIFT_MS = 8_000L

/** The banner that announces a new rule. The arena is empty under it, and taps are ignored. */
const val SHIFT_BANNER_MS = 900L
const val SHIFT_BANNER_NANOS = SHIFT_BANNER_MS * 1_000_000L

/** The opening banner, a touch longer: the thumb is still finding the screen. */
const val OPENING_BANNER_MS = 1_200L

    /**
     * The staircase, three rungs.
     *
 * Sizes are 58 / 52 / 48dp across, never under the 48dp one-handed floor: if a future change
 * wants more difficulty, cut the lifespan again, not the size.
 *
 * These numbers were tuned three times for a player who already games. The opening rung runs on
 * a 380ms cadence with 600ms windows, three shapes in the air and a third of them traps, so the
 * round is at full speed from the first second. The first version opened at 1000ms/900ms and an
 * experienced hand spent the first half minute waiting for the game to start.
 *
 * Multiple shapes are in the air on every rung, which is what keeps more than one silhouette and
 * more than one colour on screen at once — peripheral search, not a single thing to stare at.
 */
val Staircase: List<Difficulty> = listOf(
    Difficulty(tier = 0, diameterDp = 56f, lifespanMs = 600L, noGoRate = 0.35f, spread = 0.90f, maxConcurrent = 3, gapMs = 380L),
    Difficulty(tier = 1, diameterDp = 50f, lifespanMs = 500L, noGoRate = 0.45f, spread = 1.00f, maxConcurrent = 4, gapMs = 330L),
    Difficulty(tier = 2, diameterDp = 48f, lifespanMs = 420L, noGoRate = 0.50f, spread = 1.00f, maxConcurrent = 5, gapMs = 290L)
)

/** A point in arena pixels. Deliberately not a Compose `Offset`: the game core stays UI-free. */
data class Point(val x: Float, val y: Float)

/** The play area, in raw pixels, pinned once per session. */
data class Arena(
    val widthPx: Float,
    val heightPx: Float,
    val density: Float
) {
    /** Half of [HITBOX_DIAMETER_DP], in px. */
    val hitRadiusPx: Float get() = HITBOX_DIAMETER_DP / 2f * density

    /** A visual diameter in dp as a radius in px. */
    fun radiusPx(diameterDp: Float): Float = diameterDp / 2f * density

    fun toPx(dp: Float): Float = dp * density

    val centreX: Float get() = widthPx / 2f
    val centreY: Float get() = heightPx / 2f
}

/* ------------------------------------------------------------------------------- effects */

/**
 * Short-lived visual feedback, carried in the frame so it animates without a coroutine, a
 * timer, or a piece of state of its own.
 *
 * Feedback here is GEOMETRY, never text. The canvas draws shapes and nothing else, so the
 * frame loop never measures a font and never invalidates a composition to say "+12". Numbers
 * belong to the HUD, which is ordinary Compose and is therefore allowed to change slowly.
 */
data class Effect(
    /** What happened. The renderer maps this to a colour, a stroke weight and an easing. */
    val judgement: Judgement,
    val xPx: Float,
    val yPx: Float,
    /** The radius of the shape that was involved, so the flash starts at the right scale. */
    val radiusPx: Float,
    val bornNanos: Long,
    val lifeNanos: Long
) {
    fun progressAt(nowNanos: Long): Float =
        ((nowNanos - bornNanos).toFloat() / lifeNanos.toFloat()).coerceIn(0f, 1f)

    fun isDeadAt(nowNanos: Long): Boolean = nowNanos - bornNanos >= lifeNanos

    /** 1 -> 0: a flash fades out rather than blinking off. */
    fun alphaAt(nowNanos: Long): Float = 1f - progressAt(nowNanos)

    companion object {
        /** A hit flash must be gone before the next shape lands on top of it. */
        const val HIT_LIFE_NANOS = 380_000_000L

        /** An omission flash lives longer: it is telling the player they were too slow. */
        const val MISS_LIFE_NANOS = 650_000_000L

        /** A quiet ripple on empty taps so a slipped thumb gives clear visual feedback. */
        const val WHIFF_LIFE_NANOS = 240_000_000L
    }
}

/* --------------------------------------------------------------------------------- frames */

/**
 * ONE FRAME OF THE GAME — the single hot state object.
 *
 * The ViewModel writes a new one of these per VSYNC tick and the renderer reads it *inside*
 * its draw scope, which is what keeps the composition and layout phases out of the frame
 * loop entirely. Nothing in this class is a State of its own, by design: one writer, one
 * reader, one invalidation.
 *
 * Note what is deliberately NOT here: the phase, the final score and the session totals. Those
 * change a handful of times per game, so they live in separate cold state in the ViewModel
 * where a change may legitimately recompose a screen. Mixing the two would drag the 120Hz
 * values through the composition on every hit.
 */
data class SynapseFrame(
    /** The frame clock reading this frame was built from. */
    val clockNanos: Long = 0L,
    /** Zero until the first tick after start: the timelines are pinned to the frame clock. */
    val startedAtNanos: Long = 0L,
    val endsAtNanos: Long = 0L,
    val tier: Int = 0,
    val rule: Rule = Rule(ShapeKind.Circle, StimColour.Cyan, hollow = false),
    /** Non-zero while the rule banner is up. The arena is empty underneath it. */
    val bannerUntilNanos: Long = 0L,
    val targets: List<Target> = emptyList(),
    val effects: List<Effect> = emptyList(),
    val score: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val hits: Int = 0,
    val misses: Int = 0,
    val falseAlarms: Int = 0,
    val rejects: Int = 0,
    /** Taps on empty space. The impulsivity tell: high means the thumb outran the eye. */
    val whiffs: Int = 0,
    /** Running totals so the HUD can show mean reaction time without keeping a list. */
    val reactionSumNanos: Long = 0L,
    val hitsForReaction: Int = 0,
    val bestReactionNanos: Long = 0L,
    val nextSpawnAtNanos: Long = 0L,
    val nextShiftAtNanos: Long = 0L,
    val nextId: Int = 1,
    /** The judgement of the most recent tap, for the flash on the HUD. */
    val lastJudgement: Judgement? = null
) {

    val difficulty: Difficulty get() = Staircase[tier.coerceIn(Staircase.indices)]

    val bannerUp: Boolean get() = bannerUntilNanos != 0L

    fun bannerProgressAt(nowNanos: Long): Float =
        if (bannerUntilNanos == 0L) 1f
        else (1f - (bannerUntilNanos - nowNanos).toFloat() / SHIFT_BANNER_NANOS).coerceIn(0f, 1f)

    val meanReactionNanos: Long
        get() = if (hitsForReaction == 0) 0L else reactionSumNanos / hitsForReaction

    val elapsedMs: Long get() = ((clockNanos - startedAtNanos).coerceAtLeast(0L)) / 1_000_000L

    val remainingMs: Long get() = ((endsAtNanos - clockNanos).coerceAtLeast(0L)) / 1_000_000L
}

/** A session summary. Written once, when the game ends. */
data class SynapseResult(
    val score: Int,
    val hits: Int,
    /** Go shapes that expired untapped. The literature's term, so the metric uses it too. */
    val omissions: Int,
    val falseAlarms: Int,
    val rejects: Int,
    /** Taps on empty space, reported because it is the cleanest measure of impulsivity. */
    val whiffs: Int = 0,
    val bestStreak: Int,
    val peakTier: Int,
    val meanReactionNanos: Long,
    val bestReactionNanos: Long,
    /** Standard deviation of reaction time: attention *stability*, not just speed. */
    val reactionSpreadNanos: Long,
    val playedMs: Long,
    val endedBy: EndReason
) {
    /** Go trials that were answered. */
    val goTrials: Int get() = hits + omissions

    /** No-Go trials that were answered correctly. */
    val noGoTrials: Int get() = rejects + falseAlarms

    /** Hits over every answered trial: `hits / (hits + omissions + false alarms)`. */
    val accuracy: Float
        get() {
            val total = hits + omissions + falseAlarms
            return if (total == 0) 0f else hits.toFloat() / total
        }

    /**
     * Correct restraint on the No-Go trials: `correct rejections / total No-Go trials`.
     *
     * This is the number the game is really about. A player who taps everything has perfect
     * speed and a terrible inhibition rate; the whole point of a Go/No-Go task is that those
     * two come apart.
     */
    val inhibitionRate: Float
        get() = if (noGoTrials == 0) 1f else rejects.toFloat() / noGoTrials

    /*
     * Millisecond views. The engine keeps nanoseconds because a reaction time of 412ms and one
     * of 412.8ms are different measurements; the summary speaks in milliseconds because that is
     * what a human reads.
     */

    val meanReactionTimeMs: Long get() = meanReactionNanos / 1_000_000L

    val bestReactionTimeMs: Long get() = bestReactionNanos / 1_000_000L

    /** How much the reaction times wander. Rising fatigue shows up here before it shows up
     *  in the mean. */
    val rtStandardDeviationMs: Long get() = reactionSpreadNanos / 1_000_000L
}

enum class EndReason {
    /** The clock ran out. */
    TimeUp,

    /** The rest timer finished underneath us — back to work. */
    RestOver,

    /** The user bailed. */
    Quit
}
