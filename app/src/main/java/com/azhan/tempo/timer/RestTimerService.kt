package com.azhan.tempo.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.azhan.tempo.MainActivity
import com.azhan.tempo.R
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that owns the rest countdown.
 *
 * Why a service: the countdown must keep running (and the alarm must still fire) while the
 * app is backgrounded, the screen is off, or the user has switched to Spotify. A
 * ViewModel-scoped coroutine would be cancelled the moment the Activity is destroyed.
 *
 * Why elapsedRealtime: `delay()` accumulation drifts and stops when the process is
 * frozen. We store the absolute elapsed-realtime instant the rest ends and derive
 * everything from that. Pausing stores the remaining millis instead.
 *
 * The ongoing notification uses a system chronometer (setUsesChronometer +
 * setChronometerCountDown) so the OS renders the countdown and we never have to push a
 * notification update every second.
 */
class RestTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null

    private lateinit var vibrator: Vibrator
    private lateinit var notifications: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private val alarmAudio = TempoAlarmAudio()
    private val prefs by lazy { Prefs(applicationContext) }

    private var sessionId: Long = -1L
    private var sessionStartedAt: Long = 0L
    private var totalMs: Long = 0L
    private var endAtElapsed: Long = 0L
    private var pausedRemainingMs: Long = 0L
    private var paused = false
    private var finished = false
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        vibrator = resolveVibrator()
        notifications = getSystemService(NotificationManager::class.java)
        createNotificationChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        // Every path except ACTION_START may arrive via startForegroundService() while the
        // service is not actually running (stale notification tap). The platform requires
        // startForeground() within 5s in that case, so satisfy it and bail out.
        if (action != ACTION_START && !isForeground) {
            startForeground(NOTIF_ID, buildIdleNotification())
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_START -> start(
                sessionId = intent?.getLongExtra(EXTRA_SESSION, -1L) ?: -1L,
                sessionStartedAt = intent?.getLongExtra(EXTRA_SESSION_START, 0L) ?: 0L,
                durationMs = intent?.getLongExtra(EXTRA_DURATION, 60_000L) ?: 60_000L
            )
            ACTION_ADD -> addTime(intent?.getLongExtra(EXTRA_DELTA, 30_000L) ?: 30_000L)
            ACTION_PAUSE -> pauseCountdown()
            ACTION_RESUME -> resumeCountdown()
            ACTION_RESET -> restartCountdown()
            ACTION_ARM -> armCountdown(
                intent?.getLongExtra(EXTRA_DURATION, 0L) ?: 0L
            )
            ACTION_SKIP -> {
                silenceAlarm()
                clearState()
                stopSelf()
            }
            ACTION_SILENCE -> {
                silenceAlarm()
                clearState()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ticker?.cancel()
        ticker = null
        alarmAudio.stop()
        runCatching { vibrator.cancel() }
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    // --------------------------------------------------------------- lifecycle

    private fun start(sessionId: Long, sessionStartedAt: Long, durationMs: Long) {
        this.sessionId = sessionId
        this.sessionStartedAt = sessionStartedAt
        totalMs = durationMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        endAtElapsed = SystemClock.elapsedRealtime() + totalMs
        paused = false
        finished = false
        pausedRemainingMs = 0L

        alarmAudio.stop()
        runCatching { vibrator.cancel() }
        acquireWakeLock(totalMs + WAKE_LOCK_GRACE_MS)
        isForeground = true
        startForeground(NOTIF_ID, buildRunningNotification())
        publish()
        startTicker()
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (paused || finished) continue
                val remaining = endAtElapsed - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    publish(remainingOverride = 0L)
                    finishRest()
                    break
                }
                publish(remainingOverride = remaining)
            }
        }
    }

    private fun addTime(deltaMs: Long) {
        if (finished) return
        if (paused) {
            pausedRemainingMs = (pausedRemainingMs + deltaMs).coerceAtLeast(0L)
            totalMs = (totalMs + deltaMs).coerceAtLeast(pausedRemainingMs).coerceAtLeast(1_000L)
        } else {
            // Extend from *now* if the countdown already elapsed, otherwise from the end.
            val now = SystemClock.elapsedRealtime()
            val base = if (endAtElapsed < now) now else endAtElapsed
            endAtElapsed = base + deltaMs
            totalMs = (totalMs + deltaMs).coerceAtLeast(1_000L)
            acquireWakeLock((endAtElapsed - now).coerceAtLeast(0L) + WAKE_LOCK_GRACE_MS)
        }
        publish()
        refreshRunningNotification()
    }

    private fun pauseCountdown() {
        if (finished || paused) return
        pausedRemainingMs = (endAtElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        paused = true
        ticker?.cancel()
        releaseWakeLock()
        publish()
        refreshRunningNotification()
    }

    private fun resumeCountdown() {
        if (finished || !paused) return
        endAtElapsed = SystemClock.elapsedRealtime() + pausedRemainingMs
        totalMs = totalMs.coerceAtLeast(pausedRemainingMs)
        paused = false
        acquireWakeLock(pausedRemainingMs + WAKE_LOCK_GRACE_MS)
        publish()
        refreshRunningNotification()
        startTicker()
    }

    /**
     * Reset: back to the top of the rest, but *not* running. The countdown only moves once
     * the play button is pressed. Also the way out of a finished/ringing rest — the alarm is
     * silenced first so the buzz stops the instant the user taps reset.
     */
    private fun restartCountdown() {
        if (totalMs <= 0L) {
            silenceAlarm()
            clearState()
            stopSelf()
            return
        }
        armCountdown(totalMs)
    }

    /**
     * Loads [durationMs] into the timer and holds it, paused, at the top of the countdown.
     * The user's next tap is a play — this is what makes the pause-and-edit flow work.
     */
    private fun armCountdown(durationMs: Long) {
        if (!isForeground) return

        alarmAudio.stop()
        runCatching { vibrator.cancel() }
        releaseWakeLock()
        ticker?.cancel()
        ticker = null

        finished = false
        paused = true
        totalMs = (if (durationMs > 0L) durationMs else totalMs)
            .coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        pausedRemainingMs = totalMs
        endAtElapsed = SystemClock.elapsedRealtime() + totalMs

        publish()
        refreshRunningNotification()
    }

    /**
     * Rest is over: play the configured sound and/or vibration alerts (repeating if
     * insistentAlarm is on, once otherwise), and post the alarm notification with a
     * full-screen intent that takes over the lock screen.
     */
    private suspend fun finishRest() {
        finished = true
        paused = false

        val settings = runCatching { prefs.current() }.getOrDefault(com.azhan.tempo.data.TempoPrefs())

        if (settings.timerVibrate) {
            startAlarmVibration(insistent = settings.insistentAlarm)
        }
        if (settings.timerSound) {
            alarmAudio.start(
                context = this,
                soundUri = settings.timerSoundUri,
                insistent = settings.insistentAlarm
            )
        }

        // A finished rest IS a completed set. Counting it here means it still happens when
        // the app is backgrounded or was killed behind the timer — the user never has to
        // press anything, and the dashboard follows along through the database.
        recordCompletedSet()

        // Re-publish so the UI learns which session the set landed on.
        publish()

        val alarm = buildAlarmNotification()
        if (isForeground) {
            // Re-post as the foreground notification so the service is not killed while the
            // alarm is still ringing.
            startForeground(NOTIF_ID, alarm)
        } else {
            notifications.notify(NOTIF_ID, alarm)
        }
        releaseWakeLock()
    }

    /** Writes the completed set to the database and adopts the session it landed on. */
    private suspend fun recordCompletedSet() {
        val app = applicationContext as? com.azhan.tempo.TempoApp ?: return
        val id = runCatching { app.container.repository.recordCompletedSet(sessionId) }
            .getOrNull()
            ?: return
        sessionId = id
    }

    private fun silenceAlarm() {
        alarmAudio.stop()
        runCatching { vibrator.cancel() }
        releaseWakeLock()
        ticker?.cancel()
        ticker = null
        finished = false
        paused = false
    }

    private fun clearState() {
        RestTimer.clear()
        releaseWakeLock()
        if (isForeground) {
            isForeground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    // ------------------------------------------------------------- wake lock

    private fun acquireWakeLock(timeoutMs: Long) {
        runCatching {
            val existing = wakeLock
            if (existing != null && existing.isHeld) {
                existing.release()
            }
            val pm = getSystemService(PowerManager::class.java) ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Tempo:RestTimer").apply {
                setReferenceCounted(false)
            }
            wl.acquire(timeoutMs.coerceIn(5_000L, MAX_DURATION_MS + WAKE_LOCK_GRACE_MS))
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
            wakeLock = null
        }
    }

    // ------------------------------------------------------------- alarm alerts

    /**
     * Alarm vibration using ALARM usage attributes so DND / touch-haptic toggles do not
     * suppress a timer the user explicitly enabled.
     *
     * When [insistent] is true, repeats indefinitely until silenced. Otherwise plays one
     * clear three-pulse pattern.
     */
    @Suppress("DEPRECATION")
    private fun startAlarmVibration(insistent: Boolean) {
        if (!vibrator.hasVibrator()) return
        val effect = if (insistent) {
            VibrationEffect.createWaveform(longArrayOf(0L, 550L, 320L, 550L, 320L, 900L, 450L), 0)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0L, 260L, 140L, 260L, 140L, 420L), -1)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                vibrator.vibrate(effect, attrs)
            }
        }
    }

    // ------------------------------------------------------------ notification

    private fun publish(remainingOverride: Long? = null) {
        val remaining = remainingOverride
            ?: if (paused) pausedRemainingMs
            else (endAtElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        RestTimer.set(
            RestTimer.State(
                active = true,
                paused = paused,
                finished = finished,
                totalMs = totalMs,
                remainingMs = remaining.coerceAtLeast(0L),
                sessionId = sessionId,
                sessionStartedAt = sessionStartedAt
            )
        )
    }

    private fun remainingNow(): Long =
        if (paused) pausedRemainingMs else (endAtElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    private fun refreshRunningNotification() {
        if (!isForeground) return
        runCatching { notifications.notify(NOTIF_ID, buildRunningNotification()) }
    }

    /**
     * The ongoing rest notification.
     *
     * Shaped for Android's Live Updates: ongoing, titled, a BigText style (no custom
     * RemoteViews), silent, low importance and never colorized. A running rest uses the
     * system chronometer so the status-bar pill ticks the countdown by itself; a paused one
     * leans on its `when` time instead, because a stopped chronometer reads as broken.
     *
     * The three actions make the expanded card a remote control for the timer, so there is
     * no need to open the app to pause, add time or stop.
     */
    private fun buildRunningNotification(): Notification {
        val pausedNow = paused
        val remaining = remainingNow()

        val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_tempo_timer)
            // Android 16's hasPromotableCharacteristics() wants an ongoing, titled, big-text
            // notification that is ALSO colorized. Without this pair the system reports the
            // notification as unpromotable and no status-bar chip is ever offered.
            .setColor(ContextCompat.getColor(this, R.color.tempo_accent))
            .setColorized(true)
            .setContentTitle(if (pausedNow) "Rest paused" else "Resting")
            // Just the number. The live countdown is the system chronometer sitting next to
            // the app name, so repeating "left of 4:00" here was both wrong and noisy.
            .setContentText(Fmt.countdown(remaining))
            .setStyle(NotificationCompat.BigTextStyle())
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (pausedNow) {
            // A stopped chronometer is a lie; the countdown rides on the when time instead.
            builder.setUsesChronometer(false)
            builder.setShowWhen(true)
            builder.setWhen(System.currentTimeMillis() + remaining)
        } else {
            // Let the system render the countdown — including in the status bar pill.
            builder.setUsesChronometer(true)
            builder.setChronometerCountDown(true)
            builder.setShowWhen(true)
            builder.setWhen(System.currentTimeMillis() + remaining)
        }

        builder.addAction(0, "+30s", serviceAction(ACTION_ADD, REQ_ADD, 30_000L))
        builder.addAction(
            0,
            if (pausedNow) "Resume" else "Pause",
            serviceAction(if (pausedNow) ACTION_RESUME else ACTION_PAUSE, REQ_PAUSE)
        )
        builder.addAction(0, "Stop", serviceAction(ACTION_SKIP, REQ_SKIP))

        val notification = builder.build()
        if (LiveUpdates.supported) {
            Log.i(
                TAG,
                "rest notification promotable=" +
                    LiveUpdates.hasPromotableCharacteristics(notification)
            )
        }
        return notification
    }

    private fun buildAlarmNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_tempo_timer)
            .setContentTitle("Rest complete")
            .setContentText("Time for the next set.")
            .setContentIntent(openAppIntent())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setColor(ContextCompat.getColor(this, R.color.tempo_accent))
            .setFullScreenIntent(alarmActivityIntent(), true)
            .addAction(0, "I'M BACK", serviceAction(ACTION_SILENCE, REQ_SILENCE))
            .addAction(0, "Skip", serviceAction(ACTION_SKIP, REQ_SKIP))
            .build()

    /** Minimal notification used only to satisfy the 5s startForeground contract. */
    private fun buildIdleNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_tempo_timer)
            .setContentTitle("Tempo")
            .setOngoing(true)
            .setSilent(true)
            .build()

    private fun serviceAction(action: String, requestCode: Int, delta: Long = 0L): PendingIntent {
        val intent = Intent(this, RestTimerService::class.java).setAction(action)
        if (delta != 0L) intent.putExtra(EXTRA_DELTA, delta)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Tapping either notification must land the user on the timer screen — not merely on the
     * home screen, where a ringing alarm used to have no way of being stopped.
     */
    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_OPEN_FOCUS, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun alarmActivityIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            REQ_ALARM_ACTIVITY,
            Intent(this, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun createNotificationChannels() {
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            getString(R.string.rest_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.rest_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        // Remove legacy alarm channel whose baked-in sound/vibration bypassed Tempo settings.
        runCatching { notifications.deleteNotificationChannel(LEGACY_CHANNEL_ALARM) }

        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            getString(R.string.alarm_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.alarm_channel_desc)
            setShowBadge(true)
            // Sound and vibration are controlled explicitly by Tempo Settings in code.
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        notifications.createNotificationChannels(listOf(ongoing, alarm))
    }

    @Suppress("DEPRECATION")
    private fun resolveVibrator(): Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    companion object {
        private const val TAG = "TempoTimer"
        private const val TICK_MS = 100L

        /** Rests are clamped to these, both on the way in and on the way out. */
        private const val MIN_DURATION_MS = 5_000L
        private const val MAX_DURATION_MS = 60L * 60L * 1000L
        private const val WAKE_LOCK_GRACE_MS = 15_000L

        private const val NOTIF_ID = 4101
        private const val CHANNEL_ONGOING = "tempo_rest"
        private const val LEGACY_CHANNEL_ALARM = "tempo_alarm"
        private const val CHANNEL_ALARM = "tempo_alarm_v2"

        private const val REQ_PAUSE = 21
        private const val REQ_SKIP = 22
        private const val REQ_ADD = 23
        private const val REQ_SILENCE = 24
        private const val REQ_OPEN_APP = 25
        private const val REQ_ALARM_ACTIVITY = 26
        private const val REQ_RESET = 27
        private const val REQ_ARM = 28

        const val ACTION_START = "com.azhan.tempo.action.REST_START"
        const val ACTION_ADD = "com.azhan.tempo.action.REST_ADD"
        const val ACTION_PAUSE = "com.azhan.tempo.action.REST_PAUSE"
        const val ACTION_RESUME = "com.azhan.tempo.action.REST_RESUME"
        const val ACTION_SKIP = "com.azhan.tempo.action.REST_SKIP"
        const val ACTION_SILENCE = "com.azhan.tempo.action.REST_SILENCE"
        const val ACTION_RESET = "com.azhan.tempo.action.REST_RESET"
        const val ACTION_ARM = "com.azhan.tempo.action.REST_ARM"

        /** Set by the notifications so MainActivity knows to surface the timer screen. */
        const val EXTRA_OPEN_FOCUS = "extra_open_focus"

        private const val EXTRA_SESSION = "extra_session"
        private const val EXTRA_SESSION_START = "extra_session_start"
        private const val EXTRA_DURATION = "extra_duration"
        private const val EXTRA_DELTA = "extra_delta"

        /** Begin a rest. Always called from a visible screen, so a background start is legal. */
        fun start(context: Context, sessionId: Long, durationMs: Long, sessionStartedAt: Long) {
            val intent = Intent(context, RestTimerService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_SESSION, sessionId)
                .putExtra(EXTRA_SESSION_START, sessionStartedAt)
                .putExtra(EXTRA_DURATION, durationMs)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun addTime(context: Context, deltaMs: Long) =
            send(context, ACTION_ADD) { it.putExtra(EXTRA_DELTA, deltaMs) }

        fun pause(context: Context) = send(context, ACTION_PAUSE) {}

        fun resume(context: Context) = send(context, ACTION_RESUME) {}

        /** Restart the countdown from the top. Silences a ringing alarm too. */
        fun reset(context: Context) = send(context, ACTION_RESET) {}

        /**
         * Load a duration into a timer that is already on screen and hold it, paused.
         * Used by "tap the time to change it" — nothing starts until play is pressed.
         */
        fun arm(context: Context, durationMs: Long) = send(context, ACTION_ARM) {
            it.putExtra(EXTRA_DURATION, durationMs)
        }

        fun skip(context: Context) = send(context, ACTION_SKIP) {}

        /** Stops the alarm loop and dismisses the ongoing notification. Safe to call twice. */
        fun silence(context: Context) = send(context, ACTION_SILENCE) {}

        private inline fun send(context: Context, action: String, configure: (Intent) -> Unit) {
            val intent = Intent(context, RestTimerService::class.java).setAction(action)
            configure(intent)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
