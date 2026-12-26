package com.azhan.tempo.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SessionEntity::class, SetLogEntity::class, ExerciseEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TempoDatabase : RoomDatabase() {

    abstract fun workoutDao(): WorkoutDao

    companion object {
        private const val NAME = "tempo.db"

        @Volatile
        private var instance: TempoDatabase? = null

        fun get(context: Context): TempoDatabase =
            instance ?: synchronized(this) {
                instance ?: Room
                    .databaseBuilder(context.applicationContext, TempoDatabase::class.java, NAME)
                    .build()
                    .also { instance = it }
            }
    }
}
