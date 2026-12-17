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

- [ ] **Step 5: Push to GitHub & Run Release Workflow**
  - Verify `git diff` and commit all changes cleanly to `main`.
  - Push to `origin main` and monitor `.github/workflows/android-build.yml` until tests, lint, APK builds, and `v1.7.0` GitHub Release complete successfully.
