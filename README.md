# Remind Later

An Android app for reminders tied to familiar places. Built with Kotlin, Jetpack Compose, Room, and Google Play Services geofencing. Android 10+; Google Play services required.

## MVP

- Save home, work, a market, or a custom place using current location or coordinates.
- Configure a 100–1,000 m radius and optionally capture the connected Wi-Fi's SSID/BSSID.
- Set one-shot arrival, departure, or dwell reminders (approximately two minutes for dwell).
- Get native notifications with **Done** and **Next visit** actions.
- Complete, rearm, and delete reminders; edit and remove places.
- Review permission status, registration status, and recent detection events in Setup.
- Store places, reminders, and logs locally. No account or application backend. Android backup is disabled for this location data.
- Re-register geofences after reboot or app upgrade and on app resume when necessary.

The app never requests Wi-Fi passwords. No map API key is required; address search and a map picker are future additions. You can copy decimal latitude/longitude from another maps app.

## Build and install

Use Android Studio with JDK 17+ and Android SDK 36 installed. The Gradle wrapper is included. AGP 9.3.1 uses built-in Kotlin; no separate Kotlin Android plugin is needed.

Create `local.properties` (ignored by Git):

```properties
sdk.dir=/path/to/Android/Sdk
```

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows: use `gradlew.bat` instead of `./gradlew`.

## Try the app

1. Open Setup and allow precise location, then **Allow all the time** in Android app settings, then notifications. Keep device location enabled.
2. Add a place. Use current location or enter coordinates, choose the arrival radius, and optionally capture its connected Wi-Fi.
3. Add a reminder and choose arrival, dwell, or departure.
4. Leave and return to the place for an arrival reminder. There is intentionally no initial geofence trigger: creating a reminder while already there targets the next visit.
5. For Wi-Fi arrivals with the screen off, turn on **Monitor Wi-Fi in background** in Setup. When an arrival reminder for a saved Wi-Fi network is armed, look for **Remind Later is running** in the notification shade.
6. Review detection events in Setup and use **Retry registration** if geofence registration fails.

## Detection behavior and current limits

Geofencing is the durable background mechanism. Google Play services delivers events to an explicit PendingIntent even when the app process is absent. Android may delay events by several minutes; this is not doorstep-precise positioning. Phone battery restrictions and disabled permissions/settings can prevent or delay delivery. Force-stopping the app prevents background operation until it is reopened.

Wi-Fi is an optional extra arrival signal. **Monitor Wi-Fi in background** keeps the connection listener running with a quiet foreground-service notification while at least one armed arrival reminder targets a place with saved Wi-Fi. It requires precise and background location, device location enabled, and the **Wi-Fi monitoring** notification channel enabled. Turn it off in Setup or from the running notification. Without it, Wi-Fi detection works only while the app process is already alive; geofence events still check the current network.

No scanning or polling. Existing connections at process startup are not new arrivals. Reopen the app after reboot, app update, or force-stop to resume monitoring. Android power restrictions can still interrupt detection.

A saved SSID and, when available, BSSID must match. BSSID identifies an access point; mesh systems and offices with several access points may need multi-access-point support in a later version. A Wi-Fi connection can be detected before reaching the physical doorway. Wi-Fi is a presence hint, not proof of a specific room or floor.

**Require saved Wi-Fi** gates arrival/dwell events on a matching connection. When Wi-Fi connects after the geofence event, the running monitor can still trigger an arrival, but not a dwell reminder. Leave reminders use geofencing, not Wi-Fi disconnects. A dwell reminder requires a dwell event and never fires from a Wi-Fi connection alone.

Reminders transition `ARMED → FIRED → DONE`; **Next visit** returns one to `ARMED`. A mutex serializes event handling to prevent normal Wi-Fi/geofence duplicate delivery. Notification posting and database writes cannot be one atomic transaction: a crash between them may cause redelivery. Notifications use a stable reminder tag so a redelivery replaces the same notification. Denied app notification permission leaves the reminder armed. Individual channel settings and Do Not Disturb still control whether an alert is visible or audible.

The MVP supports up to 100 saved places. It stores only saved places and the most recent 100 event logs, not a continuous travel history. Location APIs are provided by Google Play services and governed by the device's location settings.

## Code layout

- `data/`: Room entities, DAO, database, and exported schema.
- `location/`: permission checks, geofence registration, Wi-Fi observation, pure trigger rules, boot/event receivers.
- `notifications/`: notification channel and reminder actions.
- `ui/`: Compose screens, forms, and ViewModel.

The UI reads Room flows through the ViewModel. Broadcast receivers process events using the same database and trigger rules. The geofence engine does not depend on an activity being open.

## Verification

Unit tests cover event matching, Wi-Fi identity checks, strict Wi-Fi confirmation, dwell behavior, and duplicate suppression after delivery/completion. `lintDebug` checks Android API and permission usage.

Physical device validation remains necessary before a release:

- Test arrival, departure, and dwell with the screen off and with the app process terminated (separately from force-stop).
- Test reboot, notification actions, permission denial/revocation, device location off, and battery saver.
- Test home Wi-Fi, an office with multiple access points, no Wi-Fi, and a market near a road.
- With Wi-Fi monitoring on, lock the screen before reconnecting to home Wi-Fi. Check that overlapping geofence delivery does not duplicate the alert, the running notification clears after the last eligible reminder fires, and **Next visit** reactivates it. Check **Turn off** and notification denial separately.
- Check that dwell avoids drive-by alerts, that delivered reminders do not refire, and that Next visit rearms correctly.
- Measure real arrival latency and daily battery impact across Pixel, Samsung, and other target manufacturers.

No emulator or physical-device results should be inferred from a successful build or unit test run.

## Next milestones

1. Validate real-world reliability and improve Wi-Fi background delivery, including safe rearming and multi-access-point places.
2. Add a map picker/address search, reminder editing, accessibility/localization polish, and richer registration health checks.
3. Add push-to-talk on-device speech recognition with device/language capability checks.
4. Add authenticated sync, queued webhooks, and a backend MCP endpoint for reminder management.
5. Add billing once recurring paid features are established.

Background location is core functionality, but Play Store publication still requires the appropriate disclosures, privacy policy, and background-location review. This repository is a development MVP, not a published release.
