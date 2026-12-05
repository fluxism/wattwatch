# WattWatch

**Process Explorer & Battery Drain Forensics for Android, powered by Shizuku.**

WattWatch brings hardware-level power attribution, live wakelock inspection, wakeup alarm & JobScheduler profiling, crash-loop detection, and reversible one-tap **Quarantine** controls to stock, unrooted Android devices using [Shizuku](https://github.com/RikkaApps/Shizuku) (UID 2000 `shell`, with optional UID 0 `root` kernel wakeup source enrichment).

## Key Capabilities
- **Live Pulse:** Real-time mA / Wattage draw sparkline, battery temperature & thermal throttling status, live Doze/Wakefulness badge, currently held system wakelocks (with live durations and `WorkSource` chains), top CPU consumers, and live crash-loop / thermal event detection via `READ_LOGS`.
- **Process Explorer:** Searchable, filterable, sortable live running process inspector combining `IActivityManager` (PIDs, importance, PSS/Private Dirty RAM), `cpuinfo`, `batterystats`, App Standby Buckets, and a weighted **Offender Score (0–100)**.
- **Battery Forensics:** On-device Battery Historian powered by direct `IBinder.dump()` streaming — Deep Sleep vs. Screen-Off Awake bar, subsystem mAh attribution (Wi-Fi, Cellular, CPU, Display, Audio, Camera, GNSS), cumulative App & Kernel wakelocks, AlarmManager wakeups, JobScheduler loops, and persisted **Baseline Delta / Sleep Session** comparisons.
- **Reversible Quarantine Engine:** Safely throttle offending apps with automatic state backup & one-tap rollback:
  - *Soft Throttle:* Moves app to `RESTRICTED` standby bucket and removes Doze whitelist exemption.
  - *Strict Quarantine:* Denies `RUN_ANY_IN_BACKGROUND` and `WAKE_LOCK` AppOps + force-stops package.
  - *Deep Freeze:* OS-level package suspension (`setPackagesSuspendedAsUser`).
  - Hardcoded critical system guardrails prevent accidental self- or system-lockout.

## Architecture
- `:app` — Jetpack Compose (Material 3, strictly light precision telemetry theme, foldable-adaptive NavigationRail / BottomBar), SQLite persistence, and Shizuku `ForensicsUserService` communicating over AIDL (`IForensicsService.aidl`) with `ParcelFileDescriptor` pipe streaming.
- `:hidden-api` — Compile-only Android framework stubs (`ServiceManager`, `IActivityManager`, `IAppOpsService`, `IUsageStatsManager`, `IDeviceIdleController`, `IPackageManager`).

## Building
```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Requires Android SDK 37 (`minSdk 30`), JDK 17+, and Shizuku running on device.
