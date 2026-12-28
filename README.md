# SmartTimeout (`com.ljug.power_central`)

**SmartTimeout** is a native Android utility engineered to dynamically manage the global display screen timeout (`Settings.System.SCREEN_OFF_TIMEOUT`) based on real-time device power states (Battery vs. Plugged In), tailored specifically for multi-window, resizable Desktop Mode environments (such as Googlebook).

---

## ⚡ Core Features

- **Dynamic Power State Synchronization:** Separate timeouts for plugged in, battery, and Power Saver, applied automatically when the power state changes.
- **Baseline Restore:** Saves the system timeout when turned on and restores it when turned off. If you change the timeout in Android Settings while the app is on, that becomes the value to restore; the active profile takes over again at the next power change.
- **Optional Notification:** Shows whether the service's notification is allowed, with a button that opens its Android settings page. Android does not let an app hide a running service's notification itself.
- **OS Conflict Fail-safes ("No Step-on-Toes Policy"):**
  - Detects `Settings.Global.STAY_ON_WHILE_PLUGGED_IN` (Developer Options Stay Awake) and alerts the user to prevent conflicting timeout behavior.
- **Modern Jetpack Compose & Material 3 UI:**
  - High-contrast Material 3 design with elevated cards, interactive filter chips, and animated states.
  - Responsive multi-window layout adapting seamlessly between compact floating windows and wide desktop dashboards.
  - Controls are visibly disabled and uneditable when `WRITE_SETTINGS` permission is missing, accompanied by a prominent onboarding card directing users directly to `Settings.ACTION_MANAGE_WRITE_SETTINGS`.
- **Fully Localized:** All user-facing strings, notifications, and duration formats are externalized into Android string resources (`strings.xml`).

---

## 🏗️ Architecture & Technology Stack

- **Platform:** Android 14+ (minSdk 26, targetSdk 34, compileSdk 34)
- **UI Framework:** Jetpack Compose with Material 3 Design
- **Architecture Pattern:** Clean Architecture (Domain, Data, UI) + MVVM
- **Background Service:** Android Foreground Service with low-priority ongoing status notification and instant "Stand Down" action.
- **Broadcast Receivers:** Runtime power receiver in the service + manifest receiver that restarts the service after a reboot or app update.
- **Testing:** 100% JVM unit testability via `SystemSettingsAdapter` and Robolectric + Jetpack Compose UI test suite.

---

## 🚀 Building & Testing

Requires JDK 17 or 21 and an Android SDK (`ANDROID_HOME`) with platform 34.

### Run Tests
```bash
./gradlew testDebugUnitTest
```

### Build APK
```bash
./gradlew assembleDebug
```
The output debug APK will be generated at:
`app/build/outputs/apk/debug/SmartTimeout-debug.apk`

---

## 📄 License
Internal / Proprietary - LJUG
