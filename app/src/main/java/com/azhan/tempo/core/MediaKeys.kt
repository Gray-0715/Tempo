package com.azhan.tempo.core

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Spotify control without the Spotify SDK.
 *
 * We simply inject the platform media key events into the audio stack. Whatever the
 * system considers the current media session (Spotify, YouTube Music, a podcast app)
 * will respond. No auth, no permissions, no SDK, and it keeps working when we are not
 * the foreground app.
 */
object MediaKeys {

    const val KEY_PREVIOUS = KeyEvent.KEYCODE_MEDIA_PREVIOUS
    const val KEY_PLAY_PAUSE = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
    const val KEY_NEXT = KeyEvent.KEYCODE_MEDIA_NEXT

    private const val SPOTIFY_PACKAGE = "com.spotify.music"
    private const val SPOTIFY_WEB = "https://open.spotify.com"

    fun dispatch(context: Context, keyCode: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
        runCatching {
            audio.dispatchMediaKeyEvent(down)
            audio.dispatchMediaKeyEvent(up)
        }
    }

    fun previous(context: Context) = dispatch(context, KEY_PREVIOUS)
    fun playPause(context: Context) = dispatch(context, KEY_PLAY_PAUSE)
    fun next(context: Context) = dispatch(context, KEY_NEXT)

    /**
     * Opens the Spotify app if it is installed. Falls back to the web player so the tap
     * is never a dead end.
     */
    fun openSpotify(context: Context) {
        val launch = runCatching {
            context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
        }.getOrNull()

        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(launch) }.isSuccess) return
        }

        val web = Intent(Intent.ACTION_VIEW, Uri.parse(SPOTIFY_WEB))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(web) }
    }
}
