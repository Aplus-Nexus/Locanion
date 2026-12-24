<div align="center">

<img src="docs/assets/logo.svg" width="96" alt="Locanion logo">

# Locanion

**No-root mock location (fake GPS) for Android: static points, routes, and a floating joystick.**
Uses the official Android Mock Location API and keeps the location stable with the screen off. No ads, no trackers, about 2 MB.

[![Release](https://img.shields.io/github/v/release/Aplus-Nexus/Locanion?sort=semver)](https://github.com/Aplus-Nexus/Locanion/releases/latest)
[![CI](https://github.com/Aplus-Nexus/Locanion/actions/workflows/ci.yml/badge.svg)](https://github.com/Aplus-Nexus/Locanion/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![No root](https://img.shields.io/badge/root-not%20required-success)

**English** · [简体中文](README.zh-CN.md) · [Website](https://aplus-nexus.github.io/Locanion/)

<img src="docs/assets/screenshot-routes.png" width="300" alt="Locanion route editor on a Redmi K70">

</div>

---

## What is Locanion?

Locanion is an open-source Android app that sets your phone's location to any coordinate you choose. You **do not need root**, an unlocked bootloader or Magisk. It uses the Android test-provider API (`LocationManager.addTestProvider`). You turn it on once with a single switch in Developer options, or with one `adb` command.

It's meant for developers testing location-based apps, QA teams, and anyone who wants to keep their real position private.

## Features

| | |
|---|---|
| **Static location** | Long-press the map, search for a place, or paste coordinates. GPS, network and fused providers all report the same point, with full fields (altitude, accuracy, speed, bearing, satellites). |
| **Routes** | Tap to add waypoints, or snap them to roads with OSRM (walk, bike, car). Import or export GPX/KML. You can set the speed, choose stop/ping-pong/loop at the end, seek along the route, and see a live ETA. |
| **Floating joystick** | Drag the analog stick over any app. It has a cruise lock, 5 m nudge buttons, and walk/run/bike/car speed presets. |
| **Anti-drift** | Foreground service with a wake lock, injection every 200–2000 ms, and automatic recovery when the system takes a provider back. A guided HyperOS/MIUI setup turns off the things that cause your real location to leak through. |
| **Map-exact coordinates** | Only WGS-84 is injected. Conversion between WGS-84, GCJ-02 and BD-09 happens offline, so the marker on Chinese maps (AMap, Tencent, Tianditu) sits exactly where you tapped. |
| **Favorites** | Groups, pinning, search, and JSON/CSV import and export. |
| **System integration** | Notification controls, a Quick Settings tile, and `geo:` links ("Open with Locanion" from any maps app). |
| **Diagnostics** | Live readout per provider, injection rate, drift deviation, and an anomaly log. Use it to prove nothing is leaking. |

## Privacy

- No ads, analytics, crash reporters or Google Play Services dependency.
- The only network requests are **map tiles**, plus **search and routing** when you use them. You can point both at your own servers.
- Your data stays on the device (Room + DataStore). Android backup is turned off.

## Quick start

1. Download the APK from [Releases](https://github.com/Aplus-Nexus/Locanion/releases/latest) and install it.
2. Allow Locanion to mock location. Pick **either** option:
   - **On the phone:** Settings → About phone → tap *OS version* 7 times to unlock Developer options. Then go to Developer options → **Select mock location app** → *Locanion*.
   - **Over ADB:**
     ```sh
     adb shell appops set io.locanion android:mock_location allow
     ```
3. Open Locanion and follow the **防漂移设置** (anti-drift setup) checklist (see below).
4. Long-press anywhere on the map and tap **设为模拟点** (set as mock point).

> The app UI is currently Simplified Chinese; English localization is welcome as a contribution.

### Anti-drift checklist (HyperOS / MIUI / most Android skins)

Location usually "jumps back" because the system's real location sources are still running. The in-app setup screen walks you through each item and checks it for you:

| Item | Where |
|---|---|
| **Wi-Fi off while mocking** (use mobile data) | Quick settings. Locanion warns you while Wi-Fi is on |
| Wi-Fi scanning off | Location → Location services → Wi-Fi scanning |
| Bluetooth scanning off | Location → Location services → Bluetooth scanning |
| Google Location Accuracy off | Location → Location services → Google Location Accuracy (only on phones with Google services) |
| Battery: unrestricted | App info → Battery saver → **No restrictions** |
| Autostart on | Security → Permissions → Autostart → Locanion |
| Lock in recents | Recents → long-press the Locanion card → 🔒 |

Wi-Fi and BLE scanning can also be turned off over ADB:

```sh
adb shell settings put global wifi_scan_always_enabled 0
adb shell settings put global ble_scan_always_enabled 0
```

## How it works

```
 UI (Compose) ──► MockController ──► MockLocationService (foreground, wakelock)
                                         │  every 200–2000 ms
                                         ▼
                 TestProviderInjector ──► gps / network / fused test providers
                                         ▲
               LocationProbe (diagnostics) reads them back and flags drift
```

- **Motion model:** static, route (polyline + speed + end behavior) and joystick modes all share one clock. Speed and bearing come from the actual movement.
- **Recovery:** if a provider is removed or disabled by the system or by another mock app, Locanion re-adds it on the next tick.
- **Clean exit:** when you stop, every test provider is removed, so real GNSS takes over straight away.

Modules: `core:geo` (datums, parsing, GPX/KML), `core:mock-engine`, `core:database`, `core:ui`, and `feature:{map,routes,favorites,joystick,diagnostics}`.

## FAQ

<details><summary><b>Does it need root?</b></summary>

No. It uses the official mock-location API that every Android phone ships. It never asks you to unlock the bootloader or install Magisk.
</details>

<details><summary><b>Why does my location jump back to the real one?</b></summary>

Wi-Fi/BLE scanning, Google Location Accuracy or battery restrictions are letting real fixes through. Finish the in-app 防漂移设置 (anti-drift setup). The 诊断 (Diagnostics) tab shows which provider drifted.
</details>

<details><summary><b>WeChat / AMap still shows my real location.</b></summary>

These apps have their own location SDK. It reads nearby Wi-Fi access points (and cell towers) and resolves them on the vendor's servers, which bypasses Android's location providers. Without root no app can intercept this. What you can do:
1. Turn **Wi-Fi off** and use mobile data. Keep Wi-Fi scanning off.
2. **Force-stop the app** (App info → Force stop) so it drops its cached fix, then reopen it.
3. Grant it **precise** location ("While using the app"). With approximate location it can't use the GPS fix.
4. A point far from your real city may still be corrected using cell towers. Mocking within your real city is more reliable.
</details>

<details><summary><b>The marker is off by a few hundred meters on a Chinese map.</b></summary>

Maps in mainland China use GCJ-02. Locanion converts automatically when you pick a point on its map. When typing coordinates, choose the system they came from (WGS-84 / GCJ-02 / BD-09).
</details>

<details><summary><b>Can apps detect it?</b></summary>

Android marks injected fixes with `isMock`. Apps that check this flag can see it. Locanion doesn't try to hide it, because that would require root or hooking frameworks.
</details>

<details><summary><b>Which phones are tested?</b></summary>

Redmi K70 (HyperOS) and Galaxy Z Flip 6 (One UI, Android 17). It's designed for Android 8.0 and newer. Reports from other devices are welcome in Issues.
</details>

## Build from source

Requirements: JDK 17 and Android SDK platform 37.2.

```sh
git clone https://github.com/Aplus-Nexus/Locanion.git
cd Locanion
./gradlew testDebugUnitTest :app:assembleRelease
```

Without a `keystore.properties`, the release build is signed with the debug key. Pushing a `vX.Y.Z` tag runs [the release workflow](.github/workflows/release.yml), which builds, signs and publishes the APK along with its SHA-256 checksum.

## Contributing

Bug reports, device compatibility notes and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

If Locanion is useful to you, a ⭐ helps other people find it.

## Disclaimer

Locanion is for development, testing and privacy protection. You are responsible for following local laws and the terms of the apps you use. Don't use it for fraud or to get around attendance, safety or legal checks.

## License

[MIT](LICENSE) © Locanion contributors. Map data © OpenStreetMap contributors.
