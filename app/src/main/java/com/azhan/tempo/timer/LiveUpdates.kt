package com.azhan.tempo.timer

import android.app.Notification
import android.app.NotificationManager
import android.os.Build

/**
 * Android's Live Updates — the feature behind the status-bar pill and Samsung's Now Bar.
 *
 * On Android 16 the system decides for itself whether an ongoing notification gets promoted
 * (there is no request API and no permission yet; both arrive in a later release). What an
 * app controls is whether the notification has *promotable characteristics*:
 *
 *  - ongoing, with a content title
 *  - a standard, BigText, Call, Progress or Metric style (never a custom RemoteViews)
 *  - not a group summary, not colorized
 *  - a channel that is not IMPORTANCE_MIN
 *
 * [RestTimerService] satisfies all of that, which is what puts a live countdown chip in the
 * status bar and a control card at the top of the shade. This object reports back what the
 * system thinks, so the UI can explain itself when a pill does not appear.
 *
 * Everything here is reached reflectively because the module compiles against API 35.
 */
object LiveUpdates {

    /** Android 16. Named locally because `Build.VERSION_CODES.BAKLAVA` is not in our stubs. */
    private const val API_36 = 36

    /** `Notification.FLAG_PROMOTED_ONGOING` — set by the system once it promotes us. */
    private const val FLAG_PROMOTED_ONGOING = 0x40000

    private val hasPromotableMethod by lazy {
        runCatching { Notification::class.java.getMethod("hasPromotableCharacteristics") }
            .getOrNull()
    }

    private val canPostPromotedMethod by lazy {
        runCatching { NotificationManager::class.java.getMethod("canPostPromotedNotifications") }
            .getOrNull()
    }

    /** Whether the platform has Live Updates at all. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= API_36

    /** True when the OS is allowed to promote a notification like [notification]. */
    fun hasPromotableCharacteristics(notification: Notification): Boolean {
        if (!supported) return false
        val method = hasPromotableMethod ?: return false
        return runCatching { method.invoke(notification) as? Boolean ?: false }.getOrDefault(false)
    }

    /** True when the user has Live Updates switched on for this app. */
    fun enabledInSystem(manager: NotificationManager?): Boolean {
        if (!supported) return false
        val method = canPostPromotedMethod ?: return false
        return runCatching { method.invoke(manager) as? Boolean ?: false }.getOrDefault(false)
    }

    /** True once the system has actually promoted a notification we posted. */
    fun wasPromoted(notification: Notification): Boolean =
        supported && (notification.flags and FLAG_PROMOTED_ONGOING) != 0
}
