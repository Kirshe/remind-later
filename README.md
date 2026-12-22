# Remind Later

An Android app for reminders tied to familiar places. Built with Kotlin, Jetpack Compose, Room, and Google Play Services geofencing. Android 10+; Google Play services required.

## MVP

- Set one-shot arrival, departure, or dwell reminders (approximately two minutes for dwell) directly from **Reminders**.
- Pick a saved place or capture a new one without leaving the reminder form. Connected Wi-Fi is saved automatically when available; otherwise reminders use location only.
- Get native notifications with **Done** and **Next visit** actions.
- Filter reminders by place, edit them, and undo a completion, rearm, or deletion.
- Manage saved places and add a reminder directly from the **Places** tab. Review missing access from **Reminders**.
- Store places, reminders, and logs locally. No account or application backend. Android backup is disabled for this location data.
- Re-register geofences after reboot or app upgrade and on app resume when necessary.

The app never requests Wi-Fi passwords. To save a new place, you need to be there in person. No map API key is required.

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

1. Tap **+** on **Reminders** or choose a starter such as **At Home**. Type what to remember and choose **Arrive**, **Stay 2m**, or **Leave**.
2. Under **Where**, choose a saved place or tap **New**. Name a new place and tap **Use current location** while you’re there. Android asks for precise location if it’s needed.
3. Tap **Save reminder**. An inline place is saved with the reminder. Follow the prompts for background location (**Allow all the time**) and notifications. If you defer access, use **Review access** on **Reminders**.
4. Leave and return for an arrival reminder. Creating a reminder while already there targets the next visit, not the current one.
5. For an upcoming arrival at a place with saved Wi-Fi, look for the quiet **Remind Later is running** notification. No switch is needed.

## Detection behavior and current limits

Geofencing is the durable background mechanism. Google Play services delivers events to an explicit PendingIntent even when the app process is absent. Android may delay events by several minutes; this is not doorstep-precise positioning. Phone battery restrictions and disabled permissions/settings can prevent or delay delivery. Force-stopping the app prevents background operation until it is reopened.

Wi-Fi is an extra arrival signal. The app automatically keeps the connection listener running with a quiet notification while at least one upcoming arrival reminder targets a place with saved Wi-Fi. This needs precise and background location, device location turned on, and the **Wi-Fi monitoring** notification channel enabled. If background Wi-Fi monitoring cannot start, location reminders still use geofencing.

No scanning or polling. Existing connections at process startup are not new arrivals. Reopen the app after reboot, app update, or force-stop to resume monitoring. Android power restrictions can still interrupt detection.

Wi-Fi arrival matches the saved network name (SSID). To restrict it to one access point, edit a place and enter its BSSID under **Advanced signal settings**. Leave the BSSID blank to match any access point with the saved network name, useful on mesh networks. The same settings let you change the geofence radius. A Wi-Fi connection can be detected before reaching the physical doorway; it is a presence hint, not proof of a specific room or floor.

A saved network is never required for geofence delivery, including for reminders created with the former **Require saved Wi-Fi** setting. Wi-Fi can trigger arrival only. Dwell and departure use geofencing, not Wi-Fi connections or disconnects.

Reminders transition `ARMED → FIRED → DONE`; **Next visit** returns one to `ARMED`. A mutex serializes event handling to prevent normal Wi-Fi/geofence duplicate delivery. Notification posting and database writes cannot be one atomic transaction: a crash between them may cause redelivery. Notifications use a stable reminder tag so a redelivery replaces the same notification. Denied app notification permission leaves the reminder armed. Individual channel settings and Do Not Disturb still control whether an alert is visible or audible.

The MVP supports up to 100 saved places. It stores only saved places and the most recent 100 event logs, not a continuous travel history. Location APIs are provided by Google Play services and governed by the device's location settings.

## Code layout

- `data/`: Room entities, DAO, database, and exported schema.
- `location/`: permission checks, geofence registration, Wi-Fi observation, pure trigger rules, boot/event receivers.
- `notifications/`: notification channel and reminder actions.
- `ui/`: Compose screens, forms, and ViewModel.

The UI reads Room flows through the ViewModel. Broadcast receivers process events using the same database and trigger rules. The geofence engine does not depend on an activity being open.

## Verification

Unit tests cover event matching, Wi-Fi identity checks, dwell behavior, the next-visit guard, and duplicate suppression after delivery/completion. `lintDebug` checks Android API and permission usage.

Physical device validation remains necessary before a release:

- Test arrival, departure, and dwell with the screen off and with the app process terminated (separately from force-stop).
- Test first-launch permission deferral and recovery, device location off, reboot, notification actions, and battery saver.
- Create a reminder using a saved place, then add one inline with and without Wi-Fi. Switch place choices and return from settings to check draft retention. Check that canceling or failing to capture a location does not save a place.
- Lock the screen before reconnecting to saved Wi-Fi. Check that overlapping geofence delivery does not duplicate the alert, the running notification clears after the last eligible reminder fires, and **Next visit** reactivates it. Also test an office with multiple access points and a market near a road.
- Check that dwell avoids drive-by alerts, that delivered reminders do not refire, and that Next visit rearms correctly.
- Measure real arrival latency and daily battery impact across Pixel, Samsung, and other target manufacturers.

No emulator or physical-device results should be inferred from a successful build or unit test run.

## Next milestones

1. Validate real-world reliability and improve Wi-Fi background delivery, including safe rearming and multi-access-point places.
2. Add a map picker/address search, accessibility/localization polish, and richer registration health checks.
3. Add push-to-talk on-device speech recognition with device/language capability checks.
4. Add authenticated sync, queued webhooks, and a backend MCP endpoint for reminder management.
5. Add billing once recurring paid features are established.

Background location is core functionality, but Play Store publication still requires the appropriate disclosures, privacy policy, and background-location review. This repository is a development MVP, not a published release.
