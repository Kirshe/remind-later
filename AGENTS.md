# Repository Guidelines

## Project Overview

Remind Later is a local-only Android app for one-shot reminders tied to places: home, work, a market, or a custom location. Saved Wi-Fi SSIDs (and optional BSSIDs) are a presence signal; geofences also cover places without Wi-Fi. There is no account or backend, and app data is excluded from backup.

## Architecture & Data Flow

- `MainActivity` hosts the Compose UI. `ReminderViewModel` exposes Room data as `StateFlow`; Compose collects it with `collectAsStateWithLifecycle`. The ViewModel validates edits, writes to Room, and calls `LocationEngine.sync()` to update geofences for places with armed reminders.
- Play services sends geofence broadcasts to `GeofenceReceiver` even when the app process is absent. Opt-in `WifiMonitoringService` keeps the process alive with a running notification only while armed arrivals have saved Wi-Fi. Reuse the app-scoped callback; don't add polling or a second listener. Existing connections at process startup are not arrivals. Wi-Fi can trigger arrival or confirm a geofence arrival/dwell; it cannot trigger dwell or departure on its own.
- The engine serializes signal handling, tracks visits in Room, and delegates eligibility to `TriggerRules` before posting a notification. Reminders transition `ARMED → FIRED → DONE`; **Next visit** rearms them. Keep geofence registration free of initial triggers and preserve the arming-time guard so a reminder does not fire for an earlier visit. Notification denial leaves the reminder armed.

## Key Directories

Under [`app/src/main/java/dev/remindlater/`](app/src/main/java/dev/remindlater/):

- `location/` — platform detection and permissions; put new eligibility logic in pure `TriggerRules.kt`, not receivers or Compose.
- `data/` — Room entities, DAO, and visit timestamps. Schema changes need a migration and an updated export in [`app/schemas/`](app/schemas/).
- `ui/` — Compose screens/forms and ViewModel validation. `notifications/` — notification channel, stable reminder tags, and Done/Next visit action handling.

## Development Commands

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.remindlater/.MainActivity
```

Use `gradlew.bat` on Windows. For rule-only changes, add `--tests 'dev.remindlater.location.TriggerRulesTest'` to the unit-test command.

## Code Conventions & Common Patterns

- Follow official Kotlin style: `UpperCamelCase` types/composables, `lowerCamelCase` functions/properties. Persisted trigger and state values are uppercase strings; changes must account for existing Room rows and DAO queries.
- Keep dependency wiring manual: `ReminderApp` owns the shared Room database, engine, and notifier. Use suspend DAO writes, `viewModelScope` for UI work, and the application IO scope for receivers. Receivers use `goAsync()`, a timeout, and `finish()` in `finally`.
- Preserve coroutine cancellation. Surface user input failures through the ViewModel snackbar; report registration failures through engine status and Setup diagnostics.

## Important Files

- [`ReminderApp.kt`](app/src/main/java/dev/remindlater/ReminderApp.kt) — dependency wiring and process-lifetime Wi-Fi startup.
- [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) — permissions and receiver registration, including geofence restore after reboot or app update.
- [`settings.gradle.kts`](settings.gradle.kts), [`build.gradle.kts`](build.gradle.kts), [`app/build.gradle.kts`](app/build.gradle.kts) — module/repositories, plugin versions, and SDK/dependencies/schema export, respectively.

## Runtime/Tooling Preferences

Use the checked-in Gradle wrapper with JDK 17+ and Android SDK 36. Set `sdk.dir` in untracked `local.properties`. AGP supplies built-in Kotlin; do not add the Kotlin Android plugin. Runtime: Android 10+ with Google Play services for geofencing. No Node/Bun toolchain.

## Testing & QA

- [`TriggerRulesTest.kt`](app/src/test/java/dev/remindlater/location/TriggerRulesTest.kt) uses JUnit 4 for deterministic matching, state, and visit-time cases. Add rule regressions there with explicit timestamps when timing matters. No instrumented tests or coverage threshold are configured.
- Use a physical device for background changes. Enable device location, grant precise and background location, and allow notifications. Check arrival/dwell/departure, screen-off and process-death delivery (distinct from force-stop), reboot, permission denial, and multi-AP/no-Wi-Fi behavior as applicable. Check Setup diagnostics and follow the device checklist in [`README.md`](README.md); JVM tests do not verify Android delivery.
