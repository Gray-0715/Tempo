<p align="center">
  <img src="docs/tempo-icon.png" alt="Tempo icon" width="88" height="88" />
</p>

<h1 align="center">Tempo</h1>

<p align="center">
  <strong>A quiet place to train.</strong><br/>
  AMOLED-black workout rest timer, automatic set tracker, year calendar, exercise library, and the <em>Synapse</em> reflex trainer — for <strong>Android &amp; Windows</strong>.
</p>

<p align="center">
  <img src="docs/tempo.webp" alt="Tempo Android rest timer dial" width="240" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/tempo-dashboard.webp" alt="Tempo Android dashboard" width="240" />
</p>

<p align="center">
  <img src="docs/tempo-desktop.webp" alt="Tempo Windows desktop rest timer" width="760" />
</p>

> Built with AI agents.

## Features

- **Focus Rest Timer & Stopwatch:** Precision 60-tick instrument dial, tap-to-edit duration wheels, `+30s` nudge, and a foreground service that keeps running accurately with the screen off.
- **Android & Windows:** Native Kotlin + Jetpack Compose app on Android alongside a frameless AMOLED Electron desktop app in `desktop/`.
- **Configurable Alerts:** Independent sound and vibration toggles, built-in ascending chime or custom audio file, and optional insistent alarm using `USAGE_ALARM` audio ducking.
- **Automatic Set & Workout Logging:** Every completed rest logs a set automatically, with a calm 12-month year grid (`2024–2030`) and weekly streak tracking.
- **Synapse Reflex Trainer:** Built-in Go/No-Go reaction mini-game between sets with personal best tracking.
- **Exercise Library & Schedule Card:** Pin your training split image, browse exercise clips, and control Spotify playback without extra SDKs.

## Tech Used

- **Android:** Kotlin, Jetpack Compose (Material 3), Room, DataStore, Coil (`VideoFrameDecoder`)
- **Windows Desktop:** Electron (`desktop/`)

## Release Signing

Copy `keystore.properties.example` to `keystore.properties` (gitignored) to sign release APKs with your own keystore. Without it, Gradle falls back to debug signing so anyone can build from source.
