# Supported devices

Ping talks over Bluetooth Low Energy and Wi-Fi Direct through Nearby Connections, so the floor is
the API where those work reliably and the ceiling is the API the project compiles against. Anything
inside that window should behave the same; the table below says what has actually been run.

| API | Android | Why it is in the matrix | Smoke run here |
| --- | ------- | ----------------------- | -------------- |
| 26 | 8.0 Oreo | `minSdk`. The first version with a usable BLE peripheral path. | not on this machine |
| 28 | 9 Pie | Background restrictions on foreground services tighten here. | not on this machine |
| 31 | 12 | `BLUETOOTH_SCAN`/`ADVERTISE`/`CONNECT` replace legacy `BLUETOOTH`; a foreground service needs a type. | not on this machine |
| 33 | 13 | `NEARBY_WIFI_DEVICES` replaces the location permissions. | not on this machine |
| 34 | 14 | Foreground-service types are enforced at runtime. | **pass** (67 s) |
| 36 | 16 | Current review tightening on foreground services and permissions. | **pass** (43 s) |
| 37 | 17 | `targetSdk`; the version the release APK declares. | not on this machine |

ABIs: `arm64-v8a` and `armeabi-v7a`. The APK carries MediaPipe's native library, which ships no x86
build, so an x86_64 emulator is only good for the JVM-shaped instrumented tests (debug builds still
include the emulator ABIs — release builds are ARM only).

OEMs: the plan promises Google (Pixel), Samsung One UI and Xiaomi HyperOS. This repository has
evidence from Pixel-class emulators only; the OEM half is a `needs-verify` item, because an emulator
cannot stand in for a vendor's Bluetooth stack.

## What the smoke is

`app/src/androidTest/java/com/ping/app/SmokeTest.kt`: grant the permissions, start `MainActivity`, wait
for the home screen's tagline to appear, and check the activity did not finish itself. One test, no
navigation, ~40–70 s including the Gradle round trip. It catches what the JVM tests cannot: a missing
permission, an unresolvable Hilt graph, a native library that is not there for this ABI, a `minSdk`
accident.

## Running it

```bash
scripts/matrix.sh --list      # the promise, and which levels this machine can actually boot
scripts/matrix.sh             # every level that has a ping_api<level> AVD or is already attached
scripts/matrix.sh 34 36       # just those
```

Results are written to `benchmarks/device-matrix-results.json` (level → pass/fail/seconds/date), so a
level that was never run is visible as absent rather than assumed. An AVD named `ping_api34` runs API
34; if a device on that level is already attached, the script uses it instead of booting another one.

Creating a missing AVD takes one command and no network:

```bash
avdmanager create avd -n ping_api26 -k "system-images;android-26;google_apis;x86_64" -d pixel_6 --force
```

## Honest state

Two of the seven levels have been smoked on this machine (`34`, `36`), on emulators, which is enough
to prove the app starts and renders on those platform versions but not enough to prove the Bluetooth
paths. The remaining levels and all three OEM families are `needs-verify`: they need a boot image or
a phone, and the release evidence should name which one was used.
