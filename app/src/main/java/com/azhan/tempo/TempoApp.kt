package com.azhan.tempo

import android.app.Application
import android.content.Context
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.data.Prefs
import com.azhan.tempo.data.TempoDatabase
import com.azhan.tempo.data.WorkoutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Minimal dependency container. No DI framework: the app has exactly one database, one
 * preferences store and one repository, and they are all process singletons anyway.
 */
class AppContainer(context: Context) {
    private val database = TempoDatabase.get(context)

    val repository: WorkoutRepository = WorkoutRepository(database.workoutDao())
    val prefs: Prefs = Prefs(context)

    /** Outlives every screen. Only used for the reconcile pass and the haptics mirror. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class TempoApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Haptics.init(this)

        // Mirror the haptics & timer-vibration preferences so UI code never has to suspend.
        container.appScope.launch {
            container.prefs.flow.collect { settings ->
                Haptics.enabled = settings.haptics
                Haptics.timerVibrateEnabled = settings.timerVibrate
            }
        }

        // Close or drop any session that was left dangling by a previous launch.
        container.appScope.launch {
            runCatching { container.repository.reconcileStaleSessions() }
        }
    }
}
