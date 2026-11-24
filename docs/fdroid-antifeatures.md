# F-Droid anti-features: Ping

Scope: HEAD f127cd4. Checked `gradle/libs.versions.toml`, `app/build.gradle.kts`,
`app/gradle.lockfile`, `app/src/main/AndroidManifest.xml`, `app/src/main/assets`,
`gradle/verification-metadata.xml`, `LICENSE`, `README.md`, `docs/threat-model.md`, and
`git ls-files` for tracked binaries. Antifeature meanings are F-Droid's own:
NonFreeNet, NonFreeDep, NonFreeAssets, UpstreamNonFree, Ads, Tracking.

Summary: one antifeature applies (NonFreeDep), one cannot be decided from this tree
(NonFreeAssets, the MediaPipe model weights), and the rest do not apply.

## NonFreeDep -- APPLIES

Definition: the app depends on software that is not free software, or needs another
non-free app installed to do its job.

Evidence:

- `gradle/libs.versions.toml:92` declares
  `play-services-nearby = { group = "com.google.android.gms", name = "play-services-nearby", version.ref = "nearby" }`,
  with `nearby = "19.5.1"` at line 24. `app/build.gradle.kts:199` puts it on the
  `implementation` configuration. The resolved artifact is
  `com.google.android.gms:play-services-nearby:19.5.1` (`app/gradle.lockfile:208`).
- Google Play Services is closed source. Its published POM (the copy Gradle resolved in
  the local module cache) declares the licence as "Android Software Development Kit
  License", `https://developer.android.com/studio/terms.html` -- the proprietary Android
  SDK terms, not an OSI-approved licence.
- It is the default transport, not an unused optional: `app/src/main/java/com/ping/app/service/NearbyConnectionsTransport.kt:5`
  imports `com.google.android.gms.nearby.Nearby`, and
  `app/src/main/java/com/ping/app/di/TransportModule.kt:85-86` selects that transport when
  `GoogleApiAvailability.isGooglePlayServicesAvailable(...)` returns `SUCCESS`.
- The dependency also drags in more Google binaries: `play-services-base`,
  `play-services-basement`, `play-services-tasks`, and Firebase
  `datatransport`/`firebase-encoders` (`app/gradle.lockfile:203-208`, `:231-233`). Those
  are covered by the same antifeature.

Mitigating fact, not a removal: Ping has a no-Play-Services path over BLE L2CAP
(`README.md:44`, `README.md:156`; `TransportModule.kt:68` passes a `playServices`
flag). That means the app is usable on a de-Googled phone, but the proprietary library
still ships in every APK and is used on stock Android, so NonFreeDep still applies.

Smallest fix: none that keeps Nearby Connections. To drop the antifeature, remove
`gradle/libs.versions.toml:92` and `app/build.gradle.kts:199`, delete
`NearbyConnectionsTransport.kt` and the Play Services branch in `TransportModule.kt`, and
ship only the BLE L2CAP transport. Otherwise declare `NonFreeDep` in the F-Droid metadata
and note the BLE fallback in the description.

## NonFreeNet -- DOES NOT APPLY

Definition: the app promotes or depends on a non-free network service.

Evidence:

- The app has no `INTERNET` permission. `app/src/main/AndroidManifest.xml:39-41` removes
  the one Nearby's telemetry dependency injects:
  `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />`.
- That removal is checked on the packaged artifact, not trusted from source:
  `app/build.gradle.kts:476-516` (`verifyNoInternet`) scans every APK's binary manifest;
  `app/build.gradle.kts:521-602` (`verifyNoNetworkCode`) rejects an HTTP client or a
  socket in the release DEX and rejects `java.net.`/`javax.net.`/OkHttp/Ktor/Retrofit in
  `app/src/main/java`. `docs/threat-model.md:7-10` and `:132-142` describe the same gates.
- The transport is peer-to-peer radio, not a service: BLE + Wi-Fi Direct through Nearby
  Connections, or BLE L2CAP without Play Services (`README.md:44`, `README.md:156`).
- The only network-capable dependency is Google's telemetry transport
  (`com.google.android.datatransport:transport-backend-cct:3.1.0`,
  `app/gradle.lockfile:204`). Without `INTERNET` it cannot reach Google, and R8 strips
  every socket class from release (`app/build.gradle.kts:542-546`).

Residual review note: a reviewer reading the SBOM may see `transport-backend-cct` and ask.
Point at the permission check and `verifyNoInternet`; if they still object, exclude
`com.google.android.datatransport` from the Nearby dependency and re-run
`verifyNoNetworkCode`.

## NonFreeAssets -- UNKNOWN

Definition: artwork, models, or data in the app are under a non-free licence.

What is confirmed:

- The app ships one non-code asset that matters: `app/src/main/assets/hand_landmarker.task`
  (7,819,105 bytes on disk). It is downloaded at build time from
  `https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task`
  and pinned by SHA-256 `fbc2a300...cde1` (`app/build.gradle.kts:259-266`).
- The file is not in version control: `git ls-files app/src/main/assets` returns only
  `app/src/main/assets/.gitkeep`, and `.gitignore:25-26` ignores
  `app/src/main/assets/*.task`. F-Droid therefore has to run that download during the
  build, or the APK ships without the model.
- The asset carries no licence notice. A raw ASCII scan of the `.task` file found
  "MediaPipe" strings but no "Apache", "License", "Copyright", or model-card reference.
- Provenance is not documented in-tree. `app/src/main/assets/.gitkeep:1-2` says "See
  docs/GESTURE_AUTH.md for model source and verification", but `docs/GESTURE_AUTH.md`
  does not exist. The same file names `gesture_recognizer.task`, not the
  `hand_landmarker.task` that the build actually fetches.
- There is no `THIRD_PARTY_NOTICES`/`NOTICE` file anywhere in the tree; the only licence
  file is the root `LICENSE` (MIT, line 1).
- The MediaPipe library is free: the resolved
  `com.google.mediapipe:tasks-vision:1.2.3` POM declares "The Apache Software License,
  Version 2.0". That covers the code, not the `.task` weights.
- Everything else shipped is original repo content under MIT: five screenshot PNGs and
  one showcase JPG under `docs/`, five test baselines, and vector launcher/notification
  drawables. `git ls-files` shows no fonts, audio, or third-party images.

Why UNKNOWN: the model's licence is not stated anywhere in this repository, and the
weights are a separate artifact from the Apache-2.0 code. Calling it free would be a
guess.

What resolves it: read the model card and metadata for the `hand_landmarker` model at
`storage.googleapis.com/mediapipe-models` (or the MediaPipe Solutions model page) and
confirm the licence field for the float16/1 weights. Then record that licence and the
source URL in a tracked file.

Smallest fix if the model is Apache-2.0 (the likely answer): add a short
`THIRD_PARTY_NOTICES.md` naming the model, version, source URL, SHA-256, and licence, and
commit the `.task` file (drop `.gitignore:26`) or declare a hash-pinned `prebuild` step in
the F-Droid metadata. Fix `.gitkeep:1-2` to name the right file and drop the missing-doc
reference. If the model is not freely licensed, replace it with a freely licensed hand
landmark model or drop the gesture pipeline; there is no smaller fix.

## UpstreamNonFree -- DOES NOT APPLY

Definition: the upstream source that F-Droid builds is not fully free.

Evidence:

- `LICENSE:1-3` is the MIT licence ("MIT License", "Copyright (c) 2026 showerideas"),
  and `README.md:301-303` points at it.
- All application source is in this public repository; no proprietary sources are
  vendored. The proprietary part is a Maven dependency, which is NonFreeDep, not
  UpstreamNonFree.
- `gradle/wrapper/gradle-wrapper.jar` is the standard Gradle wrapper binary; it is a
  build tool, not shipped in the APK. No other binary is tracked except the docs/test
  PNGs and the showcase JPG listed above.
- The model is an asset, not source; unresolved model licensing belongs under
  NonFreeAssets, not here.

Caveat: if an F-Droid reviewer treats the build-time model download as part of "the
upstream source", the answer becomes the NonFreeAssets UNKNOWN above. It does not
currently justify UpstreamNonFree.

## Ads -- DOES NOT APPLY

- `gradle/libs.versions.toml:61-128` lists every library; none is an ad SDK (no AdMob,
  IronSource, Unity Ads, AppLovin, Facebook Audience Network, or similar).
- A case-insensitive scan of `app/gradle.lockfile` for `ads|admob|ironsource|applovin`
  finds nothing. The only "analytics" hits are
  `com.android.tools.analytics-library:*` on the `androidLintTool` configuration
  (`app/gradle.lockfile:171-173`), a build-time lint tool that is not packaged.
- With `INTERNET` removed (`AndroidManifest.xml:41`), an ad SDK could not serve ads
  anyway.

Smallest fix: none.

## Tracking -- DOES NOT APPLY

Definition: the app tracks and reports user activity.

- No analytics, crash-reporting, attribution, or push SDK is declared in
  `gradle/libs.versions.toml` or resolved in `app/gradle.lockfile` (checked for
  Firebase Analytics, Crashlytics, Sentry, Bugsnag, Segment, Mixpanel, Amplitude,
  AppsFlyer, Adjust, OneSignal). The Firebase artifacts present are `firebase-encoders*`
  and `datatransport*` (`app/gradle.lockfile:203-205`, `:231-233`), pulled in by Nearby.
- No account or server exists (`README.md:16`, `docs/threat-model.md:7-10`), data is
  local-only, and the `INTERNET` permission is removed and checked
  (`AndroidManifest.xml:41`, `app/build.gradle.kts:476-516`).
- Residual: `transport-backend-cct` is Google's telemetry uploader. It is inert here
  because it has no `INTERNET` permission and its socket classes are stripped from
  release (`app/build.gradle.kts:542-546`). If a reviewer treats the presence of the
  class as tracking, excluding the `datatransport` group is the smallest change.

Smallest fix: none for shipped behaviour; optionally exclude `com.google.android.datatransport`.

## Other anti-features checked and not present

- KnownVuln: no pinned dependency with a known F-Droid vulnerability entry was checked
  here; nothing in the tree asserts one. This needs a scanner run, not a source read.
- DisabledAlgorithm: no APK signing algorithm choice is visible in the tree; release
  signing reads `keystore.properties` (`app/build.gradle.kts:54-66`), which is gitignored.
- NoSourceSince: source is present and public; does not apply.

## Verdict table

| Anti-feature | Verdict | Decisive evidence |
|---|---|---|
| NonFreeNet | DOES NOT APPLY | No `INTERNET` permission (`AndroidManifest.xml:41`), enforced on APKs (`app/build.gradle.kts:476-516`); peer-to-peer radio only (`README.md:44`) |
| NonFreeDep | APPLIES | `com.google.android.gms:play-services-nearby:19.5.1` (`libs.versions.toml:92`, `app/build.gradle.kts:199`, `app/gradle.lockfile:208`), licensed under Android SDK terms |
| NonFreeAssets | UNKNOWN | `hand_landmarker.task` model has no licence/provenance in-tree; gitignored (`.gitignore:26`), downloaded at build (`app/build.gradle.kts:259-266`); `.gitkeep` points at a missing doc |
| UpstreamNonFree | DOES NOT APPLY | App source is MIT (`LICENSE:1-3`); no vendored proprietary source |
| Ads | DOES NOT APPLY | No ad SDK in `libs.versions.toml` or `app/gradle.lockfile`; no `INTERNET` |
| Tracking | DOES NOT APPLY | No analytics/crash SDK; `datatransport` inert without `INTERNET` |

## The three items most likely to block F-Droid inclusion

1. NonFreeDep: `play-services-nearby` is the default transport and is proprietary. F-Droid
   can host the app only with the `NonFreeDep` flag; a maintainer who wants a clean entry
   must ship the BLE L2CAP path only (`libs.versions.toml:92`, `app/build.gradle.kts:199`,
   `TransportModule.kt:85-86`).
2. The hand model: `hand_landmarker.task` is not in git (`.gitignore:26`), is fetched from
   Google at build time (`app/build.gradle.kts:259-266`), and has no recorded licence or
   provenance. That is both a NonFreeAssets UNKNOWN and a reproducibility problem for a
   builder that starts from a source checkout.
3. Toolchain skew: the build needs `compileSdk 37` with `minorApiLevel = 2`
   (`app/build.gradle.kts:37-39`), JDK 25 (`app/build.gradle.kts:165`), Gradle 9.9.2
   (`gradle/wrapper/gradle-wrapper.properties`), AGP 9.5.2 and Kotlin 2.4.21
   (`libs.versions.toml:6-7`), plus alpha pins for Lifecycle, Navigation 3, Room and the
   Compose BOM (`libs.versions.toml:12-36`). F-Droid's buildserver images usually lag
   these; the build can fail before antifeatures are even reviewed. Dependency
   verification (`gradle/verification-metadata.xml`, SHA-256 for every artifact) and
   dependency locking add another way for a mirror-based build to fail.
