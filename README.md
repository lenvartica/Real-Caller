# Real Caller

A modern, privacy-first Android Phone & Dialer application built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, and native **Android Telecom** (`InCallService`, `CallScreeningService`, `RoleManager`, `ContactsContract`, `CallLog`, `SubscriptionManager`, and `BlockedNumberContract`).

---

## Architecture & Telephony Integration

### Layered Architecture
- **Data (`com.example.data.*`)**
  - `ContactsRepository`: Reads/writes directly to `ContactsContract` (Contacts, StructuredName, Phone, Email, Starred) with a `ContentObserver` reactive `Flow`.
  - `CallLogRepository`: Queries and deletes directly from `CallLog.Calls.CONTENT_URI` with a `ContentObserver` reactive `Flow`.
  - `BlockedNumbersRepository`: Persists blocked numbers in Room (`AppDatabase`) and syncs with system `BlockedNumberContract.BlockedNumbers` whenever Real Caller holds the default dialer role.
  - `PreferencesRepository`: DataStore Preferences for theme mode (`SYSTEM` / `LIGHT` / `DARK`), dialpad tones/haptics, dual-SIM behavior, contact sort/name format, call history grouping/duration, and notification toggles.
  - `AppDatabase` (Room + KSP): Stores app-owned metadata only (`QuickReplyEntity`, `FavoriteMetadataEntity`, `BlockedNumberEntity`). Contacts and call logs are never duplicated or uploaded.
- **Telephony (`com.example.telephony.*`)**
  - `RoleAndPermissionHelper`: Handles `RoleManager.ROLE_DIALER` (Android 10+) and `TelecomManager.ACTION_CHANGE_DEFAULT_DIALER` (Android 8–9), `RoleManager.ROLE_CALL_SCREENING`, Android 14+ `NotificationManager.canUseFullScreenIntent()`, and `TelecomManager.placeCall`.
  - `RealCallerInCallService`: Registered with `BIND_INCALL_SERVICE`, `IN_CALL_SERVICE_UI=true`, and `IN_CALL_SERVICE_RINGING=true`. Streams live `android.telecom.Call` updates and `CallEndpoint` (API 34+) / `CallAudioState` (API 26–33) into `CallManager`.
  - `RealCallerScreeningService`: Screens incoming calls against `BlockedNumbersRepository` and rejects blocked callers silently.
  - `CallNotificationManager` + `DialerActionReceiver`: Posts `NotificationCompat.CallStyle.forIncomingCall` (with `fullScreenIntent` to `CallActivity`) and `CallStyle.forOngoingCall` notifications, plus missed call alerts.
  - `CallActivity`: Dedicated single-task activity with `setShowWhenLocked(true)` / `setTurnScreenOn(true)` for locked and unlocked devices, surviving screen rotation and process recreation via `CallManager` state.
  - `DualSimRepository`: Inspects `TelecomManager.callCapablePhoneAccounts` and `SubscriptionManager.activeSubscriptionInfoList` for SIM slot labels, airplane mode, and SIM availability.
- **Presentation (`com.example.ui.*`)**
  - Adaptive navigation (`NavigationBar` on compact screens, `NavigationRail` on medium/expanded widths) across **Recents · Contacts · Keypad**, plus **Contact Detail**, **Settings**, **Blocked Numbers**, and **Quick Replies**.
  - Edge-to-edge layout (`enableEdgeToEdge()`) with `WindowInsets` support for gesture and 3-button navigation.

---

## Build & Run Instructions

### Prerequisites
- Android SDK Platform 36 (`minSdk = 26`, `targetSdk = 36`)
- JDK 11+

### Commands
- Build debug APK:
  ```bash
  ./gradlew :app:assembleDebug
  ```
- Run JVM & Robolectric unit tests:
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```

---

## Testing Instructions (Emulator & Physical Device)

1. **Default Dialer Setup**
   - Launch **Real Caller**, tap **Make default** on the Recents banner (or go to **Settings → Make default**), and confirm the system `RoleManager` prompt.
   - On Android 14+, verify **Settings** shows no warning about full-screen incoming call intents; if disabled, tap **Allow** to grant `USE_FULL_SCREEN_INTENT`.
2. **Emulator Call Simulation**
   - Open the Android Emulator Extended Controls (**Phone** tab) or run via `adb` telnet console:
     - Simulate incoming call: `adb emu gsm call +15550199`
     - Accept/disconnect remotely: `adb emu gsm accept +15550199` / `adb emu gsm cancel +15550199`
   - Test `tel:` deep link:
     ```bash
     adb shell am start -a android.intent.action.DIAL -d tel:+15550100
     ```
3. **Dual-SIM Notes**
   - Multi-SIM pickers (`Keypad` SIM chip, per-call SIM prompt, and `Settings → Dual-SIM`) appear automatically when `TelecomManager.callCapablePhoneAccounts` returns 2+ active accounts (`READ_PHONE_STATE` granted).
   - Single-SIM devices and single-SIM emulators hide the multi-SIM selector gracefully without placeholder slots.

---

## Manual QA Checklist

> Note: Device/emulator telephony hardware behavior below is marked **to verify** on a live emulator or physical SIM device, as automated JVM/Robolectric tests do not exercise live cellular modem or Telecom binder IPC.

- [ ] **Default Dialer Selection** — *to verify*: Prompt via `RoleManager` (`ROLE_DIALER` on API 29+, `ACTION_CHANGE_DEFAULT_DIALER` on API 26–28) persists and updates status in Recents & Settings.
- [ ] **Outgoing Calls** — *to verify*: Place call from Keypad, Recents, Contact Detail, and external `tel:` URI via `TelecomManager.placeCall`; verify active call UI opens and transitions Dialing → Active → Ended.
- [ ] **Incoming Calls (Unlocked & Locked)** — *to verify*: Receive call with screen locked and unlocked; verify `CallStyle` full-screen intent launches `CallActivity`, Answer connects audio, Decline rejects.
- [ ] **Quick-Reply SMS** — *to verify*: Tap **Message** on incoming call, grant `SEND_SMS` when prompted, confirm SMS dispatches and call declines.
- [ ] **In-Call Controls & Audio Routing** — *to verify*: Verify Mute, Speaker, Bluetooth/Headset route picker (`CallEndpoint` on API 34+, `CallAudioState` on API 26–33), DTMF keypad tones, Hold/Unhold (disabled with explanation if carrier unsupported), Add Call, Swap/Merge, and End Call.
- [ ] **Lifecycle & Rotation** — *to verify*: Rotate device and background/re-open `CallActivity` during an active call; confirm live duration and call controls remain synced.
- [ ] **Call Log Sync & Filters** — *to verify*: Verify All / Incoming / Outgoing / Missed filters, duration display, SIM badge, delete single entry, and clear history.
- [ ] **Contacts CRUD** — *to verify*: Create, edit, favorite/unfavorite, search, fast-scroll A–Z scrubbing, and delete contact via `ContactsContract`.
- [ ] **Call Screening / Blocked Numbers** — *to verify*: Block a number, enable Call Screening / Default Dialer, and confirm incoming call from blocked number is rejected silently.
- [ ] **Dual SIM** — *to verify*: Switch preferred SIM or enable "Ask every call" on a dual-SIM device and verify SIM picker dialog & `EXTRA_PHONE_ACCOUNT_HANDLE`.
- [ ] **Permissions & Edge Cases** — *to verify*: Deny and permanently deny permissions (verify "Open settings" path), enable Airplane Mode, test device with no SIM, and verify Light / Dark / System themes.
