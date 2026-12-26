package com.azhan.tempo.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import kotlin.math.ceil

/** Single DataStore instance for the whole process. */
val Context.tempoDataStore: DataStore<Preferences> by preferencesDataStore(name = "tempo_prefs")

/**
 * Rest days are stored as a bit mask, bit 0 = Sunday ... bit 6 = Saturday.
 * Default is Thursday (bit 4) and Sunday (bit 0) — the user's actual rest days.
 */
const val DEFAULT_REST_DAY_MASK: Int = (1 shl 0) or (1 shl 4)

/** Immutable snapshot of everything the user can configure. */
data class TempoPrefs(
    val restSeconds: Int = 90,
    val scheduleImageUri: String? = null,
    val haptics: Boolean = true,
    val keepAwake: Boolean = true,
    val timerSound: Boolean = true,
    val timerVibrate: Boolean = true,
    val timerSoundUri: String? = null,
    val timerSoundName: String? = null,
    val insistentAlarm: Boolean = true,
    val restDayMask: Int = DEFAULT_REST_DAY_MASK,
    val monthlyGoal: Int = 18,
    val dynamicAccent: Boolean = false,
    val synapseBestScore: Int = 0,
    val synapseBestReactionMs: Long = 0L,
    /**
     * The tab the user was last on, so a cold start lands where they left off instead of
     * always jumping back to the dashboard.
     */
    val lastTab: String = "today"
) {
    /** 0 = Monday ... 6 = Sunday, matching the settings chip strip. */
    fun isRestDayIndex(indexFromMonday: Int): Boolean {
        val dayOfWeek = DayOfWeek.of(((indexFromMonday.coerceIn(0, 6)) + 1))
        return isRestDay(dayOfWeek)
    }

    fun isRestDay(day: DayOfWeek): Boolean = (restDayMask shr maskBit(day)) and 1 == 1

    fun withRestDay(indexFromMonday: Int, selected: Boolean): Int {
        val bit = maskBit(DayOfWeek.of(indexFromMonday.coerceIn(0, 6) + 1))
        return if (selected) restDayMask or (1 shl bit) else restDayMask and (1 shl bit).inv()
    }

    /** Weekly goal derived from the monthly goal — 18/month becomes 5/week. */
    val weeklyGoal: Int get() = ceil(monthlyGoal / 4.0).toInt().coerceAtLeast(1)

    private fun maskBit(day: DayOfWeek): Int = day.value % 7
}

/**
 * Thin typed wrapper over DataStore. Nothing in the UI touches the DataStore keys directly.
 */
class Prefs(private val context: Context) {

    private object Keys {
        val restSeconds = intPreferencesKey("rest_seconds")
        val scheduleImageUri = stringPreferencesKey("schedule_image_uri")
        val haptics = booleanPreferencesKey("haptics")
        val keepAwake = booleanPreferencesKey("keep_awake")
        val timerSound = booleanPreferencesKey("timer_sound")
        val timerVibrate = booleanPreferencesKey("timer_vibrate")
        val timerSoundUri = stringPreferencesKey("timer_sound_uri")
        val timerSoundName = stringPreferencesKey("timer_sound_name")
        val insistentAlarm = booleanPreferencesKey("insistent_alarm")
        val restDayMask = intPreferencesKey("rest_day_mask")
        val monthlyGoal = intPreferencesKey("monthly_goal")
        val dynamicAccent = booleanPreferencesKey("dynamic_accent")
        val synapseBestScore = intPreferencesKey("synapse_best_score")
        val synapseBestReactionMs = longPreferencesKey("synapse_best_reaction_ms")
        val lastTab = stringPreferencesKey("last_tab")
    }

    val flow: Flow<TempoPrefs> = context.tempoDataStore.data.map { p ->
        val defaults = TempoPrefs()
        TempoPrefs(
            restSeconds = p[Keys.restSeconds] ?: defaults.restSeconds,
            scheduleImageUri = p[Keys.scheduleImageUri] ?: defaults.scheduleImageUri,
            haptics = p[Keys.haptics] ?: defaults.haptics,
            keepAwake = p[Keys.keepAwake] ?: defaults.keepAwake,
            timerSound = p[Keys.timerSound] ?: defaults.timerSound,
            timerVibrate = p[Keys.timerVibrate] ?: defaults.timerVibrate,
            timerSoundUri = p[Keys.timerSoundUri] ?: defaults.timerSoundUri,
            timerSoundName = p[Keys.timerSoundName] ?: defaults.timerSoundName,
            insistentAlarm = p[Keys.insistentAlarm] ?: defaults.insistentAlarm,
            restDayMask = p[Keys.restDayMask] ?: defaults.restDayMask,
            monthlyGoal = p[Keys.monthlyGoal] ?: defaults.monthlyGoal,
            dynamicAccent = p[Keys.dynamicAccent] ?: defaults.dynamicAccent,
            synapseBestScore = p[Keys.synapseBestScore] ?: defaults.synapseBestScore,
            synapseBestReactionMs = p[Keys.synapseBestReactionMs] ?: defaults.synapseBestReactionMs,
            lastTab = p[Keys.lastTab] ?: defaults.lastTab
        )
    }

    suspend fun current(): TempoPrefs = flow.first()

    suspend fun setRestSeconds(value: Int) =
        edit { it[Keys.restSeconds] = value.coerceIn(5, 60 * 30) }

    suspend fun setScheduleImageUri(value: String?) = edit { p ->
        if (value == null) p.remove(Keys.scheduleImageUri) else p[Keys.scheduleImageUri] = value
    }

    suspend fun setHaptics(value: Boolean) = edit { it[Keys.haptics] = value }

    suspend fun setKeepAwake(value: Boolean) = edit { it[Keys.keepAwake] = value }

    suspend fun setTimerSound(value: Boolean) = edit { it[Keys.timerSound] = value }

    suspend fun setTimerVibrate(value: Boolean) = edit { it[Keys.timerVibrate] = value }

    suspend fun setTimerSoundChoice(uri: String?, name: String?) = edit { p ->
        if (uri == null) {
            p.remove(Keys.timerSoundUri)
            p.remove(Keys.timerSoundName)
        } else {
            p[Keys.timerSoundUri] = uri
            if (name.isNullOrBlank()) p.remove(Keys.timerSoundName) else p[Keys.timerSoundName] = name
        }
    }

    suspend fun setInsistentAlarm(value: Boolean) = edit { it[Keys.insistentAlarm] = value }

    suspend fun recordSynapseResult(score: Int, meanReactionMs: Long) = edit { p ->
        val currentBest = p[Keys.synapseBestScore] ?: 0
        if (score > currentBest) p[Keys.synapseBestScore] = score
        if (meanReactionMs > 0L) {
            val currentFastest = p[Keys.synapseBestReactionMs] ?: 0L
            if (currentFastest == 0L || meanReactionMs < currentFastest) {
                p[Keys.synapseBestReactionMs] = meanReactionMs
            }
        }
    }

    suspend fun setRestDayMask(value: Int) = edit { it[Keys.restDayMask] = value and 0x7F }

    suspend fun setMonthlyGoal(value: Int) = edit { it[Keys.monthlyGoal] = value.coerceIn(1, 60) }

    suspend fun setDynamicAccent(value: Boolean) = edit { it[Keys.dynamicAccent] = value }

    suspend fun setLastTab(value: String) = edit { it[Keys.lastTab] = value }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.tempoDataStore.edit { block(it) }
    }
}
