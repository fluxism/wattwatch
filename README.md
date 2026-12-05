# WattWatch

**Process Explorer & Battery Drain Forensics for Android, powered by Shizuku.**

WattWatch brings hardware-level power attribution, live wakelock inspection, wakeup alarm & JobScheduler profiling, crash-loop detection, and reversible one-tap **Quarantine** controls to stock, unrooted Android devices using [Shizuku](https://github.com/RikkaApps/Shizuku) (UID 2000 `shell`, with optional UID 0 `root` kernel wakeup source enrichment).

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
