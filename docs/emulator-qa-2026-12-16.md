# WattWatch emulator QA · December 16, 2026

**Per-process Logcat passed. Three existing issues remain open.** No WattWatch crash or ANR was observed. The only two Java crashes in the crash buffer were intentional failures of the disposable probe.

Tested the local 1.0.2 debug APK on Android 16 (API 36, Medium Phone API 36.1 Google Play x86_64 image), with Shizuku 13.6.0 running as ADB shell UID 2000. Used a disposable read-only AVD session, UI Automator taps and gestures, and independent ADB readbacks. Display sizes were 1080 × 2400 and 1900 × 2200. The wider configuration exercised the navigation rail. No physical device was used.

## Findings

| Priority | Reproduction and evidence | Recommended follow-up |
| --- | --- | --- |
| High | Start a running user app with a user Doze exemption, refresh, then use the recommended Soft Throttle action. Twice the exemption was removed and success shown, but Android reported bucket 10 (Active) instead of 45 (Restricted). Strict Quarantine also left bucket 10 while correctly stopping the app and ignoring both AppOps. An ordinary non-exempt app reached 45. | In ForensicsRepository.applyQuarantine, remove the exemption before setting the bucket, verify every requested change, and report partial failures. Verify rollback before deleting its record too. |
| High | Enable the tracker on a clean install. It starts the foreground service and saves checkpoints without requesting notification permission. Android showed POST_NOTIFICATIONS denied and the notification was missing from the shade. Granting permission via ADB and restarting the tracker exposed its notification and Stop action. | Request permission when enabling alerts on Android 13+ and explain the impact of denial. |
| Medium | Deliberately crash io.ww.probe twice. AndroidRuntime showed two process deaths (7488 and 9009). Pulse and the quarantine reason showed three. After older event entries rolled out, the count returned to two. CrashEventParser sums crash and am_crash records without deduplicating them. | Correlate package, PID and time across buffers before counting. Test both duplicate and rapid distinct crashes. |

## Logcat checks

[View the worker process on the emulator](screenshots/06-process-logcat.png)

| Check | Result |
| --- | --- |
| Open a running app and switch PIDs | Passed. The main process (7593) and worker (7609) shared UID 10237. Only main-only-one appeared in the first view and only child-only-1 in the second. Switching back restored the correct stream. |
| Refresh | Passed. A second main-process marker was absent before Refresh and present afterwards. The same test after Shizuku reconnection showed main-only-reconnect. |
| Missing or stale data | Passed. An empty buffer showed “No recent log entries.” Stopping a process outside WattWatch and refreshing removed its old messages. Force Stop within WattWatch refreshed to zero processes. Loss of Shizuku produced an unavailable message. |
| Read and copy | Passed. Checked light and dark rendering, scrolling, long-press, Select all and Copy. The copied text contained the expected marker. |

The sheet reads one PID at a time and checks the current process name, UID and PID before querying Logcat. It shows a snapshot on opening, selection or refresh. It does not continuously stream or persist logs. Android's ring buffers can discard old entries. PID and UID filters cannot distinguish an older process instance that reused both identifiers.

## Control coverage

| Area | Actions exercised and observed |
| --- | --- |
| Setup | Missing, installed but stopped, permission denied, retry, grant, connected, disconnected and reconnected. Tested Check Status, all three setup shortcuts, guide expansion and collapse, Play Store, GitHub APK, guide link and Open Shizuku. Verified external app handoffs only. |
| Navigation and appearance | All four tabs on bottom bar and wide rail. Light, Dark and System selections, pause and resume, full refresh, sheet Close, Back and drag dismissal. Sampling stayed at 47 samples during the pause check and later reached 60. |
| Pulse | Battery level, power, graph, temperature, thermal status, CPU, locks and crash entries rendered. Injected 76%, 41.1°C and severe throttling. Opened details from a held lock, CPU row, crash event and Inspect & Quarantine alert. Crash count defect above. |
| Processes | Searched by name and package, checked no matches, cleared search, dismissed sort menu and selected Offender Score, RAM, CPU, Energy and Wakelock Time. Exercised All, User Apps, Suspended, Wakelock, Quarantined and System filters, horizontal scroll, detail row and inline Unsuspend. Checked displayed results, not every row's numeric ranking. |
| Detail sheet | Protected Android System and WattWatch hid mutations. On the probe, Android returned 10, 20, 30, 40 and 45 for Active, Working, Frequent, Rare and Restricted. Toggled background execution, wake locks and Doze exemption both ways. Confirmed Force Stop, Suspend App and Unsuspend via package state. |
| Forensics | Checked sleep and subsystem displays, Mark Baseline Now, selection, Delete, screen-off/on checkpoints, delta and culprit link. A second screen-off run showed about 5 seconds of probe wakelock time. Opened App Wakelocks, Kernel, Alarms and Jobs, including app links wherever offered. Export opened the share sheet and was cancelled without sending. |
| Sleep watchdog | Tested switch on/off, foreground service, automatic checkpoints, notification open and Stop. After granting permission, simulated 16 minutes awake by adjusting only the disposable test database's screen-off baseline. A real screen-on broadcast triggered notification 7102 and tapping it returned to WattWatch. This checks the alert path, not overnight accuracy. |
| Quarantine | Tested sheet Soft, Strict, Freeze and Restore Pre-Quarantine Defaults. Confirmed Freeze survived a WattWatch restart. Tested active card, Adjust, Restore Original, standalone suspended card, Inspect, Unsuspend, recommendation card and both quick presets. Tested empty-state Browse All Processes to Throttle. Restore All handled Back, Cancel and confirmation for two apps. Verified restored buckets, AppOps, exemption and suspension states. Stopped processes remained stopped. Exempt-app defect above. |

## Verification and limits

- Debug assembly and lint succeeded. Lint reported 21 warnings and no errors. All 12 JVM tests passed with emulator dumps supplied via WATTWATCH_LIVE_DUMPS_DIR. The first live-dump run had no cumulative wakelocks and failed its data prerequisite. It passed after a screen-off workload populated the counters.
- QA used two throwaway apps for policy changes. To reach the empty recommendation screen, the session temporarily removed and restored the emulator copy of CallReel's Doze exemption. All changes were confined to the disposable emulator. No shares, external downloads through the app or releases were completed.
- Coverage targets distinct user controls in the tested configurations. Root-only kernel enrichment, other Android versions, OEM behavior, actual thermal hardware, long-duration drain and deep-sleep accuracy, and separate native-crash, ANR and thermal-event scenarios were not validated. This was a debug build, not a signed release test.
