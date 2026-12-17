# NetScope v1.7.0 Implementation TODO

> Progress tracker for current task. Each step is marked `[x]` immediately upon completion so work can resume seamlessly if interrupted.

## Steps

- [x] **Step 1: Domain & Preferences for Speed Units (`Bytes/s` vs `Bits/s`)**
  - Add `SpeedUnit` enum (`BYTES`, `BITS`) in `domain/model/Filters.kt`.
  - Add `formatBitsPerSecond` & `formatSpeed(bytesPerSecond, speedUnit)` in `domain/util/ByteFormatter.kt` (keeping existing defaults compatible).
  - Add `speedUnit` flow & `setSpeedUnit` to `PreferencesRepository` and `PreferencesManager` (DataStore key `speed_unit`).

- [x] **Step 2: Live Telemetry & Persistent Top Notification Bar**
  - Extend `LiveTrafficState` with `todayWifiBytes` and `todayMobileBytes` and refresh them in `LiveMonitorCoordinator` (and via `TrafficDao.sumTotalByTransport`).
  - Add `ACTION_TOGGLE_SPEED_UNIT` handling in `NetworkMonitorService` so users can toggle Bits/s ↔ Bytes/s directly from the notification action button.
  - Upgrade `NetScopeNotificationManager.buildLiveMonitorNotification(...)` to display:
    - Active network name + live Upload/Download speeds in the user's chosen unit (`Bytes/s` or `Bits/s`).
    - Collected Today Wi-Fi usage and Today Mobile data usage (both in compact text and clean expanded `BigTextStyle`).
    - Action button to toggle `Bits/s` ↔ `Bytes/s` right from the notification shade.
  - Auto-start/sync `NetworkMonitorService` cleanly when `liveNotificationEnabled` is enabled and permissions allow (in `MainActivity` / `SettingsViewModel` / `LiveTrafficViewModel`) without breaking existing lifecycle safety.

- [x] **Step 3: UX/UI Polish Across Screens (Preserving Existing Data Flow)**
  - Expose `speedUnit` and `toggleSpeedUnit()` / `setSpeedUnit()` cleanly in `DashboardViewModel`, `LiveTrafficViewModel`, and `SettingsViewModel` (and `LiveSpeedSparklineChart` unit support).
  - Polish `DashboardScreen`: replace static tutorial wall with a compact dismissible/collapsible tip, add live speed unit toggle pill + Today Wi-Fi/Mobile summary inside the hero card, and refine KPI & list cards.
  - Polish `LiveTrafficScreen`: add speed unit toggle, Today Wi-Fi/Mobile collected usage card, and unit-aware waveform chart.
  - Polish `AppsScreen`: add filtered usage summary pill and relative share progress bar on app rows.
  - Polish `NetworksScreen`: add summary overview card above network history list.
  - Polish `SettingsScreen`: add Speed Display Unit selector (`Bytes/s` vs `Bits/s`), section icons/hierarchy polish, and keep all backup/restore/CSV/limits/permissions & honest non-root/non-VPN blocker note intact.

- [x] **Step 4: Tests, Versioning (`v1.7.0`), Docs & Workflow Prep**
  - Add unit tests for `SpeedUnit` & `ByteFormatter.formatSpeed(..., SpeedUnit.BITS)` / `formatBitsPerSecond`.
  - Update `app/build.gradle.kts` to `versionCode = 8`, `versionName = "1.7.0"` (keeping `applicationId = "com.netscope.watcher"` and release signing config intact for seamless in-place updates).
  - Update `.github/workflows/android-build.yml` release notes for `v1.7.0` and `README.md` if applicable.

- [x] **Step 5: Push to GitHub & Run Release Workflow**
  - Verify `git diff` and commit all changes cleanly to `main`.
  - Push to `origin main` and monitor `.github/workflows/android-build.yml` until tests, lint, APK builds, and `v1.7.0` GitHub Release complete successfully.

---

# NetScope v1.8.0 Implementation TODO (Update Notification & Download Progress)

- [x] **Step 6: Update Model, Download Progress & ETA Estimator, and Repository**
  - Extend `UpdateInfo` with `apkSizeBytes: Long? = null` and add `DownloadProgress` model (downloaded bytes, total bytes, percentage, bytes/sec, estimated remaining time).
  - Add pure helper `DownloadProgressTracker` (calculates smoothed speed and ETA millis cleanly, unit-testable).
  - Update `UpdateRepository` / `UpdateRepositoryImpl` to parse GitHub asset `size`, resolve `contentLengthLong` fallback, and stream download progress via `onProgress`.
  - Persist `lastNotifiedUpdateVersion` & `lastUpdateCheckMillis` in `PreferencesRepository` / `PreferencesManager` to avoid duplicate update notifications.

- [x] **Step 7: New-Version Notification Bar Alert & Background Check**
  - Add `CHANNEL_APP_UPDATES` and `notifyUpdateAvailable` / `cancelUpdateNotification` in `NetScopeNotificationManager` (plus string resources in `strings.xml`).
  - Wire `MainActivity` (`EXTRA_OPEN_UPDATE` in `onCreate` & `onNewIntent`) and `MainViewModel` so tapping the update notification opens/re-shows the update dialog, and discovering a newer version posts the notification once per version.
  - Also check for updates on a 6h throttle in `AccountingSyncWorker` so the user gets notified in the notification bar even when the app is closed.

- [x] **Step 8: Update Pop-Up Dialog with File Size, Percentage & ETA**
  - Update `UpdateUiState` in `MainViewModel` with `downloadProgress: DownloadProgress?`.
  - Upgrade `UpdateAvailableDialog` to show:
    - File size before and during download (e.g. `1.42 MB / 2.34 MB`).
    - Determinate `LinearProgressIndicator` + percentage (`61%`).
    - Estimated time remaining (`Est. remaining: 3s`) + live download speed.

- [x] **Step 9: Tests, Versioning (`v1.8.0`), Push & Release Workflow**
  - Add unit tests for `DownloadProgressTracker` / `DownloadProgress` percentage & ETA calculations.
  - Bump `app/build.gradle.kts` to `versionCode = 9`, `versionName = "1.8.0"` (keeping `applicationId = "com.netscope.watcher"` and permanent release signing).
  - Update `.github/workflows/android-build.yml` release notes for `v1.8.0`, push to `origin main`, and monitor workflow until `v1.8.0` release succeeds.

---

# NetScope v1.9.0 Implementation TODO (Live Status Bar Speed Number Icon)

- [x] **Step 10: Dynamic Status Bar Speed Bitmap Icon (`IconCompat.createWithBitmap`)**
  - Add `formatCompactSpeedParts(bytesPerSecond, unit)` in `ByteFormatter` (producing compact 2-line `(value, unit)` pairs for `Bytes/s` and `Bits/s`, with unit tests).
  - Create `StatusBarSpeedIconRenderer` rendering a crisp monochrome `96x96` `ARGB_8888` bitmap (`Color.WHITE` on `Color.TRANSPARENT`) with auto-fitted top value + bottom unit and caching.
  - Update `NetScopeNotificationManager.buildLiveMonitorNotification(...)` to use `.setSmallIcon(iconCompat)` rendered from live speed (`downloadBps + uploadBps`) in the user's selected `SpeedUnit` so the speed number appears directly in the top status bar when the notification shade is closed.

- [ ] **Step 11: Tests, Versioning (`v1.9.0`), Push & Release Workflow**
  - Add unit tests for `ByteFormatter.formatCompactSpeedParts(...)` in `DomainAndSpeedTest.kt`.
  - Bump `app/build.gradle.kts` to `versionCode = 10`, `versionName = "1.9.0"`, update `.github/workflows/android-build.yml` release notes, push to `origin main`, and verify the GitHub Actions build & `v1.9.0` release succeed.
