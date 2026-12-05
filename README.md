# Path Pulse

Feel the direction. Find your way.

Path Pulse is a voice-first navigation app for Android, made for blind and visually impaired people. It pairs over Bluetooth Low Energy with an ESP32 wristband that signals turns with one vibration motor.

Path Pulse is an additional navigation aid. It does not replace a white cane, a guide dog or other mobility support, and it cannot detect obstacles, traffic, stairs or unsafe surfaces.

## What is in this repository

| Folder | Contents | Status |
| --- | --- | --- |
| `core/` | Pure Kotlin logic: voice command parser, school map routing, wristband protocol. Unit tested. | Working |
| `firmware/` | Arduino sketch for the ESP32 wristband | Written, not yet tested on hardware |
| `app/` | Android app (Kotlin, Jetpack Compose): assistant, speech, wristband BLE, School Navigation, settings, connectivity | Builds in GitHub Actions. Outdoor Mapbox map not built yet |

## Running the tests

```
gradle :core:test
```

## Building the app

Every push runs the Build workflow in GitHub Actions. The APK is attached to the run as the `path-pulse-apk` artifact and is also published as `path-pulse.apk` on the `apk` branch. It is signed with the fixed test key in `signing/`, so each build installs over the previous one. Locally, open the project in Android Studio or run `gradle :app:assembleRelease`.

## Wristband protocol

Device name `PATH PULSE`, service `6E400001-B5A3-F393-E0A9-E50E24DCCA9E`, writable characteristic `6E400002-B5A3-F393-E0A9-E50E24DCCA9E`. One ASCII character per write: `L` left (2 short pulses), `R` right (3 short), `S` stop, `C` confirmation (1 short), `A` arrived (1 long), `W` attention (2 long).

## Mapbox token

The app reads `MAPBOX_ACCESS_TOKEN` from `local.properties` (or the environment in CI). It is never committed. Without it the outdoor map is unavailable and the app says so; School Navigation and the wristband still work.
