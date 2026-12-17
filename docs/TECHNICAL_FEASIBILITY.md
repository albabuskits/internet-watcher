# NetScope — Phase 1 Technical Feasibility & Accounting Architecture

**Target Platform:** Native Android (API 26–35, Android 8.0–Android 15)  
**Primary Goal:** Track internet data consumption per installed application **separately for every Wi-Fi SSID (network identity)** and **separately for mobile data**, without merging Wi-Fi usage into a single undifferentiated bucket.

---

## 1. Executive Summary of Feasibility

| Question | Finding on Standard Non-Rooted Android (API 26–35) | NetScope Solution |
|---|---|---|
| Does `NetworkStatsManager` provide per-UID Wi-Fi and Mobile traffic? | **Yes**, via `querySummary(TYPE_WIFI / TYPE_MOBILE, null, start, end)` when `PACKAGE_USAGE_STATS` is granted by the user. | Primary kernel/eBPF per-UID traffic source. |
| Does `NetworkStatsManager` expose historical per-SSID usage? | **No.** Public Android SDK (`NetworkTemplate.MATCH_WIFI`) has **no SSID or BSSID filter**. (API 31+ `subscriberId` on Wi-Fi applies only to carrier/Passpoint subscriptions.) | **Session-Anchored Differential Snapshotting** combining `NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` events + `NetworkStatsManager` cumulative deltas persisted in Room. |
| Does `TrafficStats.getUidRxBytes(uid)` work for other apps? | **No** since Android 7.0 (API 24); returns `TrafficStats.UNSUPPORTED` (`-1`) for other UIDs. | `TrafficStats` is used strictly for **device-wide live DL/UL speeds** (`getTotalRxBytes`, `getMobileRxBytes`), never summed into Room totals. |
| Can `VpnService` reveal per-packet originating UIDs automatically? | **Only partially & with severe tradeoffs.** Requires API 29+ (`ConnectivityManager.getConnectionOwnerUid`), TCP/UDP only, cannot run alongside a user's real VPN, and adds userspace NAT overhead. | **Not used as primary collector** to avoid breaking user VPNs, battery drain, and double-counting. All tradeoffs are documented and surfaced in Diagnostics. |
| Can dual-SIM mobile usage (`SIM 1` vs `SIM 2`) be separated? | `TelephonyManager.getSubscriberId()` requires `READ_PRIVILEGED_PHONE_STATE` on API 29+, blocking historical per-SIM `NetworkStatsManager` queries for third-party apps. | On API 30+, `TelephonyNetworkSpecifier.getSubscriptionId()` + `SubscriptionManager` identifies the active data SIM slot during live sessions, attributing session deltas to `SIM 1` / `SIM 2` while falling back honestly to combined `Mobile Data` when unavailable. |
| How are shared-UID apps handled? | Android accounts traffic by Linux **UID**, not individual APK package when `sharedUserId` is used. | Never split arbitrarily; apps sharing a UID are grouped and labeled `Shared UID (N apps)` with full member disclosure. |

---

## 2. Android API Investigation (Verified Against AOSP `android-35` SDK)

### 2.1 `NetworkStatsManager` & `NetworkStats.Bucket`
- **`querySummary(networkType, subscriberId, startTime, endTime)`**:
  - Aggregates across `[startTime, endTime]` and yields per-UID buckets (`uid`, `rxBytes`, `txBytes`, `state`, `metered`, `roaming`, `defaultNetworkStatus`).
  - Includes `Process.SYSTEM_UID` (`1000`), `Bucket.UID_REMOVED` (`-4`), and `Bucket.UID_TETHERING` (`-5`) when `PACKAGE_USAGE_STATS` is granted.
  - Combines flushed historical buckets with the open live bucket (subject to system poll rate-limiting for unprivileged apps, typically ~15s–120s).
- **`queryDetails` / `queryDetailsForUid`**:
  - Returns time-series `NetworkStatsHistory` buckets.
  - **Limitation:** *"Since bucket length is in the order of hours, this method cannot be used to measure data usage on a fine grained time scale. Only includes buckets whose entire time period is included between startTime and endTime. Doesn't interpolate or return partial buckets."* (Typically ~2-hour buckets).
  - Therefore `queryDetails` alone **cannot** separate a 5-minute connection on `FFRA2` from a subsequent connection on `DUN#2` inside the same 2-hour window.

### 2.2 `TrafficStats`
- `getUidRxBytes(uid)` / `getUidTxBytes(uid)` return `UNSUPPORTED (-1)` for any UID other than `Process.myUid()`.
- `getTotalRxBytes()`, `getTotalTxBytes()`, `getMobileRxBytes()`, `getMobileTxBytes()` return monotonic device counters since last boot (reset on reboot) and are suitable for 1-second live speed calculation (`deltaBytes / deltaSeconds`).

### 2.3 `ConnectivityManager`, `WifiManager`, `WifiInfo` & SSID Access Restrictions
- **Android 8–9 (API 26–28):** `WifiManager.connectionInfo` + `ConnectivityManager.registerNetworkCallback` provide SSID/BSSID with `ACCESS_WIFI_STATE` and location permission (`ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`).
- **Android 10–11 (API 29–30):** `ACCESS_FINE_LOCATION` and system Location toggle are required for `WifiInfo.getSSID()` / `getBSSID()`.
- **Android 12–15 (API 31–35):**
  - `WifiManager.connectionInfo` is deprecated.
  - Must register `ConnectivityManager.NetworkCallback(NetworkCallback.FLAG_INCLUDE_LOCATION_INFO)`.
  - Without `FLAG_INCLUDE_LOCATION_INFO` (or without `ACCESS_FINE_LOCATION` + Location toggle ON), `WifiInfo.makeCopy(redactions)` strips `mWifiSsid` (`<unknown ssid>`) and `mBSSID` (`02:00:00:00:00:00`).
  - `NEARBY_WIFI_DEVICES` (API 33+) with `neverForLocation` does **not** unblock `WifiInfo.getSSID()` inside `NetworkCapabilities`; `ACCESS_FINE_LOCATION` remains necessary for SSID retrieval.
  - `WifiInfo.getCurrentSecurityType()` (API 31+) provides non-sensitive security metadata (`OPEN`, `PSK`, `SAE`, `EAP`, etc.) useful for network identity differentiation.

### 2.4 `VpnService` & `ConnectivityManager.getConnectionOwnerUid()`
- Introduced in API 29 (`getConnectionOwnerUid(protocol, local, remote)`):
  - Requires being the **currently active VPN service**.
  - Supports `IPPROTO_TCP` and `IPPROTO_UDP` only; returns `Process.INVALID_UID (-1)` for unsupported protocols or unmatched kernel sockets.
  - Incompatible with any other VPN app active on the device (Android permits only one active VPN tunnel at a time).
  - Requires full userspace packet forwarding if intercepting all routes.
- **Architectural Decision:** Do not hijack the device VPN slot for passive monitoring. Use `NetworkStatsManager` + `NetworkCallback` session differential accounting as the canonical engine, keeping zero VPN conflict and low battery impact.

---

## 3. Per-SSID Accounting Engine Architecture

### 3.1 Persistent Network Identity (`stableIdentity`)
Never store Wi-Fi passwords. Compute a deterministic SHA-256 `stableIdentity`:
- **Wi-Fi with valid SSID & BSSID:** `sha256("wifi|ssid=<normalizedSsid>|sec=<securityType>|bssid=<normalizedBssid>")`
  - Two physically different routers sharing `"OfficeWiFi"` receive **distinct `NetworkEntity` records** because their BSSIDs differ.
  - UI surfaces a short BSSID suffix (e.g., `OfficeWiFi (a4:2b)`) only when multiple distinct records share the same display SSID.
  - Multi-AP mesh networks can optionally be linked/grouped by the user in the Networks screen without losing underlying audit snapshots.
- **Wi-Fi with redacted SSID (`<unknown ssid>`):** `sha256("wifi|redacted")` (`Unknown Wi-Fi Network`), flagged with `MeasurementQuality.REDACTED_SSID` and `ConfidenceLevel.LOW_ESTIMATED`.
- **Mobile with resolved SIM (`SIM 1` / `SIM 2` via `TelephonyNetworkSpecifier` + `SubscriptionManager`):** `sha256("mobile|slot=<simSlotIndex>|sub=<subscriptionId>")`.
- **Mobile without slot resolution:** `sha256("mobile|all")` (`Mobile Data`).
- **Unattributed Background/Reboot Gap:** `sha256("gap|wifi")` or `sha256("gap|mobile")` (`Unattributed Wi-Fi (Offline Gap)` / `Unattributed Mobile (Offline Gap)`).

### 3.2 Anchor-Fixed Differential Snapshotting
To avoid bucket-rotation drops in Android's `/data/system/netstats` retention window:
1. Maintain a fixed `anchorMillis` (e.g., midnight 24–48 hours ago) in `AccountingStateEntity`.
2. Every poll at `now`:
   - Query `S_now = NetworkStatsManager.querySummary(transportType, null, anchorMillis, now)` per UID.
   - Compare each UID's `(rx, tx)` against persisted `lastBaseline(transportType, uid)`:
     - If `S_now >= baseline`: `delta = S_now - baseline`.
     - If `S_now < baseline`: **Counter Reset detected** (`DiagnosticEvent`), emit `0` (never negative), reset baseline to `S_now`.
3. Once every 24h (`now - anchorMillis > 48h`), perform an **atomic anchor rollover** at `T_roll`:
   - Flush final deltas using `anchorOld`, then immediately capture baseline using `anchorNew` at the exact same timestamp `T_roll` without emitting delta.

### 3.3 Session Lifecycle & Safeguards
1. **Connect (`FFRA2`):** Close any stale session -> open `NetworkSessionEntity` for `FFRA2` -> capture entry baseline snapshot.
2. **Active Polling:** Foreground Service (optional live mode) + WorkManager (`15 min` periodic fallback) record incremental `TrafficSnapshotEntity` + update `UsageAggregateEntity` (`dateEpochDay`, `hourOfDay`).
3. **Network Switch (`FFRA2` → `DUN#2` or `Wi-Fi` → `Mobile`):**
   - Immediately snapshot & attribute pre-switch traffic to `FFRA2`.
   - Close `FFRA2` session (`endTime = switchTime`).
   - Open `DUN#2` session and record boundary baseline.
   - Note: Because Android's kernel eBPF poll can lag by ~1–15s on rapid switches, transition boundary snapshots are tagged `ConfidenceLevel.MEDIUM_BOUNDARY_DELAYED` unless verified stable.
4. **Device Reboot / Process Death Reconciliation:**
   - Persist `lastBootApprox = currentTimeMillis - elapsedRealtime` and `lastElapsedRealtime`.
   - On restart/reboot: if `delta > 0` occurred while the app was not running, check if the active network is unchanged across a short gap (< 20 min) or changed/rebooted. If the active network identity cannot be verified for that gap, assign the gap delta to **`Unattributed Wi-Fi / Mobile (Background Gap)`** — never guess an SSID!

---

## 4. Known Limitations (Transparently Surfaced in UI)

1. **Pre-Install History:** Android cannot retroactively tell which SSID carried historical usage from before NetScope was installed. Pre-install totals belong to `Unattributed Wi-Fi` / `Mobile Data` if imported, or tracking starts cleanly from installation forward.
2. **Rapid Switch Bleed (~1–15s):** `NetworkStatsManager` polls kernel eBPF maps with system rate-limiting for non-privileged apps; bytes flushed right around a Wi-Fi switch can carry minor boundary uncertainty.
3. **SSID Access Requires Location Permission + Toggle:** Android 10–15 redacts Wi-Fi SSID/BSSID unless `ACCESS_FINE_LOCATION` and system Location Services are enabled.
4. **Shared UID Apps:** Android exposes stats per UID, not per APK when multiple apps declare the same `sharedUserId`.
5. **Dual-SIM Pre-Install / Unprivileged Restrictions:** On Android 10+, `READ_PRIVILEGED_PHONE_STATE` is blocked for third-party apps; per-SIM attribution works for live sessions (API 30+) via `TelephonyNetworkSpecifier`, not historical OS queries.
6. **App Traffic Blocking (Not Included):** Standard non-root, non-VPN apps cannot block another app's Wi-Fi or mobile data; stock Android exposes no public API for it. NetScope enforces **usage tracking, alerts, and data limits**, not firewall blocking, keeps no blocking controls, and states this limitation in Onboarding and Settings.
