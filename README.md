# Nissan Elgrand E51 OEM+ Apps

Factory-style Android apps for the Nissan Elgrand E51. Website: **https://hawkeye-apps.github.io**

## Elgrand Top Menu Launcher (v5.9)

An Android home-screen launcher styled like the E51's factory menus. It runs on an Android TV box plugged into the E51's AV-in socket, showing on the dashboard side screen and the rear drop-down screen. It also works on any Android head unit with Android 5.0 or later. Set up for the Series 1 E51; Series 2 and 3 to follow.

- Download: [`downloads/Elgrand-Top-Menu-Launcher-v5.9.apk`](downloads/Elgrand-Top-Menu-Launcher-v5.9.apk)
- Set-up guide: https://hawkeye-apps.github.io/setup.html
- Source: [`source/elgrand-top-menu-launcher`](source/elgrand-top-menu-launcher)

Lightweight (under 400 KB), no account, no ads, no tracking, no Google services or Play Store needed. It only goes online for the weather (Open-Meteo and Met Office warnings).

**Caveat:** built and tuned for my own van and an X96 Mini. It may need changes for your set-up. Use at your own risk.

### Building from source

The app is plain Java with no Gradle. You need `aapt2`, an Android platform `android.jar` (API 30 or later), `dx` and a JDK, laid out as in `build.sh` (`~/tools`). Run `./build.sh`. The first build creates your own signing key (`elg.keystore`), so your build won't install over the downloaded APK without uninstalling it first.

## E51 OBD Reader (v1.16)

Live engine data, a GPS trip computer and a snow pull-away screen for the E51, read from the engine ECU the way Nissan's own tools do (KWP2000 on the K-line) through an ELM327 Wi-Fi or Bluetooth dongle. Android 8.0 or later; built and tested on a petrol E51 (VQ35) with a Pumpkin PX5 head unit. Diesel isn't supported.

- Page: https://hawkeye-apps.github.io/obd-reader.html
- Download: [`downloads/E51-OBD-Reader-v1.16.apk`](downloads/E51-OBD-Reader-v1.16.apk)
- Set-up guide: [`downloads/E51-OBD-Reader-Setup-Guide-v1.16.pdf`](downloads/E51-OBD-Reader-Setup-Guide-v1.16.pdf)
- Source: [`source/e51-obd-reader`](source/e51-obd-reader)

## Licence

MIT (see `LICENSE`). Fonts: M+ 1p, SIL Open Font License 1.1.

Nissan and Elgrand are trademarks of Nissan. This is an independent hobby project. It isn't affiliated with or endorsed by Nissan.
