# Under Pressure

**English** · [Español](README.es.md)

Android app for logging blood pressure at home, with reminders, camera reading of the monitor and monthly PDF reports.

It is designed to keep an organized record of readings from an Omron HEM-7120 blood pressure monitor. The app interface is in Spanish.

## Features

- **Readings:** manual entry, or camera reading of the monitor's display. The photo is not saved.
- **Alarms:** configurable morning and evening reminders.
- **Medication:** schedules, notifications and a log of each dose.
- **Weight:** trends, statistics and BMI.
- **Reports:** monthly summary with charts in PDF, plus CSV export.

Blood pressure categories follow the 2025 Argentine Consensus on Arterial Hypertension.

## Built with

Kotlin, Jetpack Compose, Material 3, CameraX, ML Kit (on-device text recognition), SQLite and JUnit.

## Building

You need JDK 17, the Android 36 SDK and Gradle 8.13 or later. The repository does not include the Gradle Wrapper.

```bash
gradle testDebugUnitTest assembleDebug
```

A release APK requires your own signing key in `keystore/`, which is not included.

## Structure

| Folder | Contents |
|---|---|
| `alarm/` | Alarms, notifications and reminders |
| `data/` | Models, database and calculations |
| `ocr/` | Reading of the monitor's display |
| `report/` | PDF and CSV |
| `ui/` | Compose screens |

They are in `app/src/main/java/com/underpressure/app/`.

## Limitations

- Camera reading is tuned for the Omron HEM-7120 and can fail with shadows or glare. Check the values before saving them.
- This is not a medical device and does not replace professional advice.

## How it was made

I developed it with Claude, by Anthropic, which wrote the code. I defined the problem and the features, and requested the changes in each version.

See [CHANGELOG.md](CHANGELOG.md) for details (in Spanish).
