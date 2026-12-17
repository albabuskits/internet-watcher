# NetScope — Per-SSID Android Network Monitor

NetScope is a native Kotlin + Jetpack Compose Android application inspired by GlassWire, built specifically to solve one missing capability on Android: **tracking internet data consumption per installed application separately for every Wi-Fi SSID (network identity) and separately for mobile data**.

Instead of lumping all Wi-Fi consumption together, NetScope isolates every network (`FFRA2`, `DUN#2`, `Home_5G`, `SIM 1`, `SIM 2`) and lets you switch your active filter anywhere across the app.

---

## Core Features

1. **Per-SSID Accounting Engine (`engine/`)**
   - Combines `ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)`, `WifiInfo`, `SubscriptionManager` / `TelephonyNetworkSpecifier`, and differential snapshots from `NetworkStatsManager`.
   - Generates privacy-preserving SHA-256 `stableIdentity` keys (including BSSID + security type when available so two different routers sharing the same SSID stay separated). Never stores or exposes Wi-Fi passwords.
   - Implements anchor-window rollover (preventing Android's historical bucket rotation drops), counter-reset clamping, device-reboot detection, unattributed gap buckets (never inventing SSIDs for offline gaps), and shared-UID grouping.
2. **Global Network Selector**
   - Filter every screen (`Dashboard`, `Apps`, `App Details`, `Networks`, `Statistics`, `Charts`) by `All Networks`, `All Wi-Fi`, any individual Wi-Fi SSID (`FFRA2`, `DUN#2`, `Home_5G`), `Mobile Data`, `SIM 1`, or `SIM 2`.
   - Persists your last selected filter in DataStore.
3. **GlassWire-Inspired Material 3 UI (`ui/`)**
   - **Dashboard**: Today & Month totals, Active Network & Live DL/UL speed, Wi-Fi vs Mobile split, 7-day Vico chart, Top 5 Apps, Recent Network Sessions.
   - **Apps & App Details**: Installed app discovery via `PackageManager`, search, 5 sort modes, per-app Daily/Weekly/Monthly graphs, per-SSID table (`FFRA2` vs `DUN#2` vs `Home_5G` vs `Mobile`), and Shared UID disclosure.
   - **Networks & Network Dashboard**: Permanent history of all discovered Wi-Fi & Mobile networks (never deleted when out of range), session counts, top apps per SSID, and custom network labeling.
   - **Live Traffic & Persistent Notification Bar**: Real-time `TrafficStats` DL/UL speed waveform, foreground service (`specialUse`) with persistent top notification showing live speeds (switchable between **Bytes/s** and **Bits/s** from the app or notification action) and Today's collected **Wi-Fi** & **Mobile** totals, plus live accounting audit log.
   - **Statistics & Validation Report**: Last Hour, Today, Yesterday, 7 Days, 30 Days, This Month, Previous Month, Custom Date Range, plus a live comparison against Android's system-reported totals and Phase 1 Feasibility Probe status.
   - **Usage Explorer (custom date-range bars)**: pick any two dates and read usage as a scrollable bar chart with three switchable groupings — **by time** (auto day → week → month buckets for long ranges, with a manual Day/Week/Month switch), **by Wi-Fi SSID / SIM**, and **by app** — each bar tappable with an exact Download/Upload value and a full byte breakdown list underneath. Picked dates are resolved as full local calendar days, so time zones never clip the first or last hours.
   - **In-app update prompt**: every `main` CI build is published to GitHub Releases; the app checks that feed on launch/resume and shows an "Update available" dialog with the release notes, downloads the signed APK, and hands it to the system installer — no manual APK hunting.
   - **Reliable backup & restore**: **Save backup to phone storage** creates a consistent single-file SQLite snapshot (`VACUUM INTO`) and lets you save it anywhere via the system file picker (Downloads, Documents, SD card, etc.). **Restore from backup file** validates the file, confirms before replacing local data, restores it, and restarts the app so the restored history loads cleanly. CSV exports remain available separately (CSV is for spreadsheets, not restore).
   - **Crash-safe accounting**: Room transactions and exclusive backup/restore are serialized through a gate, and in-flight accounting transactions are shielded from mid-flight cancellation so cancelling a worker, service, or ViewModel can no longer trigger `Cannot perform this operation because there is no current transaction`. Background loops log/retry transient failures instead of crashing.
   - **Adaptive layouts for phones, tablets, and Android TV**: compact widths use bottom navigation, while medium/expanded widths (tablets, landscape phones, TVs) use a scrollable navigation rail with content capped to a readable width and centered. The manifest includes a Leanback launcher entry, TV banner, and `touchscreen required=false`, and interactive elements show a visible focus ring for D-pad remotes.
4. **Data Limits, Alerts, Export & Local Backup**
   - Configure monthly limits globally, per SSID, for Mobile Data, or per app-on-SSID with Warning (e.g. 80%) and Critical (95%) notifications.
   - Export Apps, Networks, and Historical Session reports to CSV, and create/restore validated local SQLite backups — 100% offline, no account or cloud required.

---

## Technical Feasibility & Honest Android Limitations

See [docs/TECHNICAL_FEASIBILITY.md](docs/TECHNICAL_FEASIBILITY.md) for the complete Phase 1 API research matrix (verified against AOSP `android-35` sources):

- **No Native Per-SSID History in Android SDK:** `NetworkStatsManager` has no SSID parameter; NetScope records session-anchored cumulative deltas forward from installation. Pre-install traffic cannot be attributed retroactively to specific SSIDs.
- **SSID Visibility Requires Location Access:** On Android 10–15, `WifiInfo.getSSID()` / `BSSID` are redacted unless `ACCESS_FINE_LOCATION` and the device Location toggle are enabled. When redacted, NetScope cleanly marks sessions as `REDACTED_SSID` (`Estimated`).
- **Dual-SIM Restrictions (Android 10+):** `TelephonyManager.getSubscriberId()` requires privileged permissions; NetScope separates `SIM 1` / `SIM 2` during live sessions on API 30+ via `TelephonyNetworkSpecifier` + `SubscriptionManager` when `READ_PHONE_STATE` is granted.
- **Shared UIDs:** Android reports counters per Linux UID; apps declaring `sharedUserId` are grouped transparently as `Shared UID (N apps)`.
- **Per-App Blocking Is Not Included:** Standard non-root, non-VPN apps cannot block other apps' sockets or per-app Wi-Fi/mobile data; stock Android exposes no public API for it (the app includes this note in Settings and shows no blocking controls). NetScope provides tracking, limits, and alerts rather than firewall blocking, and preserves compatibility with the user's own VPN. A clearly disclosed local-VPN or rooted approach could be evaluated in a future release with explicit user consent.

---

## Technology Stack

- **Language:** Kotlin 2.0.21
- **UI:** Jetpack Compose + Material Design 3 + Navigation Compose + Vico Charts (`2.0.1`)
- **Architecture:** Clean Architecture + MVVM + Hilt DI
- **Persistence:** Room (`2.7.2`) with tested migrations (`1 -> 2`) + DataStore Preferences (`1.1.1`)
- **Background:** WorkManager (`HiltWorker`) + Foreground Service (`specialUse`) + `BootCompletedReceiver`
- **Min SDK:** 26 (Android 8.0) • **Target / Compile SDK:** 35 (Android 15)

---

## Building APKs with GitHub Actions

This repository includes `.github/workflows/android-build.yml` to run tests, lint, and build both **Debug** and **Signed Release** APKs automatically in GitHub Actions:

1. Push to `main` (or manually trigger **Actions → Build NetScope Android APKs → Run workflow**).
2. Download the workflow artifacts:
   - `netscope-debug-apk` (`app-debug.apk`)
   - `netscope-release-apk` (`app-release.apk`)
3. Pushes to `main` also publish the signed APK to **GitHub Releases** (`v<versionName>`). Installed apps poll `releases/latest`, so the "Update available" prompt appears automatically after a new build.
4. *(Recommended)* To sign release builds with your own permanent keystore, add repository secrets:
   - `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
   If unset, the workflow generates a throwaway keystore per run so release APKs still build out of the box — but those APKs **cannot update each other**, because Android only accepts an update signed with the same key.

### Permanent release signing & in-place updates

For a release APK that can be upgraded on-device forever, configure the four secrets above with **one** keystore and keep a safe backup of it:

```bash
# Generate once (store the .jks + password somewhere safe, never commit them)
keytool -genkeypair -keystore netscope-release.jks -alias netscope \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass '<password>' -keypass '<password>' \
  -dname "CN=NetScope, OU=Mobile, O=NetScope, L=Local, S=Local, C=US"

base64 -w0 netscope-release.jks | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD
gh secret set KEY_ALIAS --body netscope
gh secret set KEY_PASSWORD
```

Every CI build then shares the same signing certificate, so `adb install -r app-release.apk` (or a normal Android package install) upgrades the app in place and keeps its data. Losing this keystore means future builds can no longer update the installed app.

### Local Test Verification (JVM)
```bash
./gradlew testDebugUnitTest
```

### Installing the APK on Android
1. Download `app-release.apk` (or `app-debug.apk`) from GitHub Actions artifacts onto your Android device, or transfer via USB and run:
   ```bash
   adb install app-release.apk
   ```
2. Open **NetScope** and complete the **Permission Onboarding** checklist:
   - Grant **Usage Access** (`PACKAGE_USAGE_STATS`).
   - Grant **Fine Location** & ensure **System Location** is ON so Android stops redacting Wi-Fi SSIDs.
   - Optionally grant **Phone State** (for `SIM 1` / `SIM 2` labels), **Notifications** (for data alerts), and **Unrestricted Battery**.
