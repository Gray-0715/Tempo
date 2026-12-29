<p align="center">
  <img src="docs/tempo-icon.png" alt="Tempo icon" width="96" height="96" />
</p>

<h1 align="center">Tempo</h1>

<p align="center">
  <strong>A quiet place to train.</strong><br/>
  AMOLED-black workout rest timer, automatic set tracker, year calendar, exercise library, and the <em>Synapse</em> reflex trainer — for Android &amp; Windows Desktop.
</p>

<p align="center">
  <img src="docs/tempo-dial.png" alt="Tempo Focus Rest Timer dial" width="260" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/tempo-dashboard.png" alt="Tempo dashboard" width="260" />
</p>

> Built with AI agents.

## Features

- **Focus Rest Timer & Stopwatch:** Precision 60-tick instrument dial, tap-to-edit duration wheels, `+30s` nudge, and a foreground service that keeps running accurately with the screen off.
- **Configurable Alerts:** Independent sound and vibration toggles, built-in ascending chime or custom audio file, and optional insistent alarm using `USAGE_ALARM` audio ducking.
- **Automatic Set & Workout Logging:** Every completed rest logs a set automatically, with a calm 12-month year grid (`2024–2030`) and weekly streak tracking.
- **Synapse Reflex Trainer:** Built-in Go/No-Go reaction mini-game between sets with personal best tracking.
- **Exercise Library & Schedule Card:** Pin your training split image, browse exercise clips, and control Spotify playback without extra SDKs.

## Tech Used

- **Android:** Kotlin, Jetpack Compose (Material 3), Room, DataStore, Coil (`VideoFrameDecoder`)
- **Desktop:** Electron (`desktop/`)

## Release Signing

Copy `keystore.properties.example` to `keystore.properties` (gitignored) to sign release APKs with your own keystore. Without it, Gradle falls back to debug signing so anyone can build from source.
