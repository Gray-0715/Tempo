<p align="center">
  <img src="docs/tempo-icon.png" alt="Tempo icon" width="112" height="112" />
</p>

<h1 align="center">Tempo</h1>

<p align="center">
  <strong>A quiet place to train.</strong><br/>
  AMOLED-black workout rest timer, automatic set tracker, year calendar, exercise library, and the <em>Synapse</em> reflex trainer — for Android &amp; Windows Desktop.
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Android-API%2026%2B-D8FF3E?style=flat-square&logo=android&logoColor=07080A&labelColor=111316" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.1-D8FF3E?style=flat-square&logo=kotlin&logoColor=07080A&labelColor=111316" />
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-D8FF3E?style=flat-square&labelColor=111316" />
  <img alt="Desktop" src="https://img.shields.io/badge/Desktop-Electron-D8FF3E?style=flat-square&logo=electron&logoColor=07080A&labelColor=111316" />
</p>

---

## Highlights

- **Focus Rest Timer & Stopwatch** — Precision 60-tick instrument dial with smooth 120Hz arc motion, tap-to-edit snapping duration wheels, `+30s` nudge, swipe-down collapse, and a persistent foreground service that stays accurate through screen-off, Spotify, and app switches.
- **Configurable Timer Alerts (Sound + Vibration)** — Independently toggle **Timer sound** and **Timer vibration** in Settings, choose between Tempo's built-in synthesized ascending chime, any system alarm/ringtone, or any audio file/song from your phone, preview tones inline, and control whether **Insistent alarm** repeats until dismissed. Audio uses transient ducking (`USAGE_ALARM`) so it plays crisply over Spotify without killing your music.
- **Automatic Set & Workout Logging** — Every completed rest automatically logs a set. Sessions open on your first set/rest and close cleanly on *Finish workout* or after 30 minutes of inactivity.
- **Year Log & Month Breakdown** — Calm 12-month grid (`2024–2030`) with zero guilt-tripping: rest days are simply excluded from targets, and the only streak tracked is *consecutive weeks on target*.
- **Synapse Reflex Trainer** — Built-in 120Hz Go/No-Go visual discrimination & impulse-control mini-game between sets with hardware-timestamped reaction times, rule shifts, visual target swatches, tactile judgement haptics, personal best tracking, and automatic rest-expiry handoff.
- **Exercise Library** — Tucked cleanly behind the dashboard header with looping video clips, thumbnail extraction via Coil `VideoFrameDecoder`, and full-screen scrub playback.
- **Schedule Card & Media Controls** — Pin your training split image with gallery-grade pinch/fling/double-tap zoom, plus zero-SDK Spotify media controls (`Previous / Play-Pause / Next`).
- **AMOLED Obsidian + Single Accent** — True `#07080A` surfaces with Electric Lime (`#D8FF3E`) or optional Material You dynamic wallpaper accent.

---

## Project Structure

```
Tempo/
├── app/                          Android app (Kotlin, Jetpack Compose, Room, DataStore)
│   └── src/main/java/com/azhan/tempo/
│       ├── TempoApp.kt           Application + lightweight container
│       ├── MainActivity.kt       Single-activity edge-to-edge host
│       ├── core/                 Palette, theme, typography, formatters, haptics, media keys
│       ├── data/                 Room entities/DAO/database, repository, DataStore prefs
│       ├── timer/                RestTimer, RestTimerService (FGS), TempoAlarmAudio, AlarmActivity
│       ├── game/                 Synapse pure-Kotlin engine & adaptive staircase
│       └── ui/                   Dashboard, Focus dial, Synapse arena, Year Log, Library, Settings
├── desktop/                      Companion Windows desktop app (Electron)
├── docs/                         Brand assets
└── gradle/                       Version catalog & Gradle wrapper
```

---

## Building Android

### Requirements
- JDK 17+ (Android Studio bundled JBR works out of the box)
- Android SDK Platform 35 & Build Tools 35.0.0

### Commands

```bash
# Run JVM unit tests
./gradlew :app:testDebugUnitTest

# Run Android lint
./gradlew :app:lintDebug

# Build debug APK
./gradlew :app:assembleDebug

# Build release APK
./gradlew :app:assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

On Windows, `./build-apk.bat` configures Android Studio's JBR and SDK paths automatically:

```powershell
.\build-apk.bat :app:assembleRelease
```

### Release Signing (Optional)

Debug builds and fresh clones build out of the box with the default debug keystore. To sign release APKs with your own key, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it at your `.jks` file:

```properties
storeFile=tempo-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=tempo
keyPassword=YOUR_KEY_PASSWORD
```

---

## Building Desktop (Windows)

```bash
cd desktop
npm install
npm run dev      # Run locally
npm run build    # Build NSIS installer into desktop/dist/
```

---

## Recommended Phone Setup (Samsung / Android 14+)

1. **Full-screen rest alarms (Android 14+):** Grant **Alarms & reminders / Full-screen notifications** when prompted in *Settings → Action needed* so Tempo can wake the lock screen when a rest ends.
2. **Samsung battery optimization:** Set **Settings → Apps → Tempo → Battery → Unrestricted** and keep Tempo out of *Sleeping apps* so One UI never freezes background countdown alerts.
