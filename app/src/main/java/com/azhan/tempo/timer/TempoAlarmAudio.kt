package com.azhan.tempo.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Plays and stops the rest-complete audio alert cleanly.
 *
 * Supports two sources:
 *  - Built-in "Tempo Chime" (default when [soundUri] is null): a crisp, studio-tuned
 *    four-note ascending harmonic chime synthesized straight to 16-bit PCM in memory, with
 *    zero external media dependencies.
 *  - Any user-selected system ringtone/alarm or local audio file/song URI.
 *
 * Uses [AudioAttributes.USAGE_ALARM] with transient ducking audio focus so the alert cuts
 * cleanly over Spotify without pausing or killing workout music, and respects the user's
 * Settings toggle even when the phone's ringer is on vibrate.
 */
class TempoAlarmAudio {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()

    private var playJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    /** Starts the rest-complete sound. Safe to call repeatedly; stops any previous sound first. */
    fun start(
        context: Context,
        soundUri: String?,
        insistent: Boolean,
        onComplete: (() -> Unit)? = null
    ) {
        stop()
        val appContext = context.applicationContext
        val am = appContext.getSystemService(AudioManager::class.java)
        requestDuckingFocus(am)

        val uri = soundUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri != null && tryStartCustomUri(appContext, uri, insistent, onComplete)) {
            return
        }

        startBuiltInChime(insistent, onComplete)
    }

    /** Short one-shot preview used by the Settings screen. */
    fun preview(context: Context, soundUri: String?, onComplete: () -> Unit = {}) {
        start(context = context, soundUri = soundUri, insistent = false, onComplete = onComplete)
    }

    /** Immediately silences any active chime or custom sound and releases audio focus. */
    fun stop() {
        val jobToCancel: Job?
        val mpToRelease: MediaPlayer?
        val trackToRelease: AudioTrack?
        val amToAbandon: AudioManager?
        val reqToAbandon: AudioFocusRequest?

        synchronized(lock) {
            jobToCancel = playJob
            playJob = null
            mpToRelease = mediaPlayer
            mediaPlayer = null
            trackToRelease = audioTrack
            audioTrack = null
            amToAbandon = audioManager
            audioManager = null
            reqToAbandon = focusRequest
            focusRequest = null
        }

        jobToCancel?.cancel()
        runCatching {
            mpToRelease?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        runCatching {
            trackToRelease?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
                track.release()
            }
        }
        if (amToAbandon != null && reqToAbandon != null) {
            runCatching { amToAbandon.abandonAudioFocusRequest(reqToAbandon) }
        }
    }

    private fun tryStartCustomUri(
        context: Context,
        uri: Uri,
        insistent: Boolean,
        onComplete: (() -> Unit)?
    ): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, uri)
                isLooping = insistent
                prepare()
            }
        }.getOrNull() ?: return false

        synchronized(lock) {
            mediaPlayer = player
        }

        player.setOnCompletionListener {
            if (!insistent) {
                stop()
                onComplete?.invoke()
            }
        }
        player.setOnErrorListener { _, _, _ ->
            stop()
            startBuiltInChime(insistent, onComplete)
            true
        }

        val started = runCatching { player.start() }.isSuccess
        if (!started) {
            stop()
            return false
        }

        // Guard against an unattended phone looping forever (3 min max) or a full-length
        // song playing indefinitely when insistent mode is OFF (15 s cap).
        val capMs = if (insistent) MAX_INSISTENT_MS else MAX_SINGLE_SONG_MS
        val capJob = scope.launch {
            delay(capMs)
            stop()
            onComplete?.invoke()
        }
        synchronized(lock) {
            playJob = capJob
        }
        return true
    }

    private fun startBuiltInChime(insistent: Boolean, onComplete: (() -> Unit)?) {
        val pcm = CHIME_PCM
        val job = scope.launch {
            val startedAt = System.currentTimeMillis()
            do {
                playPcmOnce(pcm)
                if (!insistent || !isActive) break
                delay(CHIME_REPEAT_GAP_MS)
            } while (isActive && System.currentTimeMillis() - startedAt < MAX_INSISTENT_MS)

            if (isActive) {
                stop()
                onComplete?.invoke()
            }
        }
        synchronized(lock) {
            playJob = job
        }
    }

    private suspend fun playPcmOnce(pcm: ShortArray) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val bytes = pcm.size * 2
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(bytes)
                .build()
        }.getOrNull() ?: return

        synchronized(lock) {
            audioTrack?.let { old ->
                runCatching { old.release() }
            }
            audioTrack = track
        }

        runCatching {
            track.write(pcm, 0, pcm.size)
            track.play()
        }

        val durationMs = (pcm.size * 1000L) / SAMPLE_RATE
        delay(durationMs + 60L)

        synchronized(lock) {
            if (audioTrack === track) audioTrack = null
        }
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.release()
        }
    }

    private fun requestDuckingFocus(am: AudioManager?) {
        if (am == null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
        runCatching { am.requestAudioFocus(req) }
        synchronized(lock) {
            audioManager = am
            focusRequest = req
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val CHIME_REPEAT_GAP_MS = 1_450L
        private const val MAX_SINGLE_SONG_MS = 15_000L
        private const val MAX_INSISTENT_MS = 3L * 60L * 1000L

        /**
         * Lazily synthesized warm ascending chime (C5 -> E5 -> G5 -> C6) with subtle 2nd
         * and 3rd bell harmonics and smooth attack/decay envelopes. Zero pops, crisp over
         * both phone speakers and gym headphones.
         */
        private val CHIME_PCM: ShortArray by lazy { synthesizeChime() }

        private fun synthesizeChime(): ShortArray {
            val totalSeconds = 1.28
            val count = (SAMPLE_RATE * totalSeconds).toInt()
            val mix = DoubleArray(count)

            // Four notes: C5, E5, G5, C6
            val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
            val offsets = doubleArrayOf(0.00, 0.13, 0.26, 0.40)
            val weights = doubleArrayOf(0.85, 0.90, 0.95, 1.00)
            val decays = doubleArrayOf(5.8, 5.4, 5.0, 3.6)

            for (n in notes.indices) {
                val freq = notes[n]
                val startSample = (offsets[n] * SAMPLE_RATE).toInt()
                val weight = weights[n]
                val decay = decays[n]

                for (i in startSample until count) {
                    val t = (i - startSample).toDouble() / SAMPLE_RATE
                    // 8ms smooth cosine attack to eliminate click transients.
                    val attack = if (t < 0.008) t / 0.008 else 1.0
                    val env = attack * exp(-decay * t)
                    if (env < 0.0004) break

                    val fundamental = sin(2.0 * PI * freq * t)
                    val harmonic2 = 0.28 * sin(2.0 * PI * freq * 2.0 * t) * exp(-2.5 * t)
                    val harmonic3 = 0.08 * sin(2.0 * PI * freq * 3.0 * t) * exp(-5.0 * t)
                    mix[i] += weight * env * (fundamental + harmonic2 + harmonic3)
                }
            }

            // Normalize cleanly to ~82% headroom so it is loud and clear with zero clipping.
            var peak = 0.001
            for (v in mix) {
                val a = kotlin.math.abs(v)
                if (a > peak) peak = a
            }
            val gain = (Short.MAX_VALUE * 0.82) / peak
            return ShortArray(count) { i ->
                (mix[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }
}
