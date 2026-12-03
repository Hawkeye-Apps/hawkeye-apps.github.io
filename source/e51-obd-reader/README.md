# E51 OBD Reader

Free, open-source Android app that reads live engine data from a **Nissan Elgrand E51** through an ELM327-type
OBD dongle (Wi-Fi or Bluetooth), with a GPS trip computer and a SNOW 雪道 pull-away screen.
Part of **Nissan Elgrand E51 OEM+ Apps** — https://hawkeye-apps.github.io

It talks to the engine ECU the way Nissan's own tools do (KWP2000 on the K-line, ISO 14230 fast init,
header 81 10 FC, local identifiers `22 xx xx`), so it works on JDM Elgrands that generic OBD-II apps can't read.

> Built and tested on one van: petrol E51 (VQ35, ECU 23710-WL00C), Pumpkin PX5 head unit (Android 10,
> 1024 × 600), Wi-Fi ELM327 v1.5 dongle. Other E51s, engines and head units may need changes. Read-only except
> Idle Air Volume Learn, which asks first. Use at your own risk; don't operate it while driving.

## Features
- Pages: DASH 1 (speed / rpm / coolant), DASH 2 (battery / economy / load), TRIP (this trip, trip 1 / 2, week,
  month), GAUGES (9 dials), TRENDS (60 s graphs), FUELLING (both banks), IDLE (steadiness, Idle Learn),
  SWITCHES, ALL DATA, CONNECTION.
- Wi-Fi dongles: switches the head unit onto the dongle's network and back; blue light when the dongle is in range.
- Bluetooth dongles: classic (SPP) and Bluetooth LE; BT CHECK tests the head unit, the dongle chip and the ECU.
- GPS trip recorder in the background; speed correction learnt from GPS for mph-converted speedos; mph or km/h.
- SNOW 雪道 screen pops up with the car's Snow switch; DEMO mode.
- CSV recording and a full command log in Download.
- No account, no ads, no tracking, no Google services; nothing leaves the head unit.

## Requirements
Android 8.0+ (minSdk 26; targetSdk 28 keeps the silent Wi-Fi switch working). The dongle must support
ISO 14230-4 KWP fast init (`ATFI`): many cheap "v2.1" copies don't.

## Build (no Gradle)
    TOOLS=/path/to/tools ./build.sh 1.16 26
Needs aapt2, android.jar (API 29), ProGuard 7.6, dx 30 (dex-tools), apksig (from jadx-all), a JDK.
Signing: `KEYSTORE` / `STOREPASS` / `KEYALIAS` from the environment or `signing/key.properties`; with neither,
build.sh makes a new key in `signing/`. Keep your key private and use the same one for every update.

## Source
- `ObdSession` dongle + ECU session (plain Java) · `WifiSwitch` Wi-Fi switching · `BtLink` / `BleLink` Bluetooth
- `Params` / `Switches` ECU reading tables · `Trips`, `TripService`, `TripFeed` trip computer
- `Snow` SNOW logic · `ObdView` all screens · `Theme` look (E51 Elgrand style)
- `test/fake_elm.py` simulated dongle + ECU for testing on a PC (`SimTest`, `SwTest`, `TripTest`, `SpeedFixTest`)

MIT licence — see LICENSE and NOTICE.md.
