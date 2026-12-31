# WattWatch

**Process Explorer & Battery Drain Forensics for Android — Requires the Free Shizuku App.**

> [!IMPORTANT]
> **WattWatch requires [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) (free app) to function.**
>
> **What is Shizuku & why is it required?** Android blocks regular apps from reading system wakelocks, running process RAM/CPU diagnostics, Battery Historian logs, and app quarantine controls. **Shizuku** is a free, open-source Android helper app (available on [Google Play](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) and [GitHub](https://github.com/thedjchi/Shizuku/releases)) that safely unlocks those built-in system diagnostics using Android's Wireless Debugging — **no root, bootloader unlock, or computer required**. Without Shizuku running, only basic live hardware battery wattage can be displayed. *(After restarting your phone, open Shizuku and tap **Start** again.)*

WattWatch brings hardware-level power attribution, live wakelock inspection, wakeup alarm & JobScheduler profiling, crash-loop detection, and reversible one-tap **Quarantine** controls to stock, unrooted Android devices using Shizuku (UID 2000 `shell`, with optional UID 0 `root` kernel wakeup source enrichment).

## Requirements & Quick Shizuku Setup (2 Minutes, No Root or PC)
1. **Install the free Shizuku app** from [Google Play](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) or [GitHub Releases](https://github.com/thedjchi/Shizuku/releases).
2. **Turn on Developer options:** Open Android **Settings → About phone** and tap **Build number** 7 times.
3. **Connect to Wi‑Fi & enable Wireless debugging:** Open **Settings → System → Developer options** and switch on **Wireless debugging**.
4. **Pair & Start Shizuku:** Open **Shizuku → Start via Wireless debugging → Pairing**, enter the 6-digit pairing code in Shizuku's notification, then tap **Start**.
5. **Open WattWatch** and allow Shizuku access when prompted. *(After a phone reboot, simply open Shizuku and tap **Start** again.)*

## Measuring drain since unplug

Open **Forensics → Since last charge**. Each unplug WattWatch observes with Shizuku connected starts a new session, even after a partial charge. Tap **Refresh** to update battery drain, screen-off awake time, partial wake locks, alarm wakeups and per-app estimates. Android reports usage by UID, so apps sharing a UID share a row.

Turn on **Save checkpoint on unplug** to also save a checkpoint when the peak charge reaches your chosen minimum (initially 80%). This works with battery protection and leaves the phone’s charging limit alone. For background capture, turn on **Automatic Sleep Tracker** and keep Shizuku connected. If WattWatch missed the unplug or Android reset the counters, the next observed unplug starts a fresh comparison.

Manual checkpoints are independent. **Android BatteryStats** and **Subsystem Energy Breakdown** show cumulative estimates for Android’s reporting period, which can span several charges. Saving a checkpoint never clears system counters.

## In-App Help & Contextual Guides

Tap **WattWatch** in the top bar of any tab for an overview of the app, or tap any **ⓘ** icon, section heading, setting label, or metric tile to open a contextual explanation without changing any settings. Dismiss any guide with **Got it** or the system Back gesture.

For example, open **Processes**, select an app, and tap **Quarantine Presets** (or its info icon) to compare **Soft**, **Strict**, and **Freeze** before acting—since preset buttons, standby bucket chips, and policy switches take effect immediately.

[Setting labels](docs/screenshots/07-setting-help.png) · [Preset guide](docs/screenshots/08-quarantine-help.png) · [Dark theme](docs/screenshots/09-quarantine-help-dark.png)

## Screenshots

<table>
  <tr>
    <td align="center">
      <img src="docs/screenshots/01-live-pulse.png" width="220" alt="Live Pulse screen" /><br />
      <b>Live Pulse</b><br />
      <sub>Live wattage sparkline, wakelocks & CPU</sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/02-process-explorer.png" width="220" alt="Process Explorer screen" /><br />
      <b>Process Explorer</b><br />
      <sub>Offender scores, PSS RAM & standby buckets</sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/03-forensics.png" width="220" alt="Battery Forensics screen" /><br />
      <b>Battery Forensics</b><br />
      <sub>Deep sleep bar, baseline deltas & subsystems</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/screenshots/04-quarantine.png" width="220" alt="Quarantine and Rollback screen" /><br />
      <b>Quarantine Shield</b><br />
      <sub>Reversible containment & 1-tap rollback</sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/05-app-deep-dive.png" width="220" alt="App Deep-Dive Sheet" /><br />
      <b>App Deep-Dive</b><br />
      <sub>Granular buckets, AppOps, Doze & freeze</sub>
    </td>
    <td></td>
  </tr>
</table>

## Key Capabilities
- **Live Pulse:** Real-time mA / Wattage draw sparkline, battery temperature & thermal throttling status, live Doze/Wakefulness badge, currently held system wakelocks (with live durations and `WorkSource` / `WorkChain` blame attribution), top CPU consumers, and live crash-loop / thermal event detection via `READ_LOGS`.
- **Process Explorer:** Searchable, filterable, sortable live running process inspector combining `IActivityManager` (PIDs, importance, PSS/Private Dirty RAM), `cpuinfo`, `batterystats`, App Standby Buckets, and a weighted **Offender Score (0–100)**.
- **Process Logcat:** Inspect a bounded Logcat snapshot for any running process from an app's detail sheet—switch between PIDs, tap **Refresh** for the latest 80 entries (capped at 32,768 characters), or long-press to select and copy text. Log snapshots are excluded from saved baselines and exported reports, as logs may contain sensitive data.
- **Battery Forensics:** On-device Battery Historian powered by direct `IBinder.dump()` streaming — Deep Sleep vs. Screen-Off Awake bar, subsystem mAh attribution (Wi-Fi, Cellular, CPU, Display, Audio, Camera, GNSS), cumulative App & Kernel wakelocks, AlarmManager wakeups, JobScheduler loops, Markdown report export, and persisted **Baseline Delta / Zero-Polling Sleep Watchdog** sessions.
- **Reversible Quarantine Engine:** Safely throttle offending apps with automatic pre-quarantine state backup & one-tap rollback:
  - *Soft Throttle:* Moves app to `RESTRICTED` standby bucket and removes Doze whitelist exemption.
  - *Strict Quarantine:* Denies `RUN_ANY_IN_BACKGROUND` and `WAKE_LOCK` AppOps + force-stops package.
  - *Deep Freeze:* OS-level package suspension (`pm suspend`).
  - Hardcoded critical system guardrails prevent accidental self- or system-lockout.

## Architecture
- `:app` — Jetpack Compose (Material 3, strictly light precision telemetry theme, foldable-adaptive `NavigationRail` / `NavigationBar`), SQLite persistence, and Shizuku `ForensicsUserService` communicating over AIDL (`IForensicsService.aidl`) with `ParcelFileDescriptor` pipe streaming.
- `:hidden-api` — Compile-only Android framework stubs (`ServiceManager`, `IActivityManager`, `IAppOpsService`, `IUsageStatsManager`, `IDeviceIdleController`).

## Building
```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Requires Android SDK 37 (`minSdk 30`), JDK 17+, and Shizuku running on device.

## Releases & Signed APKs
Signed release APKs (`WattWatch-vX.Y.Z.apk`), `SHA256SUMS.txt`, and GitHub build provenance attestations are automatically built and published by [`.github/workflows/release.yml`](.github/workflows/release.yml) on every `v*` tag push or published GitHub Release. Download the latest signed APK from [GitHub Releases](https://github.com/fluxism/wattwatch/releases).
