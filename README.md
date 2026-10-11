# Power Central (`com.ljug.power_central`)

**Power Central** is a native Android utility engineered to dynamically manage the global display screen timeout (`Settings.System.SCREEN_OFF_TIMEOUT`) based on real-time device power states (Battery vs. Plugged In), tailored specifically for multi-window, resizable Desktop Mode environments (such as Googlebook).

---

## ⚡ Core Features

- **Dynamic Power State Synchronization:** Automatically adjusts display timeout on `ACTION_POWER_CONNECTED` and `ACTION_POWER_DISCONNECTED` transitions.
- **Cached State Baseline Loop:** Safely caches the user's initial system timeout before making any modifications. Automatically restores the original baseline timeout whenever the service is stopped or stood down, with an explicit manual "Revert to System Baseline Defaults" action.
- **OS Conflict Fail-safes ("No Step-on-Toes Policy"):**
  - Detects `Settings.Global.STAY_ON_WHILE_PLUGGED_IN` (Developer Options Stay Awake) and alerts the user to prevent conflicting timeout behavior.
  - Monitors `PowerManager.isPowerSaveMode()` to respect Android's aggressive system battery saver policies without fighting the OS.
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
- **Broadcast Receivers:** Runtime power receiver + manifest receiver for `BOOT_COMPLETED` and power events.
- **Testing:** 100% JVM unit testability via `SystemSettingsAdapter` and Robolectric + Jetpack Compose UI test suite.

---

## 🚀 Building & Testing

### Run Tests
```bash
./gradlew testDebugUnitTest
```

### Build APK
```bash
./gradlew assembleDebug
```
The output debug APK will be generated at:
`app/build/outputs/apk/debug/PowerCentral-debug.apk`

---

## 📄 License
Internal / Proprietary - LJUG
