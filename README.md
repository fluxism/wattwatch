# WattWatch

[![Latest release](https://img.shields.io/github/v/release/fluxism/wattwatch?label=release&color=2563eb)](https://github.com/fluxism/wattwatch/releases/latest)
[![Android 11 and up](https://img.shields.io/badge/Android-11%2B-15803d)](#install-and-connect)
[![CI](https://github.com/fluxism/wattwatch/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/fluxism/wattwatch/actions/workflows/ci.yml)

**Find out what keeps your Android phone awake.** Track battery drain since unplugging, see which apps hold wake locks or trigger alarms, and inspect the processes behind them.

[**Download the signed APK**](https://github.com/fluxism/wattwatch/releases/latest) · [Setup](#install-and-connect) · [Overnight drain](#diagnose-overnight-drain) · [Report an issue](https://github.com/fluxism/wattwatch/issues/new)

Works on **Android 11+** without root or a computer. Basic battery readings work immediately. Process details, battery history, and app controls require [Shizuku](https://shizuku.rikka.app/download/).

<p align="center">
  <a href="docs/screenshots/01-live-pulse.png"><img src="docs/screenshots/01-live-pulse.png" width="32%" alt="Pulse showing live power draw, temperature, and active wake locks"></a>
  <a href="docs/screenshots/02-process-explorer.png"><img src="docs/screenshots/02-process-explorer.png" width="32%" alt="Processes showing running apps ranked by activity in dark mode"></a>
  <a href="docs/screenshots/03-forensics.png"><img src="docs/screenshots/03-forensics.png" width="32%" alt="Forensics showing drain since unplug and the 80% checkpoint setting"></a>
  <br>
  <sub>Pulse · Processes · Forensics<br>WattWatch v1.2.0 with simulated battery readings on an Android emulator.</sub>
</p>

## Install and connect

1. Open the [latest release](https://github.com/fluxism/wattwatch/releases/latest). Under **Assets**, download the file ending in `.apk` and open it to install WattWatch.
2. [Install Shizuku](https://shizuku.rikka.app/download/). It lets WattWatch read system diagnostics and change app policies with Android Debug Bridge (ADB) privileges. If Shizuku is already running, skip to step 5.
3. Connect to Wi-Fi. In Android’s **Developer options**, enable **Wireless debugging**. If you need help finding these settings, follow [Shizuku’s illustrated guide](https://shizuku.rikka.app/guide/setup/).
4. Start **Pairing** in Shizuku. In **Wireless debugging**, tap **Pair device with pairing code**. Enter the code in Shizuku’s notification, then return to Shizuku and tap **Start**.
5. Open WattWatch → **Pulse**. Tap **Check Status** if needed, then **Authorize Shizuku** and allow access. The top bar should show **UID 2000 · ADB Shell** or **UID 0 · Root**.

After a reboot, start Shizuku again if you use wireless debugging. If WattWatch still shows **Shizuku Off**, check that WattWatch is authorized in Shizuku, then return to **Pulse → Check Status**.

## Diagnose overnight drain

1. Unplug the phone. In **Forensics**, tap **Mark Baseline Now** before bed. Leave the phone unplugged overnight.
2. In the morning, tap **Refresh** in the top bar and select the bedtime checkpoint. Check the battery drop, deep sleep percentage, and new wake lock time.
3. Tap an app under **Apps active since the checkpoint**. For example, a music player can keep the CPU awake during playback. Check whether it still holds a wake lock after you stop the music.

For automatic screen-off and screen-on checkpoints, enable **Automatic Sleep Tracker** in Forensics. Allow notifications in Android settings if you want drain alerts.

### Which readings reset?

| Reading | What it covers |
| --- | --- |
| **Since last charge** | Drain, screen-off awake time, partial wake locks, alarm wakeups, and per-app estimates since the last unplug WattWatch observed. Tap **Refresh** to update. |
| **Delta since checkpoint** | Changes since the saved checkpoint you select. Creating or deleting a checkpoint leaves the unplug session intact. |
| **Android BatteryStats** and **Subsystem Energy Breakdown** | Cumulative estimates until Android resets its counters. This period can span several charges. Hardware and app estimates overlap, so adding them together double-counts usage. |

**Charging capped at 80%?** Partial charges count. Enable **Save checkpoint on unplug** to keep a reusable baseline. At the default threshold of 80%, a phone that reaches 80% and dips to 79% before unplugging still qualifies. Adjusting the threshold leaves your phone’s charging limit unchanged.

Keep Shizuku connected and enable **Automatic Sleep Tracker** for background capture. If WattWatch misses an unplug or Android resets its counters, the next observed unplug starts a fresh comparison.

## Inspect a running app

- **Pulse** shows live power, temperature, CPU activity, and active wake locks. A partial wake lock can keep the CPU running with the screen off. Overlapping locks can add up to more than the elapsed time.
- **Processes** lets you search and sort by CPU, memory, energy, or wake lock time. The **Offender Score** (0–100) helps prioritize apps for investigation. A score of 60 does not mean 60% battery usage. Apps sharing an Android UID can share a usage estimate.
- **[Process Logcat](docs/screenshots/06-process-logcat.png)** shows up to 80 recent entries for the selected running process. Choose a process ID and tap **Refresh** to take another snapshot.

Tap **WattWatch** in the top bar for an overview, or tap an **ⓘ** icon for help with a reading or setting.

## Quarantine and restore

> [!WARNING]
> Restrictions take effect immediately and can delay messages, interrupt downloads, or silence alarms. Avoid restricting apps you rely on for urgent alerts.

Open **Processes**, select an app, and tap the [Quarantine Presets heading](docs/screenshots/08-quarantine-help.png) to review the options before applying one.

| Preset | What WattWatch asks Android to do |
| --- | --- |
| **Soft** | Restrict background scheduling and remove any user-added exemption from Android’s Doze power-saving mode. |
| **Strict** | Apply the Soft limits, block background execution and CPU wake locks, and force-stop the app. |
| **Freeze** | Restrict background work and wake locks, force-stop the app, and suspend it so it cannot be opened. |

Presets save the original settings locally. Use **Quarantine → Restore Original** to reapply them, then reopen the app and verify its behavior. Android and device manufacturers can override restrictions. [Individual switches and standby settings](docs/screenshots/07-setting-help.png) change policies without creating a restore point.

## Privacy and sharing

The release APK does not request Android’s internet permission. WattWatch can see installed apps so it can match processes to their names and icons. It saves checkpoints, preferences, and restore records on your device. Android may include these records in backups, depending on your settings.

**Forensics → Export** opens Android’s share sheet with a Markdown report. Review app names, package IDs, and wake lock tags before sharing. Process Logcat text stays out of reports and saved checkpoints. Check copied logs for sensitive details before posting them.

## Build and verify

The [app module](app/) uses Kotlin, Jetpack Compose, and SQLite. It calls a [Shizuku service](app/src/main/java/io/github/fluxism/wattwatch/shizuku/ForensicsUserService.kt) for privileged operations. The [hidden-api module](hidden-api/) supplies compile-only Android framework stubs.

Install JDK 21 and Android SDK Platform 37. Run the following command from the repository root. You can build and test without a connected device.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The [release workflow](.github/workflows/release.yml) publishes signed APKs, SHA-256 checksums, and build attestations. To check a download on Linux, put the APK and its matching `SHA256SUMS.txt` in the same directory and run `sha256sum -c SHA256SUMS.txt`.

## Feedback and license

[Open an issue](https://github.com/fluxism/wattwatch/issues/new) with your phone model, Android version, WattWatch and Shizuku versions, connection mode, and steps to reproduce. For battery reports, include your charge limit and the reading you were comparing.

WattWatch is licensed under the [MIT License](LICENSE).
