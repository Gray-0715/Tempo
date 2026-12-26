# Room entities are referenced reflectively by generated adapters in a few paths.
-keep class com.azhan.tempo.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }

# Kotlin coroutines / metadata used by DataStore + StateFlow serialization of enums.
-keepclassmembers enum * { *; }

# Keep the foreground service + alarm activity entry points (also kept via manifest).
-keep class com.azhan.tempo.timer.RestTimerService { *; }
-keep class com.azhan.tempo.timer.AlarmActivity { *; }

# Parcelable / serialization noise from AndroidX.
-dontwarn org.jetbrains.annotations.**
-dontwarn kotlinx.parcelize.**
