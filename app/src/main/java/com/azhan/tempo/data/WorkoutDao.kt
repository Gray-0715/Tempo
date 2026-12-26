package com.azhan.tempo.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {

    // ---------------------------------------------------------------- sessions

    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Delete
    suspend fun deleteSession(session: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun sessionById(id: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE endTime IS NULL ORDER BY startTime DESC")
    suspend fun openSessions(): List<SessionEntity>

    @Query(
        """
        SELECT s.id AS id, s.startTime AS startTime, s.endTime AS endTime, s.manual AS manual,
               (SELECT COUNT(*) FROM set_logs l WHERE l.sessionId = s.id) AS setCount
        FROM sessions s
        WHERE s.startTime >= :from AND s.startTime < :to
        ORDER BY s.startTime DESC
        """
    )
    suspend fun sessionsWithCount(from: Long, to: Long): List<SessionWithCount>

    /**
     * The same rows as [sessionsWithCount], but live. The dashboard's "this month" figure
     * rides on this, so deleting or moving a workout in the log updates it immediately
     * instead of waiting for the next launch.
     */
    @Query(
        """
        SELECT s.id AS id, s.startTime AS startTime, s.endTime AS endTime, s.manual AS manual,
               (SELECT COUNT(*) FROM set_logs l WHERE l.sessionId = s.id) AS setCount
        FROM sessions s
        WHERE s.startTime >= :from AND s.startTime < :to
        ORDER BY s.startTime DESC
        """
    )
    fun observeSessionsWithCount(from: Long, to: Long): Flow<List<SessionWithCount>>

    /**
     * Start timestamps of every finished session that counts as a workout in the window.
     *
     * This has to agree with [com.azhan.tempo.data.countsAsWorkout], including the
     * `endTime IS NOT NULL` part: a workout in progress must not light up the calendar, or
     * starting a timer would look like training.
     */
    @Query(
        """
        SELECT s.startTime FROM sessions s
        WHERE s.startTime >= :from AND s.startTime < :to
          AND s.endTime IS NOT NULL
          AND (
                s.manual = 1
             OR EXISTS(SELECT 1 FROM set_logs l WHERE l.sessionId = s.id)
             OR (s.endTime - s.startTime) >= 60000
          )
        ORDER BY s.startTime ASC
        """
    )
    suspend fun workoutStartTimes(from: Long, to: Long): List<Long>

    // -------------------------------------------------------------------- sets

    @Insert
    suspend fun insertSet(log: SetLogEntity): Long

    @Query("SELECT COUNT(*) FROM set_logs WHERE sessionId = :sessionId")
    suspend fun setCount(sessionId: Long): Int

    /** Reactive version — the UI counter follows the database, whoever writes to it. */
    @Query("SELECT COUNT(*) FROM set_logs WHERE sessionId = :sessionId")
    fun observeSetCount(sessionId: Long): Flow<Int>

    @Query("SELECT MAX(timestamp) FROM set_logs WHERE sessionId = :sessionId")
    suspend fun lastSetTimestamp(sessionId: Long): Long?

    @Query(
        """
        DELETE FROM set_logs WHERE id IN (
            SELECT id FROM set_logs WHERE sessionId = :sessionId
            ORDER BY timestamp DESC, id DESC LIMIT :n
        )
        """
    )
    suspend fun deleteLastSets(sessionId: Long, n: Int)

    @Query("DELETE FROM set_logs WHERE sessionId = :sessionId")
    suspend fun deleteSetsForSession(sessionId: Long)

    @Query("SELECT COUNT(*) FROM set_logs l WHERE l.sessionId IN (SELECT id FROM sessions s WHERE s.startTime >= :from AND s.startTime < :to)")
    suspend fun setCountInRange(from: Long, to: Long): Int

    // --------------------------------------------------------------- exercises

    @Query("SELECT * FROM exercises ORDER BY createdAt DESC")
    fun observeExercises(): Flow<List<ExerciseEntity>>

    @Insert
    suspend fun insertExercise(exercise: ExerciseEntity): Long

    @Update
    suspend fun updateExercise(exercise: ExerciseEntity)

    @Query("DELETE FROM exercises WHERE id = :id")
    suspend fun deleteExercise(id: Long)
}
