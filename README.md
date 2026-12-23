# Remind Later

**A reminder for when you get there, not for an arbitrary time.** Remind Later is a local-only Android app for one-shot reminders when you arrive at a place, stay for about two minutes, or leave. Pick up lemons at the market, or remember your charger when you leave work.

## UI preview

<img src="ui-preview.png" alt="Remind Later UI preview showing delivered and upcoming reminders, place filters, and a Next visit action" width="400">

To try the interactive demo, open [`ui-preview.html`](ui-preview.html) from a local copy of the repo in your browser. Expand **Preview controls** to simulate an arrival or try the notification actions. The demo uses sample data and simulates location, Wi-Fi, permissions, and Android notifications.

## Get started

1. Tap **+** on **Reminders**, write your reminder, and pick **Arrive**, **Stay 2m**, or **Leave**.
2. Choose a saved place under **Where**, or tap **New** and use **Use current location** while you’re there. The app saves the connected Wi-Fi network if available; it never asks for a Wi-Fi password.
3. Save the reminder. Enable device location and grant precise location, background location (**Allow all the time**), and notifications when prompted. If you skip a permission, use **Review access** on **Reminders**.
4. When the notification arrives, tap **Done** to complete the reminder or **Next visit** to arm it again. If you set an arrival reminder while you’re already there, leave and return to trigger it.

Use **Places** to manage saved locations and add reminders for them. On **Reminders**, you can filter by place, edit reminders, and undo completion, rearming, or deletion.

## How detection works

- **Geofencing** handles all three triggers, including at places without Wi-Fi. Android can deliver geofence events when the app is closed, but events can arrive several minutes late, especially under battery restrictions. **Stay 2m** is a dwell target, not an exact delivery time.
- **Wi-Fi** is an additional signal for arrivals only. The app automatically shows a quiet **Remind Later is running** notification while it watches for eligible Wi-Fi arrivals. A connection already in progress when the process starts does not count as an arrival. If Wi-Fi monitoring cannot run, geofence delivery is still available.
- **Advanced signal settings** lets you change a place’s geofence radius or restrict Wi-Fi matching to one access point by entering its BSSID. Leave BSSID blank to match any access point with that network name, including on mesh networks.
- Geofences are restored after reboot or app update. Reopen the app to resume Wi-Fi monitoring. After a force-stop, reopen it before expecting any reminders.

Reminders, places, and recent event logs stay on the device. There’s no account, app backend, or continuous travel history. Android backup is disabled for app data.

## Download a debug APK

The app requires **Android 10 or later** with **Google Play services** for geofencing. In GitHub, open **Actions → Android APK**, select a successful run, and download **app-debug.apk** from **Artifacts**. CI builds and tests pushes to `master`, pull requests, and runs started with **Run workflow**. Downloads expire after 14 days.

CI uses a fresh debug signing key for each build. Android may refuse to install the APK over a differently signed build. Uninstalling the old build deletes its saved places and reminders.

## Build and install locally

Use **JDK 17 or later** and **Android SDK 36**. Set `sdk.dir` in the untracked `local.properties` file (Android Studio can create it):

```properties
sdk.dir=/path/to/Android/Sdk
```

With a device connected and USB debugging enabled:

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Use `gradlew.bat` instead of `./gradlew` on Windows.

## Development

The app uses Kotlin, Jetpack Compose, and Room. Under [`app/src/main/java/dev/remindlater/`](app/src/main/java/dev/remindlater/), `ui/` contains the screens and ViewModel, `data/` contains the Room database, `location/` handles signals and trigger rules, and `notifications/` handles delivery and notification actions. Room schema exports are in [`app/schemas/`](app/schemas/).

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Unit tests cover trigger rules, not Android background delivery. Use a physical device for those checks:

- Try arrival, dwell, and departure with the screen off and after Android terminates the process. Test force-stop separately: delivery should not resume until you reopen the app.
- Verify recovery after deferring permissions, disabling device location, and rebooting. Check delivery under battery saver.
- Save places with and without Wi-Fi. Try a multi-access-point network and confirm that overlapping Wi-Fi and geofence events produce one alert.
- Verify **Done** and **Next visit**. Check that the Wi-Fi monitoring notification disappears when no eligible arrivals remain and returns when one is rearmed.
