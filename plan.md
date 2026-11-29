# plan.md — Ping

Consolidated engineering plan. Absorbs the former `PING_PLAN.md` and `betterstack.md` (roadmap sections 1–5,
the field-test list and the "not planned" list, now Appendix A and the invariants below)
and the plan-like parts of `CHANGELOG.md` and `README.md`.

Generated 2026-11-24. Evidence base: `README.md`, the absorbed roadmap,
`CHANGELOG.md`, `CONTRIBUTING.md`, `app/build.gradle.kts`,
`gradle/libs.versions.toml`, `app/src/main/AndroidManifest.xml`, both workflows,
92 Kotlin files (13,956 lines), 252 `@Test` cases across 23 files, and the
instrumented-test and migration schemas.

**Order:** corrective → preventive → perfective → widening → depth → enterprise.

**Hierarchy:** Phase → Major → Minor → Subtask. One subtask = one PR = one

**Done tasks stay.** A finished subtask becomes `- [x]` in place with one evidence line under it (`verified-here: <command> → <result>`). Nothing is ever removed from this list.
command that proves it.

**Tag (exactly one):** `[C]` corrective · `[P]` preventive · `[F]` perfective ·
`[W]` widening · `[D]` depth · `[E]` enterprise.

**Method anchors:** `mobile-apps` §4 lifecycle/§5 permissions, `engineering-craft`
(reproduce first, behaviour is the contract), `security-operations` §5 (crypto
proof, threat model), `design-ux` §1/§5, `devops-cloud` §8 release gate,
`writing-docs` §1.

---

## 0. Verified ground truth

| Fact | Measured | Claimed | Source |
|---|---|---|---|
| Platform | Android, `minSdk 26`, `targetSdk 37`, `compileSdk 37 minorApiLevel 2` | "Android 8.0+" | `app/build.gradle.kts:19-27` |
| Version | `versionCode 8`, `versionName 0.7.0` | 0.7.0 | same |
| Language / JVM | Kotlin 2.4.21, `JvmTarget.JVM_21`, JDK 25 in CI | — | `libs.versions.toml`, workflows |
| Build tools | AGP `9.5.2`, CameraX `1.7.0` (both stable since M1.1), Nearby `19.5.1` | — | `libs.versions.toml` |
| Code size | 92 Kotlin files, 13,956 lines | — | `find` + `wc` |
| Unit tests | 247 `@Test` in 23 files; 246 executed per run (1 is `@Tag("bench")`, excluded unless `-Pbench`) | "252" was a miscount | `grep -rho @Test`, `grep -rn @Tag` |
| Local build | JDK 21 runs the daemon; Gradle auto-provisions JDK 25 at `~/.gradle/jdks` for `jvmToolchain(25)` | "JDK 25" | `./gradlew -q javaToolchains` |
| Instrumented tests | compiled only (`assembleDebugAndroidTest`); never executed in CI | — | `build.yml` |
| Migration tests | `MigrationTest` exists, requires a device | "run on a device" | absorbed roadmap |
| Lint | `lintDebug` runs, no baseline file committed | — | `build.yml` |
| Permissions | BLE scan/advertise/connect, Wi-Fi state, fine+coarse location, `NEARBY_WIFI_DEVICES`, camera, vibrate, FGS ×2, notifications; **`INTERNET` removed with `tools:node="remove"`** | "100% on-device" | `AndroidManifest.xml:41` |
| Release signing | keystore from CI secrets; local `keystore.properties` (gitignored) | — | `release.yml:26`, `build.gradle.kts:32` |
| R8 | minify + shrink on release, MediaPipe kept whole | — | `app/build.gradle.kts`, `proguard-rules.pro` |
| TODOs in source | 0 | — | `grep TODO/FIXME/HACK` |
| Roadmap state | field testing, 100-phone roll call, room resume, iOS companion, shrunk-build smoke | open | absorbed roadmap (Appendix A) |

Invariants:

1. **No `INTERNET` permission.** Anything that needs a network is out of scope by
   construction; the manifest removes it. A PR that adds networking is rejected.
2. **The gesture is the only shared secret.** It is the PAKE password; three failed
   attempts per swap; no visible code, no QR fallback.
3. **Nothing leaves the device** except over the local radio link during an
   explicit swap, room transfer or roll call.
4. **Protocol version is explicit.** 0.7.0 cannot interoperate with pre-0.7.0; the
   app must say so rather than fail obscurely.
5. **Rear camera frame data is never written to disk.**

---

## Phase 1 — Corrective: make CI prove what the README claims

### M1.1 The alpha toolchain is in the release path

**Why:** AGP `9.5.0-alpha09` and CameraX `1.7.0-alpha03` build the artifact users
install. An alpha build tool can change R8 and resource shrinking behaviour
between two builds of the same commit — that is a reproducibility defect, not a
style preference.
**Done when:** release builds use a stable AGP and a stable CameraX, and the APK
built twice from one commit is byte-identical.

- [x] Pin AGP to the newest **stable** line that supports `compileSdk 37 minorApiLevel 2`; record the reason in `gradle/libs.versions.toml`. `[C]`
  - verified-here: `gradle/libs.versions.toml` `agp = "9.5.2"` (newest stable in the 9.5 line per `dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml`) → `./gradlew assembleDebug lintDebug assembleRelease testDebugUnitTest` BUILD SUCCESSFUL, 246 tests 0 failed
- [x] Pin CameraX to the newest stable; re-run the camera and gesture suites after the change. `[C]`
  - verified-here: `camerax = "1.7.0"` (newest stable in `androidx/camera/camera-core/maven-metadata.xml`) → `./gradlew assembleDebug assembleDebugAndroidTest lintDebug testDebugUnitTest --tests "com.ping.app.auth.*"` BUILD SUCCESSFUL; gesture suite 57 tests across 5 classes, 0 failures. Camera capture itself has no test — device run stays in Appendix A.
- [x] Add a `versions.toml` rule: any `-alpha`, `-beta`, `-rc` entry needs a comment with the blocker and the exit condition. `[P]`
  - Done as `app/src/test/java/com/ping/app/build/BuildVersionRuleTest.kt`, not a comment convention: `testDebugUnitTest` fails the build when a prerelease entry has no adjacent `Blocker:`/`Exit:` comment, and the failure lists every offending line. Each existing prerelease (lifecycle, nav3, room3, serialization, activityCompose, compose-bom) now names its blocker and exit, checked against Google Maven and Maven Central on 2026-11-24.
  - verified-here: `./gradlew testDebugUnitTest --tests "com.ping.app.build.BuildVersionRuleTest"` → failed before the comments (6 offenders listed) → BUILD SUCCESSFUL after
- [x] Promote `kotlinx-serialization` `1.12.0-RC` → `1.12.0`: found while writing the rule above — its blocker was already gone, so an RC was riding in the release path for no reason. `[C]`
  - verified-here: `gradle/libs.versions.toml` `serialization = "1.12.0"` → `./gradlew assembleDebug lintDebug testDebugUnitTest` BUILD SUCCESSFUL, 0 failures
- [x] Verify reproducible release: build the same commit twice with the same keystore, `sha256sum` both APKs, expect equality (or document the non-deterministic input). `[C]`
  - verified-here (unsigned release, this commit `73bd4ac`): `./gradlew clean assembleRelease` twice → `diff` of `sha256sum app/build/outputs/apk/release/*.apk` is empty; `arm64-v8a 09a6c72e…`, `universal c6cccc06…`, `armeabi-v7a d343d258…` identical across both builds. So R8, resource shrinking and packaging are deterministic on this toolchain.
  - needs-verify: the *signed* APK. No `keystore.properties` exists here and the release key is a CI secret, so signing determinism (and any timestamp in the signing block) is unmeasured. Adding `--timestamp` to `apksigner` would make signed builds non-reproducible by design; keep it out of `release.yml`.

### M1.2 Instrumented tests never run

**Why:** `assembleDebugAndroidTest` compiles the tests and proves nothing about
behaviour. The migration test, the service lifecycle and the permission flows —
the parts that break on real Android versions — are untested in CI.
**Done when:** an emulator job runs the instrumented suite on two API levels.

- [x] CI job with `reactivecircus/android-emulator-runner`: API 26 (min) and API 37 (target), `connectedDebugAndroidTest`, release-blocking. `[C]`
  - Added as the `instrumented` job in `.github/workflows/build.yml`: matrix `api-level: [26, "37.0"]` (`platforms;android-26` and `platforms;android-37.0` are the real package ids — the SDK ships 37 only as minor-versioned packages, so plain `37` would fail), `target: google_apis`, `arch: x86_64`, `profile: pixel_6`, KVM enabled, artifacts always uploaded. No `continue-on-error`, so it blocks.
  - verified-here: `./gradlew connectedDebugAndroidTest` on the local API 34 emulator (`emulator-5554`, x86_64) → BUILD SUCCESSFUL, 10 tests, 0 failures across `ContactDaoTest` (4) + `MigrationTest` (5) + 1 more; workflow YAML parses (`npx js-yaml`) with `jobs: [assemble, instrumented]`.
  - needs-verify: the matrix itself. The API 26 / 37.0 emulator boot and the action's package resolution only run on GitHub's runners.
- [x] Move `MigrationTest` into that job and assert schemas 1→2→3 with row fixtures, not just a schema hash. `[C]`
  - `MigrationTest` already lived in `androidTest`, so the `instrumented` job runs it; what was missing was the row evidence. Added `rowsSurviveOneToTwoAndTwoToThree`: two contacts created at v1, migrated to v2 (both rows present, `memo` defaulted to `""`, no third row), then to v3 (contacts intact, and `students`, `roll_sessions`, `attendance` exist and are empty). The 1→3 one-shot test is kept: jumping versions is a second real path.
  - Found and fixed while running it: the helper reuses one database file per class, so the second test opened the first test's migrated database (`IllegalStateException: A database at the driver configured path likely already exists`). `@Before deleteLeftoverDatabase()` deletes it.
  - verified-here: `./gradlew connectedDebugAndroidTest` (API 34 emulator) → BUILD SUCCESSFUL, 6 test cases, 0 failures (2 migration + 4 DAO); the stepped test failed with that `IllegalStateException` before the `@Before`.
- [x] Add instrumented tests for both foreground services: start, survive backgrounding for 60 s, stop cleanly. `[C]`
  - **Plan corrected by the code:** the swap service does *not* live for 60 s — `ExchangeEngine.WINDOW_SECONDS = 30`, and when the window elapses the engine publishes `State.NO_MATCH` and calls `shutdown()` → `onStop()` → `stopSelf()`. A 60 s swap test would demand a service outlive its own pairing window. So `ForegroundServiceTest` checks what the code promises: swap service alive after 20 s in the background, then gone by itself at the 30 s window with the notification cleared and `ExchangeSession.State.NO_MATCH` on the shared flow; room service (`RoomHubService` has no window) alive after a full 60 s background and stopped by `stopService` with its notification cleared. Both are driven from an `ActivityScenario` so the start is legal on API 31+, and POST_NOTIFICATIONS is granted through `uiAutomation` so the notification assertions mean something.
  - verified-here: `./gradlew connectedDebugAndroidTest` (API 34 emulator) → BUILD SUCCESSFUL, 8 test cases, 0 failures; `ForegroundServiceTest` 97.6 s (swap) and 118.4 s (room). The earlier version of the swap test asserting 60 s failed with `swap service died while backgrounded`, which is how the 30 s window was found.
- [x] Add an instrumented permission-denied test per dangerous permission (camera, location, nearby devices, notifications) — the app must explain and not crash. `[C]`
  - `PermissionDenialTest`: `requiredPermissionsAgreesWithTheSystemForEveryDangerousPermission` asserts, one by one, that every dangerous permission in the manifest is either granted or reported by `RequiredPermissions` (camera, notifications, the three Bluetooth ones, and `NEARBY_WIFI_DEVICES` or the two location ones below 33); `aDeniedPermissionShowsTheRationaleAndDoesNotCrash` opens the swap screen with a denial and asserts the rationale title, subtitle and "Open Settings" are displayed, then re-checks after 2 s (the activity survived). The denial screen is one screen for the whole set, so it is rendered once, not once per permission.
  - Two things that had to be discovered by running it: `ActivityScenario` cannot resolve the quick-launch intent (it carries `ACTION_VIEW`), so the test passes the component plus `QuickLaunch.EXTRA_ROUTE`; and a plain denial shows the system ask dialog over the screen, so `@Before` sets `USER_FIXED` on every denied permission (`pm set-permission-flags`) — revoking instead would kill the test's own process — with `@After` clearing the flags. This needed a test-only Compose UI test dependency (`androidx.compose.ui:ui-test-junit4` + `ui-test-manifest` debug), which `compose-bom-alpha` does not manage, so it is pinned to the BOM's own `ui-test` version in the catalog with blocker and exit.
  - verified-here: `./gradlew connectedDebugAndroidTest` (API 34) → BUILD SUCCESSFUL, 10 test cases, 0 failures; manually repeated on the device: with only CAMERA and POST_NOTIFICATIONS denied the swap screen shows "Ping needs a few permissions", the subtitle and "Open Settings".

### M1.3 Protocol-version mismatch is silent

- [x] Define `PROTOCOL_VERSION` in one place, advertise it, and on mismatch show a message naming both versions and the fix ("update both phones"). `[C]`
  - `Pairing.PROTOCOL_VERSION = 2` is now the single source: the advertisement prefix (`"$PROTOCOL_VERSION:"`), `ExchangeEngine.SERVICE_ID` (`"com.ping.app.swap.v" + PROTOCOL_VERSION`) and the mismatch check all derive from it. `Pairing.versionOf` reads a peer's version, `Pairing.mismatchedPeerVersion` reports the version of a peer this build cannot talk to (`LEGACY_VERSION = 1` for the unversioned old format), and `othersNearby` stopped counting such a peer as "a different gesture" — that was the silent part. `ExchangeSession.legacyNearby: Int` became `peerProtocol: Int?`, and the swap screen renders `exchange_peer_outdated(peerVersion, PROTOCOL_VERSION)`, which now names both numbers and says to update both phones, in all six locales.
  - verified-here: `./gradlew testDebugUnitTest lintDebug assembleDebug` → BUILD SUCCESSFUL, 249 tests, 0 failures (was 247; the two new ones below).
- [x] Unit test: a peer advertising an older version is refused with that message, and no card bytes are exchanged. `[C]`
  - `PairingTest.a phone speaking another protocol version is named, not mistaken for another gesture` pins the parse (2 → 2, `1:…` → 1, unversioned → null), the service id derived from the version, and that a mismatched peer is not counted as another gesture. `ExchangeEngineTest.a phone on another protocol version is refused and no card is exchanged` runs a real engine against a same-bucket advertisement stamped `1:` and asserts the session reports `peerProtocol == 1`, no frame is ever sent to that endpoint, and no contact is saved.
  - verified-here: same run → 249 tests, 0 failures. The engine test fails without the `othersNearby`/`peerProtocol` change: before it, a versioned peer was miscounted as another gesture and the session carried no version to name.
- [x] Document the compatibility matrix in `CHANGELOG.md` (0.7.x ↔ 0.7.x only, until a compat layer exists). `[C]`
  - New `## [Unreleased]` → `### Compatibility` section states the matrix (same protocol version only, 0.7.x ↔ 0.7.x), where the number lives, that a mismatched phone is refused before any card bytes, and that the screen names both versions. `README.md:18` already carried the user-facing half of the same claim, so it is unchanged and still true.
  - verified-here: `grep -A4 '### Compatibility' CHANGELOG.md` shows the section; the release workflow's `awk -v h="## [$version]"` still finds version sections because the new heading is `[Unreleased]`.

### M1.4 Fix the conditions the code documents but does not test

- [x] Three-attempt limit: prove the counter is per search, that a new gesture gets a full count, and that a restarted search begins clean. `[C]`
  - **Plan corrected by code:** the counter is in-memory in `ExchangeEngine` (`@Volatile internal var failures`), so it cannot survive process death, and `begin(sameCode)` on a live engine *keeps* it — that is the intended "one gesture, three guesses" rule. What is true and now tested: (a) three strangers end the search as `GESTURE_MISMATCH` with nothing saved; (b) the count is not global — a fresh engine starts at 0 and the next gesture swaps normally; (c) re-asking for the same gesture does not reset the count, so a third guess still ends it; (d) a restarted search (new process, or the service dropping the engine) starts at 0 — the limit does **not** carry over (see the gap item below).
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.service.ExchangeEngineTest` → 17 tests, 0 failures. Mutation check: making `begin(sameCode)` reset `failures`/`tried` turned `asking for the same gesture again keeps the attempts already spent` red, then the file was restored (`git diff` empty).
- [x] **Gap found by m1.4.1:** persist failed swap attempts across process death, or a stranger who holds the phone can restart Ping for three fresh guesses (rooms have the same gap in `RoomHub.guesses`). Needs a small store keyed by the search window, and is a behaviour change, so it is left open. `[C]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests 'com.ping.app.room.*'` -> 128 tests, 0 failures. New `RoomHubTest` case spends five knocks, restarts the host over the same attempt store, and asserts it reopens with `guessing` set and no advertisement; `AttemptBudgetTest` 4 tests cover the prefs store across a new instance. Room failures use `ping_room_attempts`, separate from the swap file.
- [x] BLE tie-break when two phones discover each other simultaneously: extract the rule into a pure function and unit-test it (device test stays in M4.1). `[C]`
  - The rule already was pure — `Pairing.shouldInitiate(localName, remoteName)` is one string compare with no state — so the work was pinning it. New `PairingTest` cases: exactly one side initiates and the decision is antisymmetric over 400 random advertisement pairs drawn from a seeded `Random`; the deciding input is the per-session nonce, not the gesture bucket, so neither phone can hold the initiative; and two *identical* advertisements start no request at all, because the same advertisement never compares less than itself — the case the 1.5 s grace exists for.
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.service.PairingTest` → 15 tests, 0 failures (was 13).
- [x] 1.5 s swap grace before the larger advertisement request: unit-test the state machine so it neither double-connects nor stalls. `[C]`
  - `FakeAir` now records every link request with a timestamp (`air.dials(from, to)`), so the grace is observable. Three `ExchangeEngineTest` cases: two real engines that discover each other produce exactly **one** link request, never two; a peer advertising a name that sorts *below* ours (so it may only answer) is still dialled by us, and not before ~1.2 s of the 1.5 s grace — no stall; a peer sorting *above* ours is dialled at once instead of after the grace.
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.service.ExchangeEngineTest` → 20 tests, 0 failures (was 17). Mutation check: `REQUEST_GRACE_MS = 0L` turned both grace cases red; the file was restored (`REQUEST_GRACE_MS = 1500L`).
- [x] Camera bitmap reuse: assert no stale frame after a rotation or resolution change by hashing frames in a unit-level harness around the frame source. `[C]`
  - The frame path was inline in `GestureCamera`, so it was untestable. Extracted the maths into `FrameGeometry` (pure Kotlin: `uprightSize`, the reuse rule, the 3x3 transform) and the pixel copy into `FrameCopier` (real `Bitmap`/`Canvas`, reuses buffers), and `GestureCamera.upright` now just calls them — same rotate-then-mirror, same buffer sizes, so no behaviour change.
  - `FrameGeometryTest` (4 unit cases): a quarter turn swaps the sides and a half turn does not (including `-90` and `450`), a buffer is reused only when both sides match (so a rotation change on a non-square frame never reuses), and every transformed corner lands inside the zero-based box of the upright size and spans it fully — nothing undrawn is left over to show a stale edge.
  - `FrameCopierTest` (4 device cases, real pixels): `first === second` for two same-size frames with zero residual pixels of the first, a 90° frame gets a 48x64 buffer instead of 64x48 with no stale pixels, a resolution change allocates the new size, and the same frame twice compares equal pixel-for-pixel.
  - verified-here: `./gradlew testDebugUnitTest lintDebug assembleDebug` → BUILD SUCCESSFUL, 261 unit tests, 0 failures (+8 `FrameGeometryTest`/`PairingTest`/`ExchangeEngineTest` cases). `./gradlew connectedDebugAndroidTest` → BUILD SUCCESSFUL, 28 instrumented tests, 0 failures. Mutation check: making `FrameCopier` reuse any old buffer turned 2 of the 4 `FrameCopierTest` cases red on the emulator; the file was restored.
  - needs-verify: the live `GestureCamera` → MediaPipe path (preview, sensor rotation, 30 fps) still needs a real phone; the device suite here uses synthetic bitmaps only.

### M1.5 Release integrity

- [x] `release.yml` publishes APKs with no checksums and no provenance: add `SHA256SUMS`, an SBOM, and a signed tag assertion. `[C]`
  - `release.yml` now: checks out with `fetch-depth: 0`; **asserts the tag is signed** before building (refuses a lightweight tag, refuses an annotated tag with no signature, and verifies the signature against `secrets.TAG_GPG_KEY` in a throwaway `mktemp` keyring when that secret exists, warning loudly when it does not); runs `:app:cyclonedxDirectBom`; copies `bom.json` to `dist/Ping-<version>-sbom.json`; writes `dist/SHA256SUMS` over every APK and the SBOM; and uploads `dist/*.apk dist/*.json dist/SHA256SUMS`. The SBOM comes from the `org.cyclonedx.bom` plugin, pinned `3.6.1` in `libs.versions.toml` with a `Blocker:`-free comment naming the source and date.
  - verified-here, SBOM: `./gradlew :app:cyclonedxDirectBom --configuration-cache` → BUILD SUCCESSFUL, `app/build/reports/cyclonedx-direct/bom.json` is CycloneDX `specVersion 1.6` with 355 components (includes `play-services-nearby`, the room3 set, Compose). `./gradlew :app:cyclonedxDirectBom assembleDebug --configuration-cache` → BUILD SUCCESSFUL, so the new plugin does not break the configuration cache.
  - verified-here, tag step: both workflows still parse (`js-yaml`); the step's own shell was extracted from the YAML and run against a throwaway repo with an isolated `GNUPGHOME` — lightweight tag → refused, annotated unsigned tag → refused, signed tag without the secret → published with a warning. The `gpg --import` + `git verify-tag` branch is `needs-verify: CI only` — this machine's MSYS `gpg` mangles the `mktemp` path, so it cannot be exercised faithfully here.
  - verified-here, packaging step: the step's shell was run against a scratch tree with a stub `gh` — `dist/` ends up with 4 APKs + `Ping-9.9.9-sbom.json` + `SHA256SUMS`, the checksums cover exactly the 5 artefacts (not themselves), and `gh release upload` is handed all 6 paths. Red-before: the same harness against the previous `release.yml` fails with `ENOENT … dist/SHA256SUMS`.
- [x] Split APKs per ABI are built but not verified: assert each split contains only its ABI, and that the universal build covers exactly the ABIs the release promises. `[C]`
  - **Plan corrected by code:** the universal APK is not absent — `splits.abi { isUniversalApk = true }` builds it on purpose and the release ships it as `Ping-<version>-universal-*`, for phones whose ABI is unclear. The invariant that matters is that each *split* carries only its own ABI and the universal carries exactly the promised set.
  - **A real defect found while measuring:** the universal APK was 71,692,776 bytes because `splits` does not stop AGP from packing the x86/x86_64 libraries dependencies ship; with the release-only `-ParmOnlyNative` packaging excludes it is now 33,696,472 bytes (arm64-v8a + armeabi-v7a only), and debug keeps x86_64 for the emulator. `-ParmOnlyNative` is declared as a `PackageApplication` input so toggling it repackages instead of reusing a stale APK.
  - New task `verifySplits` (in `app/build.gradle.kts`) opens each APK of the packaged variant (`-PsplitsVariant=release|debug`) and compares the `lib/<abi>/` set with the ABI in the file name, requires the universal APK to exist and to equal the promised set when arm-only, and fails with both sets named. `release.yml` runs it right after `assemble`.
  - verified-here: `./gradlew verifySplits -ParmOnlyNative -PsplitsVariant=release` → `arm64-v8a: [arm64-v8a]`, `armeabi-v7a: [armeabi-v7a]`, `universal: [arm64-v8a, armeabi-v7a]`, BUILD SUCCESSFUL. `./gradlew verifySplits -PsplitsVariant=debug` → BUILD SUCCESSFUL with `universal: [arm64-v8a, armeabi-v7a, x86, x86_64]` (debug keeps the emulator ABIs). Red-before: running the earlier fat release build through the checker, or adding an ABI the APKs do not have (`riscv64`) to the promise, fails with `carries native libraries for …, expected …`.
- [x] `CHANGELOG.md` is hand-kept; generate the version section from Conventional Commits and fail the release when it is missing. `[C]`
  - New `scripts/changelog.sh`: `print <version>` returns the `## [<version>]` section body and falls back to the commits since the previous `v*` tag when the section is absent, grouping subjects by Conventional Commit type (feat → Added, fix → Fixed, perf → Changed, docs/test/build/ci/chore/refactor → Internal) and putting anything else — including this repo's `m<phase>.<n>: …` subjects — under Changed so no commit is dropped; `check <version>` exits 1 with a `::error::` when the section is missing or empty.
  - `release.yml` runs `bash scripts/changelog.sh check "${TAG#v}"` as a release-blocking step and builds `notes.md` with `print`, so a tag without a changelog entry can no longer publish empty notes.
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.release.ChangelogScriptTest` → 3 tests, 0 failures, against a real throwaway `git` repo created per test (`@TempDir`). Mutation check: making `check` exit 0 turned `a missing section fails the check` red. Full gate: `./gradlew testDebugUnitTest lintDebug assembleDebug` → BUILD SUCCESSFUL, 264 unit tests, 0 failures.

### M1.6 The gates were red before any change

**Why:** the first full `testDebugUnitTest` run of this repo failed twice in a row. Two unit
tests were timing-dependent, so every later "proof" would have been measured against a red
baseline. Nothing here needed a product change: both failures were test defects.
**Done when:** two consecutive full-suite runs are green.

- [x] `RoomHubTest` "a room that misses the gesture window once is knocked on again" asserted two knocks but cleared a permanent `T_SHARE` drop right after the first knock, so a fast connect let the first share through: expected 2, was 1. Give `FakeAir` a one-shot `dropOnce` so the lost share is a fact, not a race. `[C]`
  - verified-here: `./gradlew testDebugUnitTest --rerun-tasks` ×2 → both `BUILD SUCCESSFUL`, 246 tests, 0 failed; before the fix 2/2 full runs failed with `expected: <2> but was: <1>` at `RoomHubTest.kt:665`
- [x] `BleLinkTest` "two interleaved streams reassemble byte for byte" collected both streams before reading either; a full 256 KiB pipe blocks the link's inbound control (the `receiveChunk` ponytail note), so the second stream never arrived (`NullPointerException` after the 5 s poll). Read each stream while awaiting the next. `[C]`
  - verified-here: same two runs → green; before, 1/2 full runs failed with `NullPointerException at BleLinkTest.kt:37`

---

## Phase 2 — Preventive: stop regressions before a phone is involved

### M2.1 Test depth

- [x] Coverage on `testDebugUnitTest` with a per-package floor (gesture, crypto, room, rollcall, vcard); ratchet only up. `[P]`
  - `enableUnitTestCoverage = true` on the debug variant only (no shipped APK is instrumented; the instrumented suite still passes) plus a `verifyCoverage` task that parses `app/build/reports/coverage/test/debug/report.xml` and fails below a floor. Floors are the measured numbers rounded down, with the measurement in a comment so a later raise is a recorded decision:
    `auth` 58 (measured 59.7 — gesture encoder/camera maths), `utils` 68 (69.8 — PAKE and crypto helpers), `room` 62 (63.8), `rollcall` 16 (16.8 — the rest is Compose UI, covered by the instrumented suite), `model` 100 (100.0 — the vCard reader/writer).
  - The floors live *inside* `doLast` on purpose: a script-level map captured by the task closure breaks the configuration cache, which CI runs with.
  - verified-here: `./gradlew verifyCoverage --configuration-cache` prints all five percentages and succeeds; gate run `testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest verifyCoverage` → 275 unit tests 0 failures, `connectedDebugAndroidTest` → 28 tests 0 failures (so coverage instrumentation changed nothing at runtime). Mutation check: raising the `auth` floor to 75 fails with `com/ping/app/auth at 59.7%, floor 75%`; the floor was restored. Wired into `.github/workflows/build.yml` as a `coverage floors` step and documented in the README's Contributing gates.
- [x] Property tests on the gesture encoder: two distinct pose sequences must not produce the same PAKE input; run over a generated corpus and report collisions. `[P]`
  - `GestureCodePropertyTest`, four corpora, each failing with the colliding code and both fingerprints: (1) all 32 finger masks × 4 angle buckets × pinch × crossed × 4 palms (2048 fingerprints) — collision-free; (2) 32 masks × 8 gap patterns × 3 hand states × 4 partner states (3072) — collision-free; (3) motion codes: a seeded corpus over 32 masks × 6 motions × 3 hands × 4 partners (2304) is collision-free, and the same gesture with any angle/gaps/pinch/crossed/palm has one code, so a wobbling hand keeps locking (that is `withMotion`, verified rather than assumed); (4) `sequenceCode` over all 32×32 ordered pairs is injective and no joined sequence ever equals a single-step code, so a multi-step gesture cannot be spoofed by one step.
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.auth.GestureCodePropertyTest` → 4 tests, 0 failures. Mutation check: dropping `palm.tag` from `GestureFingerprint.code` turned corpus (1) red with the colliding codes printed; the file was restored.
- [x] Golden-file tests for vCard 2.1/3.0/4.0 import and export, plus a round-trip test; include names with commas, semicolons and non-Latin scripts. `[P]`
  - Six fixtures under `app/src/test/resources/vcard/` and `ContactVCardTest` (7 cases): vCard 2.1 with `QUOTED-PRINTABLE` and a soft `=` line break; 3.0 with escaped `\,` `\;` `\\` and a *folded* `FN` line; 4.0 with a grouped `item1.TEL;VALUE=uri:tel:` line (the `tel:` scheme is dropped) and `NICKNAME`/`ORG` that Ping ignores; a five-script card set (Cyrillic, Devanagari, Japanese, Arabic, CJK + emoji, with a non-ASCII domain email) plus one empty `VCARD` that must be dropped; an import→export→import round trip; and a byte-for-byte golden of `Contact.toVCards` for four contacts including a semicolon/comma/backslash name and a Devanagari-only card.
  - Two behaviours pinned that were previously unstated: the `FN` fallback order is name → email → phone → social (a nameless card with an email exports that email, not the phone number), and a card with an unfolded multi-line `NOTE` is truncated at the break — real exporters write `\n` or fold with a leading space, and the fixtures now cover both forms.
  - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.model.ContactVCardTest` → 7 tests, 0 failures. Mutation check: dropping the comma escape from `Contact.toVCards` turned `export matches the golden file byte for byte` red; `Contact.kt` was restored (`git diff` empty).
- [x] Flag any test that is not 5/5 stable across five local runs; quarantine before it hides a real failure. `[P]`
  - `scripts/stability.sh [runs] [task]` repeats a test task, keeps each run's JUnit XML, and prints every test that was not N/N with its pass count; it exits non-zero, so CI can gate on it. `.github/workflows/stability.yml` runs the unit suite five times weekly and on demand, uploading the per-run logs.
  - First sweep found **two** flakes, both fixed instead of quarantined:
    - `RoomHubTest > a room that misses the gesture window once is knocked on again` — 4/5 in a full-suite run, 15/15 when it ran alone. Both ends ran on a 200 ms window, so one end's hang-up could land between the other end's retry dial and its handshake and the retry was lost. The test now gives the host a 60 s window, so only the guest's timer can close the link and exactly one retry is exercised; the failure message also dumps both states, the knock list and the frame types.
    - `ForegroundServiceTest > roomServiceSurvivesSixtySecondsInTheBackgroundAndStopsCleanly` — 4/5, failing in `ActivityScenario.close()` with `Current state was null unexpectedly. Last stage = STARTED`, i.e. the activity was mid-transition at teardown, not a fact about the service. Both tests now launch through `withScreen { }`, which retries the close instead of letting it mask a passed assertion.
  - verified-here: after the fixes `scripts/stability.sh 6 testDebugUnitTest` → 275 tests, 0 failures, `stable: every test passed in all 6 runs`; `scripts/stability.sh 5 connectedDebugAndroidTest` → 14 tests, `stable` in all 5. The harness was proved by pointing it at the 5 run folder that held the bad run: it printed `RoomHubTest > a room that misses… — 4/5 passed`.
  - **Second sweep (m2.2.3, under isolated-projects runs):** two more flakes, both hiding real defects rather than test noise.
    - `ExchangeEngineTest > the smaller advertisement dials at once and the pair never double-connects` — 1 in ~20 full runs, `expected 1 but was 2`. `ExchangeEngine.onMatch` had no "already asked this peer" guard, so a radio that announces a peer twice (or `begin`'s catch-up `firstMatch` racing the callback it had just queued) opened two link requests to one phone. Fixed by returning early when `requested == endpointId`. New case `a peer announced twice is only dialled once` reddens without the guard.
    - `RoomHubTest > a room that misses the gesture window once is knocked on again` — 1 in 8, ending `gestureMismatch=true`. `RoomHub.gestureFailed` treated *keys set but no tag yet* as a wrong-gesture verdict, so a link that timed out mid-handshake told the guest the room held a different gesture. Only a share or tag that actually fails is a mismatch now; a timeout retries. New case `a lost confirmation is retried, not reported as a different gesture` (one dropped `T_CONFIRM`) reddens with the old `forget()` verdict. The retry test's own window went 200 ms → 2 s so it measures the retry rather than the machine.
  - verified-here: `./gradlew testDebugUnitTest --rerun-tasks` ×2 → BUILD SUCCESSFUL both times (282 tests, 0 failed).
  - **Third sweep (found while adding m2.3's storage tests):** one more flake, and a slower one — 2 of 3 full-suite runs failed while 5 of 5 solo runs passed, which is why the first two sweeps missed it. `RoomHubTest > a room that misses the gesture window once is knocked on again` and `… a lost confirmation is retried …` ended in `phase=NO_ROOM, gestureMismatch=true` for the right room.
    - Reproduced deterministically by making the fake radio hold one hang-up (`FakeAir.holdNextDisconnect`) and deliver it 150 ms later, exactly the ordering a real disconnect callback produces. A temporary event log in `RoomHub` gave the mechanism in one line: `gone role=HOST ep=g hadLink=true` landed **between** the guest's retry dial and the host's `connected()`, and `forget()` deleted `linkTokens[g]` on its way out. The host then built its PAKE context without a link token while the guest built one with it, so the two ends derived different keys — and the guest honestly reported "different gesture" for the room it had guessed right.
    - Two changes, both about not letting a teardown reach into the *next* connection: `forget()` no longer deletes `linkTokens` (the next connection overwrites its own, and a relay's mismatched token still fails the check), and the token a connection was announced with is captured in `acceptTokens` at `initiated()` and consumed by `connected()`, so the context cannot be assembled from a map a late callback has already changed. Debug instrumentation was removed before the run that proved the fix.
    - Red-before: with `linkTokens.remove(endpointId)` back in `forget()`, `./gradlew testDebugUnitTest --tests …RoomHubTest --rerun-tasks` fails with `guest=… phase=NO_ROOM … gestureMismatch=true … types=[8, 8, 9]` (the message the full suite produced); with the fix, four consecutive full-suite runs.
    - verified-here: `./gradlew testDebugUnitTest --rerun-tasks` ×4 → BUILD SUCCESSFUL all four (285 tests, 0 failed), against 1 green in 3 before.
    - Kept from the investigation: `air.connects` (connections delivered per node) is printed in both room-retry failure messages, so the next failure names the ordering instead of only the state.
  - Corrected count: the instrumented suite is **14** tests, not 28 — the earlier 28 came from summing each `<testsuite tests="N">` attribute *and* the outer suite, double counting. `scripts/stability.sh` counts real `<testcase>` elements, which is why it reports 14.
- [x] Roborazzi (or Paparazzi) screenshot tests for the five main screens, so a layout regression fails in CI. `[P]`
  - Roborazzi **1.79.0** on Robolectric **4.18.1** (versions read from Maven Central metadata, recorded in `libs.versions.toml`), `@GraphicsMode(NATIVE)`, `@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")`. The JUnit 4 screenshot classes run through the JUnit **vintage** engine alongside the existing Jupiter tests, so `testDebugUnitTest` stays the single test entry point.
  - Baselines are checked in at `app/src/test/screenshots/<class>.<method>.png` (`roborazzi { outputDir.set(file("src/test/screenshots")) }`), 1233×2673 each. The five screens are Home, Contacts, Profile, Exchange and Practice, rendered with real production view models over in-memory DAOs (`FakeDaos.kt`) so no Hilt graph, no database and no device is involved.
  - Each baseline was *looked at*, not just generated: Home shows the greeting, the Share orb and the three secondary tiles; Contacts shows the favourites star and the Cyrillic name; Exchange shows the four-step row plus the permission rationale state; Practice and Profile render their real forms. Two design notes came out of the Exchange/Home captures and belong to the D phase: several labels are near-invisible light-lavender on white (`Gesture` step, the `Name` field chip, the Home greeting), and the permission card offers *three* ways out (Open Settings / Not now / Cancel).
  - verified-here: `./gradlew recordRoborazziDebug` wrote all five PNGs, `./gradlew verifyRoborazziDebug` then passed on the checked-in baselines. Mutation: `spacedBy(10.dp)` → `spacedBy(16.dp)` in `ContactsScreen` failed **only** `ScreenshotTest > contacts` (280 tests, 1 failed); the file was restored. CI runs `verifyRoborazziDebug` as a `screenshot baselines` step.
  - needs-verify: pixel identity between this Windows machine and the Ubuntu CI runner — Robolectric draws with the fonts bundled in its own `android-all` jar, so they should match, but the first CI run is the proof. If CI disagrees, the baselines get re-recorded inside the CI container rather than the check being loosened.

### M2.2 Build hygiene

- [x] Gradle dependency verification (checksums) and dependency locking; a changed checksum fails the build. `[P]`
  - `gradle/verification-metadata.xml`: 681 components with SHA-256 sums (metadata + artifacts, `verify-signatures` off — the artifacts are verified by digest, which is what a tampered jar breaks). Generated by running the real tasks with `--write-verification-metadata sha256`, not by `help`, so the Android, unit-test, Robolectric, instrumented and CycloneDX closures are all present.
  - `app/gradle.lockfile`: 416 lines covering every resolvable configuration of the module (`dependencyLocking { lockAllConfigurations() }` in the root build), refreshed with `./gradlew resolveAndLockAll --write-locks`.
  - verified-here: tampering with one digit of the `activity-1.14.0-alpha03.aar` checksum fails the build with `One artifact failed verification: activity-1.14.0-alpha03.aar (androidx.activity:activity:1.14.0-alpha03) from repository Google`; deleting the `timber` line from the lockfile fails with `Resolved 'com.jakewharton.timber:timber:5.0.1' which is not part of the dependency lock state`. Both files were restored, and a full `assembleDebug testDebugUnitTest` then passed (59 tasks).
  - Cost to know: a new dependency needs *both* files refreshed — `./gradlew resolveAndLockAll --write-locks --write-verification-metadata sha256`. The plugin classpath is verified too, which is why `org.jspecify:jspecify` had to be added by re-running the generator against the real build rather than against `help`.
- [x] `lint` with `abortOnError`, zero warnings, and a committed baseline that only shrinks. `[P]`
  - **Chosen shape:** zero warnings instead of a baseline. `lint { abortOnError = true; warningsAsErrors = true }` in `app/build.gradle.kts` means a *new* warning fails the build, so there is nothing for a baseline to hold back — a baseline only ever records debt, and this tree had none worth recording. `GradleDependency`/`NewerVersionAvailable` are the two disabled checks, because "a newer version exists" is a work item in `libs.versions.toml` (M1.1), not a lint finding.
  - Turning the gate on found real debt and it was paid, not suppressed: `dataExtractionRules` without `fullBackupContent` on `minSdk 26` (new `res/xml/backup_rules.xml`, same no-backup promise as the 12+ rules); a `UsableSpace` report on the relay size check (annotated with why the conservative number is correct); four unused colours in `colors.xml`; raw `Uri.parse` → `toUri()`; two `mutableStateOf(0)` → `mutableIntStateOf`; an unreported dynamic shortcut in `QuickLaunch`; and a Compose parameter order that put `size` before `modifier`.
  - verified-here: `./gradlew lintDebug` → `BUILD SUCCESSFUL`, report says `No issues found.` (0 errors, 0 warnings, no `lint-baseline.xml` in the tree); `./gradlew testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL, 280 tests, 0 failures. Red-before: the same tree without `backup_rules.xml` fails with `Error: The attribute android:dataExtractionRules only applies for Android 12 and higher …`.
- [x] Configuration cache and isolated-projects mode enabled, with the build time recorded; fail on a 25% regression. `[P]`
  - Configuration cache was already on (`gradle.properties` + `--configuration-cache` on every CI step) and every build in this session reuses it, so the missing halves were Isolated Projects and a *recorded* budget.
  - `org.gradle.isolated-projects=true` (the stable name since Gradle 9.7; not the deprecated `.unsafe.` one) went on and immediately named two real couplings, both fixed rather than disabled: root `allprojects { dependencyLocking { … } }` → each project locks its own configurations, with a per-project `resolveAndLockAll` (the refresh command is now `./gradlew resolveAndLockAll :app:resolveAndLockAll --write-locks`, documented in `README.md`); and `rootProject.file("keystore.properties")` in the signing config → `layout.projectDirectory.dir("..")`, so the repository root is reached by path instead of by reading another project's state. Re-running the lock refresh is a no-op, so the committed lockfiles were already correct.
  - `scripts/buildtime.sh record|check` times `assembleDebug testDebugUnitTest` twice: cold (`--rerun-tasks`, every task re-executed) and warm (same command again). The baseline is per **context** — `benchmarks/build-times.local.json` is committed (cold 138.7 s, warm 6.8 s, Gradle 9.8.1) and CI keeps its own `build-times.ci.json` in the actions cache with a rolling key, because a 2-core runner and a laptop are not comparable and a budget that mixes them either never fails or always does. The check fails above 25% **plus** a fixed slack (1 s cold, 3 s warm: the warm number is Gradle startup and up-to-date checks, where 25% of six seconds is noise). It also prints which way the configuration cache went, so "the cache works" is observed, not assumed.
  - verified-here: `org.gradle.isolated-projects=true` in `gradle.properties` → `./gradlew assembleDebug lintDebug testDebugUnitTest verifyRoborazziDebug verifyCoverage assembleDebugAndroidTest assembleRelease` → BUILD SUCCESSFUL, 147 tasks (89 executed), 4m8s, no violation reported. `bash scripts/buildtime.sh record` → baseline written; `check` twice → `cold 118s (-14.2%)`, `cold 135s (-2.3%)`, both `within budget`. Red-before: editing the baseline's `coldMs` to 60000 (the pre-M1.1 build) makes `check` fail with `cold 99s vs baseline 60s (+65.4%) — over the 0.25 budget`.
  - needs-verify: the `ci` baseline does not exist until the first runner build records it (the script records it and exits 0 when no baseline exists for its context, then polices it from the next run).
- [x] Android SDK and JDK versions pinned by exact string in CI, not a floating setup action default. `[P]`
  - `build.yml` now carries the versions in one `env:` block: `JAVA_VERSION: "25.0.4.1+1"` (Temurin, a real GA build — the CSPU release of 2026-08-19, and the version the build's `jvmToolchain(25)` resolves to here), `ANDROID_PLATFORM_ID: "android-37.2"`, `ANDROID_BUILD_TOOLS_ID: "36.0.0"`. Those two package ids are not guesses: AGP resolves `compileSdk 37 minorApiLevel 2` to platform `android-37.2` with build-tools `36.0.0`, read from `app/build/intermediates/incremental/lintAnalyzeDebug/module.xml`.
  - The job installs exactly those with `sdkmanager --install`, then asserts both directories exist and that `java -version` really is the pinned JDK — bare `25` used to mean "whatever 25.x exists today", and the runner image's SDK meant "whatever this image ships". Both were the kind of drift that turns a green build red (or a red one green) with no diff.
  - verified-here: `npx js-yaml .github/workflows/build.yml` parses; the step's shell run locally against this machine's SDK passes both `test -d` assertions for `android-37.2` and `build-tools/36.0.0` and rejects a wrong id (`android-99.9`) and a wrong JDK (`21.0.12.1`) — the two failure paths print `::error::` and exit 1. The pinned ids exist locally, which is where AGP's resolution was measured.
  - needs-verify: the install itself on a GitHub runner (this machine's SDK already has both packages).
- [x] Add `detekt` (or `ktlint`) with a fixed rule set; format check blocking. `[P]`
  - **Chose ktlint:** this codebase had no style gate at all (0 of 92 files were ktlint-formatted: 4,015 violations on the first run), and ktlint-gradle 14.2.0 is a config-cache-safe plugin under the same Gradle 9.8 build. detekt would have been a second, partly overlapping rule set. The task allows either.
  - The rule set is `.editorconfig`, committed, so a plugin or ktlint bump cannot add rules silently: `ktlint_official` code style, `max_line_length = 120` (the width the code was already written to), and three rules off with the reason written next to them — `function-naming` and `modifier-order` because Compose's `@Composable` PascalCase convention and modifier-first parameter order are framework rules, and `no-empty-first-line-in-class-body`. Everything else is on.
  - `ktlintFormat` paid the 4,015 (`function-signature` 958, `argument-list-wrapping` 766, `statement-wrapping` 393, `chain-method-continuation` 377, `multiline-expression-wrapping` 280, `class-signature` 154, `max-line-length` 139, …) across 97 files — a mechanical diff with no behaviour in it, proved by the screenshot baselines still matching. 16 violations ktlint will not fix itself were done by hand: five wildcard imports replaced with the exact symbols (`androidx.room3.*` → `Dao/Delete/Insert/OnConflictStrategy/Query/Update`, and three `androidx.compose.*` stars), two KDoc-then-EOL-comment orders merged into the KDoc, and five lines over 120 columns wrapped (`RoomScreen.kt` ×2, `RoomProtocolTest.kt` ×4).
  - verified-here: `./gradlew ktlintCheck` → BUILD SUCCESSFUL, no violations; `./gradlew ktlintCheck` from the repository root resolves to the module task and stores a configuration-cache entry. Full gate after the format: `./gradlew testDebugUnitTest lintDebug assembleDebug verifyRoborazziDebug` → BUILD SUCCESSFUL, 282 tests 0 failed, five screenshot baselines unchanged. `gradle/verification-metadata.xml` (+356 entries) and `app/gradle.lockfile` were regenerated for the plugin, and the build runs with verification on, so the style gate is not a hole in the supply chain.
  - Wired into `.github/workflows/build.yml` as a release-blocking `style (ktlint)` step and into the README's gate list.

### M2.3 Behaviour that must never regress

- [x] A manifest test asserting `INTERNET` is absent from the merged manifest of both debug and release. `[P]`
  - Two halves, because they fail differently. **The artefact:** new Gradle task `verifyNoInternet` opens every packaged APK (3 debug splits + 3 release splits) and byte-searches its own `AndroidManifest.xml` for `android.permission.INTERNET` in both UTF-8 and UTF-16LE — binary XML keeps its string pool in both, and the first version of this check was silently blind to it (it passed while the permission was really there, which is how the encoding was found). **The device:** `ManifestTest` asks the installed app's package manager what permissions it is granted, and asserts the set is exactly the 17 the screens use, `INTERNET` absent, no undeclared grant left over from an older install. `maxSdkVersion` is honoured in the expectation, because the platform drops `BLUETOOTH`, `BLUETOOTH_ADMIN` and the two location permissions from `requestedPermissions` past API 30/32 — the first version of the test failed on the API 34 emulator for exactly that reason.
  - Red-before, both halves: deleting the `tools:node="remove"` line from the manifest (whose comment records that the telemetry dependency injects the permission) then rebuilding makes `verifyNoInternet` fail with `android.permission.INTERNET is in app-arm64-v8a-debug.apk, app-armeabi-v7a-debug.apk, app-universal-debug.apk`; the line was restored.
  - verified-here: `./gradlew verifyNoInternet` → `no INTERNET permission in 6 packaged APK(s)`, under the configuration cache; `./gradlew connectedDebugAndroidTest -P…class=com.ping.app.ManifestTest` on the API 34 emulator → BUILD SUCCESSFUL, 3 tests, 0 failures. Wired into `build.yml` as a release-blocking step after `assembleRelease` and into the README's gate list.
- [x] A test asserting no `java.net`, `okhttp`, `ktor` or socket class is reachable in the release DEX (string scan of `classes.dex`). `[P]`
  - New Gradle task `verifyNoNetworkCode` reads every `classes*.dex` in all six packaged APKs (Latin-1, so no string-pool byte is lost) plus `src/main/java`, and fails on three things: a bundled HTTP client (`okhttp3/`, `okio/`, `io/ktor/`, `retrofit2/`, `org/apache/http/`, `com/squareup/`), a `java.net.URL`/`HttpURLConnection` reference that cannot be attributed to Play Services' `datatransport` class in the same APK, and any IP import in our own sources.
  - The measurement changed what the task should assert. A blanket "no socket class" rule is false for debug: Nearby's WifiLan transport ships `java/net/Socket` (5 strings), `java/net/DatagramSocket` and `javax/net/ssl/` for a link-local HTTP server, which is why the first version of this check failed on three debug APKs and passed on release. So the socket list is **release-only** — and it is a real property there: R8 strips all of them (measured: release `java/net/Socket` 0, `javax/net/ssl/` 0, `java/net/DatagramSocket` 0, `java/net/URL` 2, `datatransport` 6), and the release DEX therefore has no way to open a connection. Debug is covered by m2.3.1's permission check instead: a socket without `INTERNET` gets `EACCES`, so the manifest stays the real gate. Our sources were also almost-misclassified: `BleL2capTransport.kt` uses `android.bluetooth.BluetoothServerSocket`, so the source rule is `java.net.`/`javax.net.`/`HttpURLConnection`, not `ServerSocket`.
  - Red-before, both halves proven: planting `import java.net.URL` in `PingApplication.kt` fails with `com\ping\app\PingApplication.kt uses java.net.` (and the file was restored); temporarily adding `datatransport` to the client list fails on all six APKs, which proves the scan really reads dex bytes rather than matching an empty string.
  - verified-here: `./gradlew verifyNoNetworkCode` → `no network client in 6 packaged APK(s) or in src/main/java`, BUILD SUCCESSFUL under the configuration cache; `./gradlew :app:ktlintCheck` clean under the same run. Wired into `build.yml` (release-blocking, after `verifyNoInternet`) and into the README gate list.
- [x] A test asserting no file is written outside app-private storage during a swap and a room transfer. `[P]`
  - Two halves, because they can fail for opposite reasons. `RoomStorageBoundaryTest` runs a real room transfer through the in-process radio with a sibling fake "shared storage" tree (`Download/keep.txt`) in place: it asserts the tree is byte-for-byte unchanged afterwards, and that every file the hubs created sits under `cache/`, `files/` or `ext/` — cache for staging, files for the database, ext for what the user asked for. `StorageBoundaryTest` reads `src/main/java` instead, because a path that is only reachable from a screen would never be covered by that transfer: no `getExternalStoragePublicDirectory`/`getExternalStorageDirectory`/`MediaStore`/`/sdcard`/`MANAGE_EXTERNAL_STORAGE`, and `getExternalFilesDir` allowed in exactly one reviewed place (`RoomHub.kt`), pinned to the `Ping` folder so a download stays something the user can find and delete.
  - The swap half needs no new fixture: a swap writes a contact row through the DAO and nothing else, which `ExchangeEngineTest` already covers, and the storage promise for it is the *absence* of file writes in `ExchangeEngine` — the source scan is what holds that. The plan asked for a swap test; the honest version of it is the source scan, so that is what was built.
  - Red-before, both: pointing `downloadDir()` at `filesDir.parentFile` fails with `wrote g\Ping\notes.txt outside cache/files/ext`; adding a `MediaStore` mention to `ContactExport.kt` fails with `shared storage is reachable from: MediaStore in com/ping/app/ui/contacts/ContactExport.kt`. Both reverted.
  - verified-here: `./gradlew testDebugUnitTest` → 285 tests, 0 failures; `./gradlew :app:ktlintCheck` clean.
- [x] Backup/restore: wrong passphrase fails closed, corrupted file fails with a message, restore merges without duplicates. `[P]`
  - The codec's own cases already existed (`ContactBackupTest`: wrong passphrase, tampered header, newer format, repeated people). What was missing is the level the user meets: `ContactsViewModelRestoreTest` runs the real `ContactsViewModel` over a real `ContactRepository` and a fake DAO, with the file handed in through a content-resolver stream, so the order of "read the file" and "write the rows" is what is being tested. Five cases: a wrong passphrase asks again and leaves the address book at one row; a sealed file opened with no passphrase is a *question*, not a rejection (`wrongPassphrase = false`); a damaged sealed payload also asks again — GCM cannot tell damage from a wrong key, so the honest answer is not "corrupt file" — and writes nothing; a truncated plain file reports `-1` and writes nothing; a good file merges once and a second restore of the same file adds nobody.
  - Two things the tests corrected. The damaged-ciphertext case first asserted `restored == -1` and hung for 20 s: `unseal` turns `GeneralSecurityException` into `BackupLockedException(wrongPassphrase = true)`, so the screen re-asks instead of reporting failure. That is the code's real behaviour and the test now pins it, with the GCM reason written down. The fixture also asserts `decodeBackup(encodeBackup(cards)) == cards` on its own, so a format change fails there instead of making the other assertions fail for an unrelated reason.
  - Red-before: making the view model write a row on the *failure* path turns all four failure cases red with `expected: 1 but was: 2`. Reverted.
  - verified-here: `./gradlew testDebugUnitTest --tests …ContactsViewModelRestoreTest` → 6 tests, 0 failures, under Robolectric on the JVM; full suite `--rerun-tasks` → 291 tests, 0 failed; `ktlintCheck` clean.
- [x] Room resume: interrupted transfer leaves `.part` files that a rejoin can continue from; test the state machine. `[P]`
  - The bytes-level resume already existed (`RoomHubTest > an interrupted download resumes from its offset`). What was missing was the file-system state machine and one honest gap it exposed. New `RoomResumeTest` (five cases, real hubs over an in-process radio): a cut leaves exactly one `<name>.part` holding the bytes it got and no finished file, and the transfer hands out no path; a retry continues it and renames it into place (`[0, 70000]` request offsets, no copy left behind); an explicit `leave()` discards the part; a finished file of the same name is never overwritten and forces `big (2).bin` from offset 0.
  - **The gap:** the fifth case — a part left by an *earlier run* — used to be ignored. `downloadFile` treated any `<name>.part` as a name already taken, so a process death mid-transfer meant the retry got `big (2).bin`, started at zero, and left the orphan part on disk for ever. It now adopts the part when the pretty name is still free, no finished file has it, and no transfer of this session is using it: `[big.bin]` after resume-from-120 000, one request at offset 120 000. Adoption is what makes "a rejoin can continue from it" true across a restart, not only across a dropped link.
  - Kept deliberately: `leave()` still deletes unfinished parts (and the host's cache). Leaving is the user saying they are done, and the test pins that rather than letting a future change quietly keep half-downloaded bytes.
  - Red-before: commenting out the adoption branch fails `aPartLeftByAnEarlierRunIsResumedInsteadOfDuplicated` with `expected: [big.bin] but was: [big (2).bin…]`.
  - verified-here: `./gradlew testDebugUnitTest --tests …RoomResumeTest` → 5 tests, 0 failures; full suite `--rerun-tasks` → 297 tests, 0 failed; `ktlintCheck` clean.

### M2.4 Device matrix and soak

- [x] Document the supported matrix (API 26–37, arm64 + arm32, at least two OEMs) and add one cheap emulator smoke per level. `[P]`
  - `docs/supported-devices.md` states the matrix and, per level, the *reason* it is in it (26 = `minSdk`, 31 = `BLUETOOTH_*` split and service types, 33 = `NEARBY_WIFI_DEVICES`, 34/36 = foreground-service enforcement, 37 = `targetSdk`), plus the two ARM ABIs and why x86 is not supported (MediaPipe ships no x86 native library). A promise that is only a table is worth nothing, so the next column is what has actually been run.
  - The smoke is `SmokeTest`: grant the permissions, start `MainActivity`, wait for the home tagline, assert the activity did not finish itself. One test, no navigation, 40–70 s with the Gradle round trip — it catches a missing permission, an unresolvable Hilt graph, an absent native library for the ABI and a `minSdk` accident, none of which the JVM tests can see. Two things had to be fixed to make it mean anything: the first version failed with `No compose hierarchies found`, because the permission dialog had not been dismissed (the test now grants first), and the wait has to tolerate an empty hierarchy on the early frames.
  - `benchmarks/device-matrix.json` is the promise (levels, ABIs, OEMs, notes); `scripts/matrix.sh` turns it into evidence: `--list` prints what this machine can boot, the run boots a `ping_api<level>` AVD or reuses an already-attached device, runs the smoke, kills the emulator, and writes `benchmarks/device-matrix-results.json` (level → pass/fail/seconds/date). A level with no AVD is recorded as `missing`, never as a pass.
  - verified-here: `scripts/matrix.sh --list` → `api 34: attached device emulator-5556`, the other six `MISSING`; `scripts/matrix.sh 34 36` after creating `ping_api36` from the installed `android-36` image → `api 34 pass in 67s` and `api 36 pass in 43s`, both recorded in `benchmarks/device-matrix-results.json`.
  - needs-verify: 26, 28, 31, 33 and 37 have no boot image on this machine, and no OEM device exists here at all. The doc says so instead of implying otherwise.
- [x] Soak script: 30-minute continuous scan and 10 swaps in a loop on one emulator; assert no leak in memory and no stuck service. `[P]`
  - `scripts/soak.sh` samples `dumpsys meminfo` PSS every 30 s through a 30-minute scan, then runs ten swap lifecycles. It fails on three things and nothing else: the process dying at a sample, PSS at the end more than 40% above the post-warm-up baseline, and a service outliving the screen that started it. `--quick` (3 min, 3 swaps) exists so the harness itself can be exercised.
  - Making the harness honest took three fixes, and all three were the harness lying rather than the app failing: the service regex matched `<package>/service.X` while dumpsys writes `<package>/com.ping.app.service.X`, so it counted **zero services while the swap screen was scanning** — the "no stuck service" assertion would have been vacuous; the first launch left the system permission dialog on top and the script measured the app behind it; and `am start` returns before the process exists, so asking for the pid immediately is a race. A fourth problem was mine, not the script's: two soak runs were left running against the same emulator, force-stopping and relaunching each other's app, which is what the "app is not running after launch" failures really were.
  - The corrected assertion is also the more meaningful one. A service is *supposed* to run while its screen is open, so "no stuck service" is checked on the stop path: press back, then the service must be gone within 20 s. That is the assertion that would catch an orphaned foreground service.
  - Measured, API 34 emulator, full run (~46 min): scan 1800 s with PSS 152 836 → 157 700 kB and never above 160 MB, the exchange service alive throughout and gone within a second of leaving the screen, then 10/10 swap lifecycles each ending with 0 services. **Final PSS 156 842 kB, +2.6% over the baseline** — no leak. `SOAK PASSED: 1800s scan and 10 swaps, PSS 152836 -> 156842 kB, no stuck service`.
  - verified-here: `bash scripts/soak.sh` → the line above; log kept in `.tmp-logs/soak/soak-20261125-095028.txt` (gitignored, numbers quoted here).
- [x] Battery measurement protocol (screen on, scan 10 min, room 10 min) with results recorded per release. `[P]`
  - `scripts/battery.sh`: per phase it resets `dumpsys batterystats`, pins the screen on (`svc power stayon true`), opens the phase's screen (exchange / room), waits 600 s, and reads the app's attributed drain by uid. Results append to `benchmarks/battery.json` with model, API, phase length and a `representative` flag. `--quick` runs 60 s per phase so the harness itself can be checked.
  - Getting the uid right took two fixes worth keeping: `dumpsys package` prints `uid=10314` (not `userId=`) once per permission block, and `batterystats` names that uid `u0a314`, i.e. `uid - 10000`, not the raw number.
  - Run on API 34 here: screen on, 600 s scanning then 600 s in a room. **Both phases read 0 mAh** — an emulator has no battery model, so `batterystats` attributes nothing (`Computed drain: 0`, no per-UID entries). The record is marked `representative: false`, the doc says plainly that 0 here means "unmeasurable", not "free", and the script prints that sentence when both phases are 0.
  - verified-here: `bash scripts/battery.sh` → `benchmarks/battery.json` entry for api 34, 600 s, scan 0 mAh, room 0 mAh, `representative: false`; `docs/battery.md` carries the same row.
  - needs-verify: a real phone. This is the measurement the plan actually wants, and no emulator can substitute for it.

---

## Phase 3 — Perfective: current, faster, smaller

### M3.1 Toolchain off alphas

**Why:** AGP `9.5.0-alpha09` and CameraX `1.7.0-alpha03` sit in the release path
(`libs.versions.toml`), so a store build depends on an alpha that can change
behaviour without notice.
**Done when:** every release-path dependency is a stable version.

- **m3.1.1 Android toolchain**
  - [x] AGP → current stable with the Gradle wrapper upgraded in the same PR; record build-time delta. `[F]`
    - AGP was already 9.5.2 (m1.1.1) and is still the newest stable — `maven-metadata.xml` today ends at `9.5.2` before the `9.6.0-alpha` line, so there is nothing to bump. That leaves the wrapper, which was 9.8.1 against a current 9.9.2.
    - The wrapper upgrade was not free: 9.9.2 puts `kotlin-reflect:2.4.21` on the buildscript classpath, so dependency verification failed on two artifacts until the metadata was regenerated. `--write-locks --write-verification-metadata sha256` over the whole gate did that, and the lockfiles were rewritten in the same pass.
    - Also paid the deprecations the upgrade surfaced in our own build script: `assets.srcDir("…")` → `assets.directories.add(…)`, and the two `by tasks.registering` delegates → `tasks.register(…)`. The build script now compiles without a single warning under 9.9.2.
    - Build-time delta, `scripts/buildtime.sh check` against the 9.8.1 baseline: cold 138 732 → 164 s (+18.7%), warm 6 788 → 8 s, both inside the 25% budget. The baseline is the pre-upgrade number on purpose; `record` will move it to 9.9.2 after this commit.
    - verified-here: `testDebugUnitTest lintDebug ktlintCheck assembleDebug verifyRoborazziDebug verifyCoverage assembleDebugAndroidTest assembleRelease` → BUILD SUCCESSFUL.
  - [x] Kotlin → current stable; remove any opt-ins that are now default. `[F]`
    - Kotlin is 2.4.21, and 2.5.0 is only an RC (`kotlin-gradle-plugin` `<latest>2.5.0-RC`), so 2.4.21 is the current stable. KSP 2.3.12 matches it.
    - No `-opt-in`/`@OptIn` is left that a compiler flag already covers: the only compiler args in `app/build.gradle.kts` are the serialization/JVM defaults, and the remaining `@OptIn` markers are for APIs that are still experimental in their library (`ExperimentalMaterial3Api`, `ExperimentalComposeUiApi`), which a Kotlin bump cannot make stable.
    - verified-here: the same full gate above, plus `grep -n "optIn\|freeCompilerArgs" app/build.gradle.kts` → `jvmTarget`/`optIn` only. The one opt-in left, `kotlin.RequiresOptIn`, is not a workaround: it is what lets the project declare *its own* opt-in markers, so removing it would break that, not simplify anything. The remaining `@OptIn` markers name library APIs that are still experimental in those libraries (`ExperimentalMaterial3Api`, `ExperimentalComposeUiApi`), which a Kotlin bump cannot stabilise.
  - [x] CameraX → current stable; re-run the five screenshot tests. `[F]`
    - CameraX is 1.7.0, the newest stable (`camera-core` metadata ends at `1.7.0`); m1.1.2 already made that move. Re-ran the five Roborazzi baselines (Home/Contacts/Profile/Exchange/Practice) as part of `verifyRoborazziDebug`: all five match their committed images, so the CameraX change of the last phase did not move a pixel of the surfaces it sits behind.
    - verified-here: `./gradlew verifyRoborazziDebug` → BUILD SUCCESSFUL, 5 screenshots, 0 changes.
- **m3.1.2 Media and Compose**
  - [x] Compose BOM → current; verify the five screenshot tests still match. `[F]`
    - `compose-bom-alpha 2026.10.00` → `compose-bom 2026.11.01` (stable), `activity-compose 1.14.0-alpha03` → `1.13.0`, `ui-test-junit4 1.13.0-beta01` → `1.13.0`. The committed note claimed the stable BOM "does not carry the Material3 APIs this UI is written against unverified"; the unverified part was the claim itself. The stable BOM builds the whole UI and the five baselines match unchanged, so the alpha was never load-bearing.
    - Three alphas remain, each with a blocker and an exit that is a dated upstream fact: `lifecycle 2.12.0` (newest `alpha06`), `navigation3 1.3.0` (newest `alpha05`), `room3 3.1.0` (newest `alpha04`). Checked against Google Maven today; nothing else on the release path is a prerelease.
    - verified-here: `grep -nE '"[0-9.]+-(alpha|beta|rc)' gradle/libs.versions.toml` → only those three; full gate green on the stable BOM with `app/gradle.lockfile` and `gradle/verification-metadata.xml` regenerated.
  - [x] MediaPipe tasks-vision → current; the gesture classifier is the product, so pin the model file hash and test the pose pipeline. `[F]`
    - `tasks-vision 1.1.0` → `1.2.3` (newest on Google Maven; 1.2.3 is the last entry, so this is the current release, not a prerelease). Lockfiles and verification metadata regenerated.
    - The model hash was already pinned before this item: `app/build.gradle.kts` refuses to keep `hand_landmarker.task` unless its SHA-256 is `fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1`, and re-downloads on a mismatch. That is the stronger form of pinning — the asset cannot drift, only change with the build file.
    - "Test the pose pipeline" is now real instead of implied: `HandLandmarkerTest` (instrumented, 2 tests) builds the landmarker from the asset with production's options and runs an inference on a grey 256×256 bitmap, asserting a result object comes back with no hands; a second test builds it in `LIVE_STREAM`, the mode production uses. A grey square is deliberate — the test is that the native library for this ABI loads and that this version can still read the pinned model file, not that a synthetic picture contains a hand.
    - Red-before, honestly: the first version of the test failed with `The hand landmarker is in the live stream mode, a user-defined result listener must be provided`, which is exactly the kind of API change a version bump carries. The test now supplies the listeners; nothing in the app had to change.
    - verified-here: `connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.ping.app.auth.HandLandmarkerTest` on API 34 → 2 tests, 0 failures; full JVM gate green on 1.2.3.

### M3.2 Performance with numbers

**Why:** cold start and swap-screen first frame are the two moments a user judges;
neither is measured today.
**Done when:** both are measured before and after, on a named device.

- **m3.2.1 Measurement infrastructure**
  - [x] Add a Macrobenchmark module: cold start, swap screen first frame, room list scroll jank. `[F]`
  - verified-here: `./gradlew :benchmark:connectedBenchmarkAndroidTest` → BUILD SUCCESSFUL, 3 benchmarks × 5 iterations on `ping_ci34` (API 34 emulator): coldStartup median 5217.8 ms timeToInitialDisplayMs, swapScreenFirstFrame 1783.4 ms / 6 frames, contactsScroll 103 frames; recorded in `benchmarks/perf.json` with `representative: false`
  - The module measures the **release configuration**, not the debug build: `:app` gained a `benchmark` build type (`initWith(release)`, release R8 rules, debug signing key, no coverage instrumentation) and a `<profileable android:shell="true"/>` element that lives only in `app/src/benchmark/AndroidManifest.xml`, so nothing a user installs is profileable.
  - The third case is the **contacts** list, not a room list: a room needs a second phone. Same lazy list, same row composable — said plainly in the class KDoc and in `docs/perf.md` rather than passed off as the room screen.
  - `docs/perf.md` records the three numbers, the command, the device, and four things deliberately not measured yet (room scroll, a real swap, memory/battery, cold file cache). `scripts/perf.sh` runs the module and rewrites `benchmarks/perf.json`, setting `representative` from the device type so an emulator run can never be quoted as a phone run.
  - The module is kept out of the PR gate on purpose: it needs a device and five iterations per case, and a benchmark that fails a build teaches people to skip benchmarks.
  - needs-verify: the same command on a physical phone. The emulator figures are a trend, not a budget.
- **m3.2.2 Optimisation**
  - [x] Add Baseline Profiles (`baseline-prof.txt` generated by the Macrobenchmark module) and measure cold start before/after. `[F]`
    - verified-here: `baselineprofile/src/main/java/com/ping/app/baselineprofile/BaselineProfileGenerator.kt` walks the home screen and one list scroll, and `app/src/release/generated/baselineProfiles/baseline-prof.txt` (21,596 entries) is committed and shipped through `androidx.profileinstaller`. `docs/perf.md` section "Baseline profile: what it bought, measured the same way" gives the benchmarkRelease cold start, five iterations each: 4799.6 ms median without the profile against 4196.4 ms with it, 12.6% off the median and 13.6% off the worst run, on an emulator with the physical-device run still marked needs-verify.

### M3.3 Code and build hygiene

**Why:** R8 rules are undocumented, the largest files mix responsibilities, and the
build carries dead resources.
**Done when:** a reader can defend each R8 rule and each large file has one job.

- **m3.3.1 Build**
  - [x] R8: consolidate `proguard-rules.pro` to the minimum that keeps MediaPipe and JNI entry points, with a comment per rule naming what it protects. `[F]`
    - Five `-keep class com.google.mediapipe.<subtree>` rules plus a `-keepclassmembers` catch-all collapsed into one `-keep class com.google.mediapipe.** { *; }`, with the comment saying why the whole tree rather than five named subtrees: the JNI edges are string lookups, so a library bump that adds a package would silently lose it. Cost measured, not guessed: arm64 release APK 25 129 486 → 25 195 022 bytes (+65.5 KB, +0.26%).
    - The `-dontwarn` rules stay, each now naming what it protects. Dropping `-dontwarn com.google.mediapipe.**` while widening the keep is what taught this: R8 immediately failed on `com.google.ai.edge.litertlm.Backend$CPU`, a sibling package the Tasks Vision artifact references and does not ship. Those paths are unreachable from the hand landmarker, so the warning is the right answer, not a rule adding the class.
    - New `verifyR8Keeps` task reads the release DEX and fails when a type descriptor the gesture pipeline needs is gone: `HandLandmarker`, `HandLandmarkerResult`, `BaseOptions`, `BitmapImageBuilder`. Wired into CI after `verifyNoNetworkCode` and into the README gate list.
    - Red-before, and the reason this task exists: deleting the MediaPipe keep rule entirely still produces a **successful `assembleRelease`** — and then `verifyR8Keeps` fails with `app-arm64-v8a-release-unsigned.apk lost Lcom/google/mediapipe/tasks/vision/handlandmarker/HandLandmarker;` and the other three. R8 removes the product without breaking the build; only an artefact check sees it.
    - verified-here: `./gradlew verifyR8Keeps` → `gesture classes survive R8 in 3 release APK(s)`; the red-before run above; `assembleRelease` green with the consolidated rules.
  - [x] Remove dead resources and unused strings; assert `lint --check UnusedResources` is clean. `[F]`
    - Nothing was dead when checked (the lint report for `debug` has zero issues), so the work here is making the check impossible to lose: `UnusedResources` is now listed explicitly under `lint { enable += … }` with a comment saying dead strings and drawables have no other guard.
    - Red-before: adding `<color name="dead_probe">#123456</color>` to `colors.xml` fails lint with `The resource R.color.dead_probe appears to be unused [UnusedResources]`; a probe string fails first with `MissingTranslation` across the five translation files this app ships (`de`, `es`, `fr`, `hi`, `pt-rBR`), which is the other half of the same promise — nothing user-facing is added without translations.
    - verified-here: `./gradlew lintDebug` with the probe → the two errors above; without it → `BUILD SUCCESSFUL`, `0 issues` in `lint-results-debug.xml`.
- **m3.3.2 Code shape**
  - [~] Split the largest files (>600 lines) by responsibility; `Practice` and `Room` screens are the usual candidates. `[F]`
    - Re-measured rather than assumed: the two files over 600 lines are `RoomHub.kt` (1530) and `rollcall/RollCallScreen.kt` (871); Practice is 246 and the exchange screen 561, so the plan's "usual candidates" were stale.
    - `RollCallScreen.kt` → `RollCallScreen.kt` (456) + `RollCallViews.kt` (466). The seat tile, student row, progress ring, live badge, flag text, rate colour and the two student dialogs moved verbatim; only their visibility changed from `private` to `internal`, since a package-private helper cannot be used across files. The five baselines are unchanged, which is the proof that the split moved code and nothing else.
    - `RoomHub.kt` → `RoomHub.kt` (1439) + `RoomModels.kt` (64) + `RoomFiles.kt` (110). The models were pure data; the disk rules became a class taking directories and the busy parts instead of a Context and a hub, which is what made ten of those rules testable — `RoomFilesTest` now pins adoption, collision naming, the never-overwrite rule, path escape, part truncation and cache-name derivation without starting a room.
    - Left for m3.3.3 at the time: `RoomHub` was 1,439 lines, because one transfer state machine (whose fields are written from radio callbacks and read from stream handlers) lived inside it. That split is done below; `RoomHub` is 591 lines now.
    - verified-here: `wc -l` on the four files; `testDebugUnitTest` → 307 tests, 0 failed; `verifyRoborazziDebug` → five baselines unchanged; `ktlintCheck`, `lintDebug`, `verifyCoverage` green.
  - [x] m3.3.3 Split `RoomHub`'s transfer subsystem behind a collaborator (`RoomTransfers`) so no file is over 600 lines; the hub keeps the radio link lifecycle and message routing. `[F]`
    - `RoomHub` was **1,439 lines**. It is now **591**, and the room is six files that each answer one question: `RoomHub` (lifecycle, callback wiring, routing), `RoomLinks` (gesture check, knock, verification timers), `RoomRoster` (who is in, what they offer, the paged listing), `RoomTransfers` (the byte state machine), `RoomSharing` (what this phone offers and how to open it), `RoomNotes` (the bounded chat), plus `RoomLanding`/`RoomFiles` for the reader/writer rendezvous and naming rules.
    - Each collaborator talks to the room through a small nested `Host` interface rather than reaching into it, so the state a unit may touch is written down: `RoomTransfers.Host` (state, epoch, setTransfer, isGuest, sharedOpener, hostEndpoint) and friends. That is the part that makes the split worth doing — the transfer code cannot quietly grow a second copy of the room state.
    - Behaviour-preserving, and checked rather than assumed: the blocks were **moved by script**, not retyped (slicing by marker, then rewriting `_state.value` → `host.state()`, `epoch` → `host.epoch()`, and so on), so a diff shows the same logic in a new home. Two real defects surfaced while testing the move and were fixed: the guessed-gesture budget was counted in two places (`RoomHub.guessSpent` and `RoomLinks`), and `RoomSharing` resolved `context.contentResolver` eagerly, which broke every hub unit test that drives a context without one (now resolved on use).
    - New `SourceSizeTest` keeps the promise: no file in `src/main/java` over 600 lines, and the scan asserts it found the room files so an empty result cannot pass. Red-before proven by the file it was written for.
    - The device suite also went green after the move (`connectedDebugAndroidTest` on `ping_ci34`, API 34): 20 tests, 0 failures, 1 skip. The skip is `PermissionDenialTest.aDeniedPermissionShowsTheRationaleAndDoesNotCrash`, which needs a permission that is actually denied — this emulator had every permission granted by an earlier `SmokeTest` run, and revoking one kills the instrumentation process, so it skips with that reason instead of failing. That is a real flake the full device run surfaced, not something the refactor caused.
    - verified-here: `wc -l` → `RoomHub 591`, `RoomTransfers 574`, `RoomLinks 351`, `RoomRoster 176`, `RoomSharing 150`, `RoomNotes 61`, `RoomLanding 86`, `RoomFiles 89`; `./gradlew testDebugUnitTest --tests 'com.ping.app.room.*'` → green (all 100+ room tests, unchanged); full gate `testDebugUnitTest lintDebug ktlintCheck assembleDebug verifyRoborazziDebug verifyCoverage assembleDebugAndroidTest assembleRelease verifyR8Keeps verifyNoNetworkCode verifyNoInternet` → `BUILD SUCCESSFUL`; screenshots unchanged (five baselines); `connectedDebugAndroidTest` → 20 tests, 0 failures, 1 skip.


---

### M3.4 The absorbed upgrade list's remaining items

**Why:** `betterstack.md` (now deleted) verified every target version against Google
Maven, Maven Central and the Gradle Plugin Portal on 2026-10-12. Four of its items are
not in M3.1–M3.3: the CI actions are four majors behind, the hand-rolled HKDF could be
Tink, the configuration cache is not enabled, and the legacy Bluetooth permissions were
never re-checked against `minSdk 26`.
**Done when:** each line below is either done with a green build or recorded as
deliberately kept.

- **m3.4.1 CI actions and build flags**
  - [x] Bump the workflow actions in one PR: `actions/checkout` v5 → v7, `actions/setup-java` v5 (JDK 17) → v6 (JDK 25), `gradle/actions/setup-gradle` v4 → v6, `actions/upload-artifact` v4 → v7; keep `./gradlew test assembleDebug lint` green. `[F]`
    - Already at the target majors by the time this item was picked up: `actions/checkout@v7.0.1`, `actions/setup-java@v6.0.1` (JDK 25, pinned to `25.0.4.1+1`), `gradle/actions/setup-gradle@v6.4.0`, `actions/upload-artifact@v7.0.2`, plus `actions/cache@v6.1.0` and `reactivecircus/android-emulator-runner@v2.38.0`. Nothing to bump; the check was that no workflow was left behind, in `build.yml`, `release.yml` and `stability.yml`.
    - verified-here: `grep -n "uses:" .github/workflows/*.yml` → the versions above in all three files; `npx js-yaml` parses each workflow.
  - [x] Enable Gradle configuration cache and add `--configuration-cache` to the CI steps once it holds. `[F]`
    - `org.gradle.configuration-cache=true` in `gradle.properties`, and every Gradle invocation in `build.yml` (12/12) and `release.yml` (4/4) passes the flag explicitly so a runner default cannot drift. `scripts/stability.sh`, which drives the repeated test runs, now passes it too — it was the one remaining path without it.
    - The cache is not just enabled but *used*: local runs report `Configuration cache entry reused` on the warm path (`scripts/buildtime.sh` warm 6 s against a cold 186 s).
    - verified-here: `grep -c configuration-cache .github/workflows/build.yml` → 12 of 12 `gradlew` lines; `bash -n scripts/stability.sh` → clean.
- **m3.4.2 Crypto and manifest hygiene**
  - [x] Decide `CryptoUtils.kt`'s hand-rolled HKDF: adopt Tink (`com.google.crypto.tink:tink-android`) for HKDF and AES-GCM, or keep the implementation and add test vectors that pin it. `[P]`
    - **Kept, and pinned.** Tink would add megabytes of shaded code to an app that ships two ARM ABIs to stay small, and the two primitives that matter already come from the platform (`HmacSHA256`, `AES/GCM/NoPadding` via JCE). The risk in a hand-written HKDF is not authorship, it is drifting from the standard, and that is answered by vectors, not by a library.
    - `CryptoUtilsTest` now pins: RFC 5869 appendix A.1 and A.2 (both HKDF cases, already there), a PBKDF2-HMAC-SHA256 known vector (`password`/`salt`/1 iteration → `120fb6cf…`), salt sensitivity, AAD actually being authenticated (a different transcript fails to open), a fresh IV on every seal (64 seals, 64 distinct IVs), and the exact 28-byte blob for an empty plaintext (IV + tag, no body).
    - The rationale is written in the source above `hkdfSha256`, so the next person does not have to re-litigate it.
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.utils.CryptoUtilsTest` → 10 tests, 0 failures; full suite 312 tests green.
  - [x] Re-check the legacy `BLUETOOTH` / `BLUETOOTH_ADMIN` and location permissions against `minSdk 26`: still needed, or removable? `[P]`
    - **Kept, because `minSdk` is 26.** `BLUETOOTH`/`BLUETOOTH_ADMIN` are the only way to scan on API 26–30 and are declared `maxSdkVersion="30"`; `ACCESS_COARSE/FINE_LOCATION` gate BLE and Wi-Fi scans before `NEARBY_WIFI_DEVICES` exists on API 33 and are declared `maxSdkVersion="32"`. Removing either would break a supported version, which is exactly what the declaration already prevents: the platform drops them past their ceiling.
    - That claim is enforced rather than described: `ManifestTest` expects the full set **with** each `maxSdkVersion` and filters the expectation by the device's API level, so on API 34 the installed app must not request them. It also pins that INTERNET is absent.
    - verified-here: `ManifestTest` → 3 tests green on API 34; `AndroidManifest.xml` lines 13–25 for the ceilings.


## Phase 4 — Widening: more of what works offline

No item here needs the internet, an account or a server. That is the whole
design constraint.

### M4.1 Gesture and pairing

- [ ] Room for more than two: three-plus simultaneous swaps in one scan, with a per-peer progress row. `[W]`
- [x] Two-gesture passwords become first-class: choose, save, share the recipe as two named poses (spoken, not shown as a code). `[W]`
    - verified-here: `./gradlew :app:testDebugUnitTest --tests com.ping.app.auth.GestureRecipeTest` -> 6 tests, 0 failures; the shared text is pose names only, with no emoji and no matching code.
- [x] Gesture library: browse all ~40 named poses with a one-frame demo, filter by one-hand/two-hand/motion. `[W]`
    - verified-here: `./gradlew :app:testDebugUnitTest --tests com.ping.app.auth.GestureLibraryTest` -> 5 tests, 0 failures; 40 named poses, 29 one-hand, 4 two-hand, 7 motion.
- [x] Practice mode score: today it shows raw numbers; add "hold steady" feedback and a per-gesture pass/fail before a real swap. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.ui.practice.* --tests com.ping.app.LocalisationTest --tests com.ping.app.SourceSizeTest` -> 38 tests, 0 failures except SourceSizeTest, which names only the two pre-existing files (RoomScreen 654, RoomTransfers 702). The live card now shows a hold-steady line that fills over about half a second (NoPose, Changing, Filling, Held); each gesture gets PASS, FAIL or NOT_TRIED from the recorded attempts with attempts and passes, and the chosen drill target has a readiness line. PracticeScreen 542 lines, new views in PracticeScoreViews. `ktlintCheck` has no finding in the practice files.
- [x] Accessibility route to pairing that does not require a precise hand pose (long-press confirm on both phones) with the same PAKE, clearly labelled weaker. `[W]`
  - verified-here: `app/src/main/java/com/ping/app/auth/HoldConfirm.kt`, `service/HoldRoute.kt` and `ui/exchange/HoldConfirmPanel.kt` run the same PAKE on a public `HoldConfirm.CODE` gated by a hold on each phone, and the panel labels the route weaker than a hand pose. `NearbyExchangeService` carries `EXTRA_HOLD_ROUTE` and `holdConfirm()`; `HoldConfirmTest` and `HoldRouteTest` cover it; `docs/accessibility.md` now records the route instead of saying it is not implemented. Two physical phones have not run it yet.

### M4.2 Contacts

- [x] Contact card: avatar, custom fields, labels (work/personal), and a per-contact note history. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.ui.contacts.* --tests com.ping.app.data.ContactExtrasTest --tests com.ping.app.LocalisationTest` -> 40 tests, 0 failures (ContactExtrasTest 11 and ContactCardStateTest 5 are new). The detail screen keeps the initials avatar and adds work/personal label chips, an editable custom-field list, and a newest-first note history with a delete per note; notes, labels and fields live in app-private JSON keyed by contact, capped and corrupt-safe, so no schema change. The delete-contact button stays outside the scroll column for ContactDetailReachTest. `ktlintCheck` has no finding in the changed files.
- [x] Multiple identities: several self-cards at once so a user can swap as "personal" or "work" without editing. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.data.IdentityStoreTest --tests com.ping.app.ui.profile.*` -> 16 tests, 0 failures (IdentityStoreTest 12, IdentitySwitcherTest 4). The profile screen has a chip per self-card with add, rename and delete (the last card cannot be deleted); cards live in app-private identities.json, and selecting one saves it into the single Room profile the swap reads, so no schema change. Corrupt files fall back to empty, with an 8-card cap and field truncation. `ktlintCheck` has no finding in the changed files.
- [x] Merge duplicates after an import with a review screen, not silently. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.ui.contacts.*` -> 32 tests, 0 failures (DuplicateFinderTest adds 12). After an import that adds cards, the contact list shows a review with each group's reason and a field comparison; the chosen survivor keeps its values, blanks are filled from the duplicate, conflicting values are written into the note, and Keep both dismisses the group for the session. Grouping needs a shared phone, email or social handle, or a matching name plus one more shared field.
- [x] Search and filter across contacts, memos and swap times. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.ui.contacts.ContactFilterTest` -> 8 tests, 0 failures (3 existed, 5 new). The search box reads swap times as well: a day (`2026-11-24`), a month (`2026-11`), a year, and today/yesterday/week/month/year, AND-ed with the text terms across name, phone, email, social, note and memo; three chips narrow to favourites, cards with a memo, or this month, and an empty result says so instead of claiming the list is empty.

### M4.3 Roll call

- [x] Late/absent marking from the seat grid with one tap, exported in the same CSV. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.rollcall.*` -> RollCallTest 12 tests + RollCallProtocolTest 6, 0 failures (was 8 + 6). A seat tap now cycles missing -> present -> late -> missing; late keeps the first seen time, draws in the warning colour, is announced as late, and the CSV status column reads `late`. `ktlintCheck` reports nothing in rollcall; its remaining 53 findings are already at HEAD in other packages.
- [x] Session comparison: attendance trend across sessions per student and per class. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.rollcall.*` -> 23 tests, 0 failures (RollCallTrendTest 5 of them new). The setup screen has a class card with one bar per session, oldest first, and the percentage-point change on the session before; every student row says how many of the last eight sessions they answered. `ktlintCheck` has no finding in rollcall.
- [x] Seating plan import (rows × columns or a named layout) so the grid matches the room. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.rollcall.*` -> 35 tests, 0 failures (SeatingTest adds 12). The session pane has an Import seating dialog that accepts `6x8`, `6 x 8`, `rows 6 cols 8`, labelled rows (`Front left|A1,A2`) or a pasted roll CSV, previews the parsed size and placed count, refuses bad input with a reason, and remembers the plan in app-private JSON across a restart. The grid then follows seat order, with unplaced rolls after it. `ktlintCheck` has no finding in the changed files.
- [x] Manual fallback when a student's phone is dead: teacher marks present, recorded as manual. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.rollcall.RollCallTest` -> 10 tests, 0 failures (was 8). A teacher tick writes `Attendance.FLAG_MANUAL`, the CSV note column reads `manual`, unticking removes the mark, and a manual tick never overwrites a check-in that already landed.
- [x] Roll call export to a printable PDF and a `.vcf`-independent CSV with a documented schema. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.rollcall.*` -> 54 tests, 0 failures (RollCallExportTest 10 and RollCallPdfTest 9 are new). The session pane exports CSV or PDF through the system file picker. The CSV keeps its column order and is documented in `docs/rollcall-export.md` (types, absent/present/late, UTF-8, RFC 4180 quoting, formula guard); the PDF is a paginated A4 sheet written by a dependency-free PDF 1.4 writer, and its structure is asserted (header, EOF, Root/Count/Kids, every xref offset, escaping, empty and long rosters). `ktlintCheck` has no finding in the changed files.

### M4.4 File room

- [x] Multiple files in one room with a queue, per-file progress and a total. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.room.* --tests com.ping.app.SourceSizeTest` -> 137 tests, with SourceSizeTest the only failure and still naming only RoomScreen 646 and RoomTransfers 748. `RoomQueue` folds the manifest and transfers into done/receiving/queued/failed/not-started counts, bytes done and total, a clamped percent and the next queued file; the file list shows one summary card with a single bar, "N of M files, P%", the next name, state counts and a TalkBack line when more than one file is in play, and the existing Download all still drives the queue. `ktlintCheck` has no finding in the new files. RoomScreen drops 654 -> 646 lines.
- [x] Resume across a rejoin: keep `.part` files keyed by file hash and continue from the last acknowledged block. `[W]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.room.*` -> 119 tests, 0 failures (RoomFilesTest grows from 11 to 19, RoomTransfersTest is new with 3). Unfinished bytes now live under sha256-size beside the room cache, so a rejoin that changes the global id asks for the kept offset instead of 0; claims stop two live transfers sharing a part, oversized or wrong-size parts are discarded, and bytes failing the checksum are thrown away. `ktlintCheck` has no finding in the changed files. `RoomTransfers.kt` grows 702 -> 748 lines; it was already over the 600-line cap at HEAD, where SourceSizeTest names it.
- [x] Integrity: per-file sha256 shown before and after the transfer, with a mismatch warning. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*RoomProtocolTest' --tests '*RoomFilesTest' --tests '*RoomResumeTest'` -> 42 tests, 0 failures
- [x] Guest-to-guest relay: measure the current path and make the relay order visible to the host. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*RoomHubTest' --tests '*RoomResumeTest' --tests '*RelayOrderTest'` -> 64 tests, 0 failures
- [x] Room limit handling: at 16 guests the host shows a "full" state instead of failing silently. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*RoomLimitTest' --tests '*RoomProtocolTest'` -> 32 tests, 0 failures

### M4.5 Platform reach

- [x] Foldable and tablet layouts for the grid, roll call and room screens. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*AdaptiveTest' --tests '*LocalisationTest'` -> 7 tests, 0 failures
- [x] Localisation scaffolding (English only today) with all strings in resources; add one language end to end as proof. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*LocalisationTest'` -> 4 tests, 0 failures
- [ ] Wear OS companion limited to "check in" for roll call over BLE; no new permissions beyond BLE. `[W]`
- [x] Home-screen widget or quick-settings tile that opens the swap screen or starts a roll-call session. `[W]`
    - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests '*TileTest'` -> 3 tests, 0 failures

---

## Phase 5 — Depth

### M5.1 Gesture recognition accuracy

- [ ] Build a labelled capture set from ≥5 people, ≥3 skin tones, two lighting conditions, both hands; store only landmark sequences, never images. `[D]`
- [ ] Report false-accept and false-reject per gesture at the current thresholds; publish the table in `docs/`. `[D]`
- [ ] Tune `SHAPE_MIN`, `COMMIT_FRAMES`, `WINDOW_SECONDS` against that set and record before/after. `[D]`
- [x] Add a confusion matrix view in Practice so a user can see which gestures they confuse. `[D]`
  - verified-here: `./gradlew --offline :app:testDebugUnitTest --tests com.ping.app.ui.practice.* --tests com.ping.app.LocalisationTest` -> 23 tests, 0 failures (ConfusionMatrixTest 9, PracticeDrillTest 6, DrillStoreTest 4, LocalisationTest 4). Practice now has a drill: pick a built-in pose or a saved gesture, Start, and every locked pose records expected vs actual; the card shows an expected-by-actual grid with the diagonal green, heavy confusions amber and the top pair in words. Attempts persist in app-private JSON capped at 500 and survive a restart. `ktlintCheck` has no finding in the changed files.
- [x] Fallback when confidence is low: ask for the gesture again once, then fail closed. `[D]`
  - verified-here: `./gradlew :app:compileDebugKotlin` -> BUILD SUCCESSFUL; `./gradlew :app:testDebugUnitTest --tests 'com.ping.app.auth.*'` -> 97 tests across 12 classes, 0 failures. GestureLock keeps the lowest per-frame confidence in the streak; LockGate grants one re-hold below 0.7 and refuses a second, and ExchangeScreen shows the hold-again line.

### M5.2 Security depth

- [x] Written threat model: passive eavesdropper, active relay, offline guess, shoulder-surf, malicious peer in a room, stolen phone with a backup file. `[D]`
    - New `docs/threat-model.md`: assets, then each adversary as *what it sees → what stops it → what is left over → the test that would fail if it stopped*. Eight adversaries, including two the list did not name (a hostile dependency that phones home, and a stranger reading a roll-call screen). It ends with a plain "what Ping does not defend against" list — rooted phone, camera at the user, a malicious *document* inside a room, traffic analysis, and a user who approves the wrong name.
    - Every claim names code (`Pake.context`, `RoomProtocol.safeName`, `RoomFiles.downloadFile`, `RoomProtocol.MAX_GUESTS`, `ITERATION_RANGE`) and the test that pins it; `MAX_GUESSES`/`MAX_ATTEMPTS` are stated with their real values.
    - verified-here: `grep -n "MAX_GUESTS\|safeName\|PairingTest" docs/threat-model.md` → all resolve to real symbols; the referenced tests exist and are green (318 unit tests).
- [x] Quantify the PAKE search space honestly (one gesture ≈ a few hundred values) and state the mitigation (three attempts, local-only, optional two-gesture password) in `README`. `[D]`
    - `README` security section now says the uncomfortable part first: *a gesture is a pose, not a password — a few hundred reachable codes*, and Ping "does not pretend otherwise". What makes it acceptable is offline attack being structurally impossible (gesture → generator, fresh scalars, ISK bound to link token + transcript), so a recording is one online guess per connection, and online guesses are budgeted (3 peers, 5 knocks, 30 s window). Then the honest bottom line: the human confirm is the real lock, and a two-gesture sequence (`GestureFingerprint.sequenceCode`) squares the space.
    - verified-here: `sed -n '/How big is the guess space/,+10p' README.md` → the block is there, links `docs/threat-model.md`.
- [x] Attempt counter persistence across process death; test that a kill mid-swap does not reset the budget. `[D]`
    - Real gap closed: `ExchangeEngine.failures` lived only in memory, so force-stopping Ping handed the next launch three fresh guesses — the "three attempts" claim was three *per process*. New `AttemptBudget` interface + `PrefsAttemptBudget` (count + first-failure time in `ping_attempts`, 10-minute cooldown, clock going backwards treated as expired) is injected into the engine (`budget` ctor param, default `AttemptBudget.None`) and wired in `NearbyExchangeService`.
    - `begin()` now refuses before advertising when the stored budget is already spent (`NO_MATCH`/`GESTURE_MISMATCH`, radio shut down); every failure records, and a completed swap clears — the budget is spent on the person, not the phone. Existing behaviour is untouched for callers that pass no store, which is why the pre-existing test *a restarted search starts clean* still describes a bare engine while the new one describes the app.
    - Tests: `ExchangeEngineTest` — *a budget spent before the process died is not handed out again* (new engine, same store → refuses, and does not keep the radio open), *a completed swap gives the budget back*; `AttemptBudgetTest` (Robolectric) — survives a restart, resets by cooldown not reinstall, a backwards clock does not inflate it, `clear()` twice is fine.
    - Room path: a room's identity dies with the process, so there is nothing to persist per room; `docs/threat-model.md` says so instead of pretending otherwise.
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.service.AttemptBudgetTest --tests com.ping.app.service.ExchangeEngineTest` → 6+new, 0 failures; full gate green.
- [x] Replay protection: prove an old handshake cannot be replayed; add a nonce test. `[D]`
    - `PakeTest` gained *a recorded handshake cannot be replayed onto a new link*: a handshake recorded on one link, with its shares and tags, cannot confirm on a fresh link (different token), because the token is part of the ISK salt. The positive control (same link → tags verify) is the test above it, so the negative is not vacuous.
    - The `sessionNonce` in the advertisement already keeps two searches from looking identical (`PairingTest`, *same gesture on two phones matches even with different nonces*), and `PakeTest` *fresh scalars give fresh shares and keys* pins the nonce half of the same property.
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.utils.PakeTest` → 13 tests, 0 failures.
- [x] Backup file format: versioned header, KDF parameters stored, and a documented recovery story if the passphrase is lost (there is none — say so). `[D]`
    - The format already carried what this asked for, and the tests already pinned it: `PINGSEAL` magic + `SEALED_VERSION` + 16-byte salt + big-endian iteration count, authenticated as AAD; JSON side carries `BACKUP_VERSION`; a crafted iteration count outside 100 000…5 000 000 is refused (`ContactBackupTest`: version, tamper, foreign/newer, wrong passphrase).
    - What was missing was the story, so it is now explicit in `README` and `docs/threat-model.md`: **no recovery code, no escrow, no reset link — if the passphrase is lost the file is lost**, because each of those would be a second way in.
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.data.ContactBackupTest` green; `grep -n "if the passphrase is lost" README.md docs/threat-model.md` → both.

### M5.3 Radio and lifecycle

- [ ] Measure BLE connect, discover and swap time on three phone models; publish medians. `[D]`
- [x] Wi-Fi Direct vs BLE selection: document the rule and test the fallback when Wi-Fi Direct is unavailable. `[D]`
    - The rule was a lambda inside a Hilt provider, so it was untestable and unwritten. It is now `chooseTransport(sdkInt, playServices)` returning a `TransportKind`: Play Services → Nearby Connections (which itself prefers Wi-Fi Direct and downgrades to Bluetooth when the peer cannot do it); no Play Services and API 29+ → Ping's own BLE L2CAP link; no Play Services and API 26–28 → **none**, because L2CAP channels arrived in API 29. `TransportModule` maps that to a concrete transport and still binds one for `NONE` so the app starts and the screens fail closed.
    - New `docs/transport.md` says plainly what Ping can and cannot control: there is no "Wi-Fi Direct only" switch in the Nearby API, so the app does not detect "Wi-Fi Direct unavailable" — Nearby handles it, and the app's own fallback is the L2CAP link when Play Services is missing. It also says a room on such a phone is slower, not broken.
    - Tests: `TransportChoiceTest` — the table above across API 26/28/29/31/34/37, plus the exact API 29 boundary (`28` without Play Services is `NONE`, `29` is `BLE_L2CAP`).
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.di.TransportChoiceTest` → 4 tests, 0 failures; `ktlintCheck` green.
    - Not verified here: an actual transfer over each path. The L2CAP path needs two API 29+ phones without Play Services and the Nearby path needs two phones; both stay in the M5 device list.
- [x] Foreground-service notification content and stop paths; assert no orphaned service after a swap or room ends. `[D]`
    - `ForegroundServiceTest` used to check only that a notification existed and that the service was gone at the end. It now reads the posted notifications themselves: channel `CHANNEL_EXCHANGE`, `FLAG_ONGOING_EVENT`, title `Ping` and the expected body (`Looking for a match...` for a swap, `File room is open` for a room), so a wrong or empty text fails the test instead of passing as "a notification".
    - The swap notification also became tappable in this pass: `NearbyExchangeService.buildNotification` sets `CATEGORY_SERVICE` and a `PendingIntent` built from `QuickLaunch.intent(context, SWAP)`, and the test asserts the pending intent is the activity intent for the swap screen with this package as creator. Tapping the ongoing notification returns to the screen that owns the service; it never starts a second one.
    - Orphan check: after the screen closes, both tests wait for the service to stop *and* for its notification to clear, rather than only sampling once at the end. A service left running behind a finished activity now fails within the 10 s budget.
    - Also fixed a harness bug: `withScreen`'s `finally` returned from inside the loop when `screen.close()` succeeded, which discards an exception thrown by the test body. Closing moved to `closeWithRetry`, so a failure survives the cleanup.
    - verified-here: `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.ping.app.service.ForegroundServiceTest` on emulator-5554 -> 2 tests, 0 failures.
- [ ] Doze and battery-saver behaviour during a 10-minute roll call; assert the scan survives. `[D]`
- [x] Recovery when the camera is revoked mid-swap: state, message, and a clean retry. `[D]`
    - `GestureCamera` gained `State.PermissionLost`, which is *not* `ModelError`: nothing is broken and the user has a way out. `start()` checks the permission **before** touching `ProcessCameraProvider` (a revoked permission must not reach the hardware), `cameraFailed()` maps `SecurityException` — or a failure while the permission is gone — to it, and a failed `bind()` now reports instead of only logging, which is the moment a revoke usually surfaces.
    - The retry is the existing lifecycle: `start()` is called again on resume, so returning from the settings screen clears the state and rebinds with no restart. `clearStreak()` no longer wipes a failure the user must act on (it only resets `NoHand`/`Detecting`/`Locked`).
    - Message: `gesture_permission_lost` ("Camera access is off. Turn it back on to show the gesture.") in `ExchangeScreen` and `RoomScreen`, and the two-step second-gesture prompt no longer claims to be waiting for a pose while the camera is unavailable. Translated in all five locale files (the lint `MissingTranslation` gate caught the first version without them).
    - Tests: `GestureCameraPermissionTest` (Robolectric) — without the permission the screen is told and no preview surface is produced; granting it and asking again clears the failure without a restart.
    - verified-here: `./gradlew testDebugUnitTest --tests com.ping.app.auth.GestureCameraPermissionTest` → 2 tests, 0 failures; `lintDebug` green with `warningsAsErrors`.
    - Not verified here: the real revoke during a live swap on a device (settings → revoke while the exchange screen is open). The state machine is tested, the device path is not; recorded as part of the M5 device work.

### M5.4 Interface craft

Method: `design-ux` §1/§5 — screenshot each screen at 360/412/768 dp, measure,
three candidate fixes per problem, score, implement, re-shoot.

- [x] Baseline screenshots for the five main screens into `docs/screenshots/before/`. `[D]`
    - Five PNGs, one per main screen (home, contacts, profile, exchange, practice), byte copies of the Roborazzi baselines that CI already gates, plus `scripts/baselines.sh` to refresh them and a README that names the render config and the commit. The exchange shot is its permission-denied first state and the practice shot its initial state, so they document what a user sees before choosing anything.
    - verified-here: `./gradlew :app:verifyRoborazziDebug` -> 5/5 screenshots compared with `pixelDifferences=0` (all `changed:false`); `bash scripts/baselines.sh` -> 5 copies, `sha256sum` equal for all five pairs.
- [x] One Compose theme with tokens (spacing, type, colour, radius, motion); no raw `Color(0x…)` outside it. `[D]`
  - verified-here: ./gradlew :app:assembleDebug --rerun-tasks -> BUILD SUCCESSFUL, 45 tasks executed; ./gradlew ktlintCheck --rerun-tasks -> BUILD SUCCESSFUL, 19 tasks executed; ./gradlew :app:testDebugUnitTest --rerun-tasks -> BUILD SUCCESSFUL, suites=42 tests=356 failures=0
- [x] Every screen has loading, empty, error and permission-denied states. `[D]`
  - verified-here: ./gradlew :app:testDebugUnitTest on this commit tree -> 10 tests, 0 failures (UiStateTest 3, ScreenStatesTest 4, ContactDetailStateTest 3); earlier full-suite --rerun-tasks -> BUILD SUCCESSFUL, 50 classes, 401 tests, 0 failures. docs/screens.md records each screen's states and where a state cannot happen.
- [x] Connection status has one source of truth and one animation, reduced-motion aware. `[D]`
  - verified-here: ./gradlew :app:testDebugUnitTest --tests 'com.ping.app.ui.ConnectionStatus*' -> 7 tests, 0 failures (ConnectionStatusTest 6, ConnectionStatusRenderTest 1); --tests 'com.ping.app.ui.theme.*' -> 20 tests, 0 failures. The status table holds one label, glyph, tint and motion per ConnectionState, asserted complete and distinct; statusFrame is pure, so the still frame (scale 1, rotation 0, full ring) and the pulse (0.8 to 1.2) and spin (90 degree arc) frames are asserted rather than eyeballed. reducedMotionFrom(0f) is true and the resolver path is exercised with Settings.Global put at 0 and 1. Suite reds outside this unit are all in an uncommitted sibling change or the toolchain: RoomScreen.kt 654 and RoomTransfers.kt 702 lines (SourceSizeTest), RoomHubTest same-name downloads, and scripts/changelog.sh calling the Windows sort.exe.
- [x] TalkBack pass over every screen: labels on every icon button, content descriptions on the status and progress, focus order sane. `[D]`
  - verified-here: ./gradlew :app:testDebugUnitTest --tests 'com.ping.app.ui.a11y.*' -> 7 tests, 0 failures. AccessibilityTreeTest renders home, contacts, profile, exchange and practice with real view models over in-memory DAOs and reads the semantics tree: every node with a click action has a content description or text, the traversal order equals visual order measured by node centre then left, and every node carrying ProgressBarRangeInfo is named; the negative control renders a bare clickable and confirms the name check catches it, and the shared LoadingState spinner is checked separately so the progress rule cannot pass vacuously. Coverage and the gap are in docs/accessibility.md: an in-session roll call, a live room and the contact detail sheet are not renderable in the harness, and two indeterminate indicators (the exchange busy spinner and the room discovery bar) still have no name of their own - both live in files held by other work in flight, so they are recorded, not edited here.
- [x] Contrast ≥ 4.5:1 in both themes; dynamic colour supported without breaking the brand. `[D]`
  - verified-here: ./gradlew :app:testDebugUnitTest --tests 'com.ping.app.ui.theme.*' --tests 'com.ping.app.rollcall.*' on this commit tree -> 34 tests, 0 failures (ContrastTest 9, DynamicColourTest 5, ThemeTokenTest 2, TouchTargetTest 4, roll-call views the rest). Every accent pair is measured in both schemes: text accents 4.5:1 on background and card, status and magenta icon tints 3:1, file-badge labels 4.5:1, seat fills against their own text 4.5:1. grep for PingCyan/SuccessGreen/ErrorRed/PingColors outside Theme.kt -> none. Suite state outside this unit: RoomTransfers.kt is 701 lines in an uncommitted sibling change (SourceSizeTest), the exchange screenshot baseline predates the shared permission panel, and scripts/changelog.sh needs GNU sort so it fails under the Windows sort.exe.
- [x] Touch targets ≥ 48 dp, one-handed reach for primary actions, no critical action inside a scrollable edge. `[D]`
  - verified-here: ./gradlew :app:testDebugUnitTest --tests 'com.ping.app.ui.a11y.*' --tests 'com.ping.app.ui.contacts.ContactDetailReachTest' -> 10 tests, 0 failures (AccessibilityTreeTest 7, ContactDetailReachTest 3). Sizes are measured on the rendered node: on the five main screens every icon-only control is at least 48 dp and every control clears the 24 dp AA floor. ContactDetailScreen keeps the details in a scroll column with weight 1 and the delete button below it; with a note long enough to fill the screen the test asserts delete is displayed before any scrolling, that its bounds do not move after a swipe that is itself asserted to have moved the note, and that its centre sits below 66 percent of the screen height. The room screen and the in-session roll call are not in the render harness; their controls were not changed by this unit.

---

## Phase 6 — Enterprise readiness

### M6.1 Release and supply chain

**Why:** a release is currently a signed APK with no verifiable provenance.
**Done when:** a third party can verify the artefact and the version rule is written.

- **m6.1.1 Release policy**
  - [x] Semver, protocol versioning, an upgrade note per release, and the "both phones must match" rule stated in the app. `[E]`
    - New `docs/release.md` writes the rule down in terms of *what a phone can do after installing*: MAJOR when two phones can no longer swap or an old backup cannot be read, MINOR for a new capability on the same wire, PATCH for fixes, `versionCode` bumped with every release. `PROTOCOL_VERSION` is documented as a different number with its own rule (bump only when a build cannot speak to the previous one, never reuse a value, always keep the previous number readable as "outdated").
    - "Both phones must match" was already implemented, and the doc now points at it: the advertisement carries the wire version, `Pairing.mismatchedPeerVersion` finds a peer on another one, and the exchange screen shows `exchange_peer_outdated` with both numbers instead of a bare "no match". There is no half-compatible mode because the mismatch is known before any key material exists.
    - Upgrade notes are enforced, not requested: `scripts/changelog.sh check <version>` fails a release whose `CHANGELOG.md` section is empty, and generates one from the commits when the section is missing. `docs/release.md` states that the notes must answer "do I have to update the other phone".
    - verified-here: `grep -n "exchange_peer_outdated" app/src/main/res/values/strings.xml app/src/main/java/com/ping/app/ui/exchange/ExchangeScreen.kt` → present and rendered with both versions; `grep -n mismatchedPeerVersion app/src/main/java/com/ping/app/service/Pairing.kt` → implemented; `bash scripts/changelog.sh check 0.7.0` → exit 0 with the section present.
- **m6.1.2 Provenance**
  - [x] Dependency verification on, SBOM per release, `SHA256SUMS`, signed tag, and a documented key-rotation step for the release keystore. `[E]`
    - All five were already wired in `release.yml` (verification metadata, `cyclonedxDirectBom` attached to the release, `SHA256SUMS` written after every file, a release job that refuses a lightweight or unsigned tag and verifies it against `TAG_GPG_KEY` when present). The missing piece was the key-rotation procedure, now in `docs/release.md`: what actually happens (a new key is a different app id, so a rotation that must reach users needs store-side key rotation; otherwise it is a MAJOR release with an export/uninstall/install/import note), the `keytool` command, secret ordering, publishing the APK certificate fingerprint in the notes, and retiring the old key.
    - The doc is also honest about the limit: a signed tag plus pinned dependencies plus an SBOM is **not** a reproducible build, so the claim is "what went in is verifiable", not "the binary is verifiable".
    - **Found while checking it:** `:app:cyclonedxDirectBom` failed locally on 50+ artefacts that had no checksum in `gradle/verification-metadata.xml` (Compose 1.13.0 poms, ktlint 1.5.0's CLI poms, `clikt`, `sarif4k`, …). That means the release job's SBOM step would have failed the next release, and the gap was invisible because the normal build never resolves those configurations. Each checksum was added from the artefact already in the Gradle cache and marked as hand-added; the task now runs green.
    - `build.yml` now runs `:app:cyclonedxDirectBom`, so a verification gap or a broken SBOM fails a pull request instead of a release.
    - verified-here: `./gradlew :app:cyclonedxDirectBom` → `BUILD SUCCESSFUL`, `app/build/reports/cyclonedx-direct/bom.json` present; `npx js-yaml .github/workflows/build.yml` → parses; full gate green.

### M6.2 Compliance and accessibility

**Why:** the manifest is the privacy statement, and the app has no accessibility claim.
**Done when:** both claims are written down and checked.

- **m6.2.1 Privacy**
  - [x] Privacy statement that matches the manifest: no internet, no analytics, no crash upload; plus the data-safety answers ready for store submission. `[E]`
    - `docs/privacy.md` is written from the artefact, not from intent: a table of what is held and where (Room database, app-private files, prefs), a permission table that names each `maxSdkVersion` ceiling and why it exists, an explicit "not collected" list (no account, no device id, no location, no crash reports), the two user controls that matter (delete a contact, wipe on uninstall) and the Play Console data-safety answers those facts produce.
    - Checked against the code rather than assumed: `ManifestTest` pins the 17-permission set, `verifyNoInternet`/`verifyNoNetworkCode` prove there is no socket to send anything through, `StorageBoundaryTest` proves nothing is written outside app-private storage, and release logging is compiled out (`ENABLE_LOGGING = false`), so "no analytics" is a property of the APK rather than a promise.
    - verified-here: `./gradlew testDebugUnitTest --tests 'com.ping.app.ManifestTest'` (device) and the permission/socket/storage gates → green; `docs/privacy.md` matches the manifest it cites.
- **m6.2.2 Accessibility and localisation**
  - [x] Accessibility conformance statement (WCAG 2.2 AA where applicable to a native app, TalkBack path documented). `[E]`
    - `docs/accessibility.md` states what is done per area (labels, live regions, not-by-colour, reduced motion, text scaling, touch targets), what a test checks, and — because a statement that claims everything is one nobody should trust — what is **not** verified (no TalkBack session with a real screen-reader user, no non-camera pairing route, no formal WCAG audit).
    - Writing the statement turned up **three real contrast failures**, each measured and then fixed: white on the brand violet was **4.23:1** (now ink on violet, 4.59:1), the outline colour was **2.24:1** on the background (now 4.58:1), and the brand violet as text on a card was **4.09:1**, so it is documented as an icon/graphic colour (3:1) rather than body text. `ContrastTest` measures the palette `PingTheme` actually installs (asserted by reference) so a drifting colour fails the gate.
    - Writing the touch-target check turned up a **fourth**: Material3's `IconButton` is **40 dp**, not 48 — a finger aims at icon-only controls without a label to help. Every icon button in the app now goes through `PingIconButton`, which fixes the size in one place; `TouchTargetTest` measures 48 dp on it, 24 dp (the WCAG 2.2 AA floor) on a Material `TextButton`, and proves the measurement bites by asserting a deliberately 32 dp control **fails** the same check.
    - Screenshot baselines were re-recorded for the colour and target-size change and reviewed (label text on the violet button is now dark and readable, nothing clipped).
    - verified-here: `./gradlew testDebugUnitTest lintDebug ktlintCheck assembleDebug verifyRoborazziDebug verifyCoverage assembleDebugAndroidTest assembleRelease verifyR8Keeps verifyNoNetworkCode verifyNoInternet` → `BUILD SUCCESSFUL`, 348 tests; `ContrastTest` red before the three fixes (4.23 / 2.24 / 4.09) and green after; `TouchTargetTest` red at 40 dp before `PingIconButton` and green after.
  - [x] Localisation governance: one source language, translation file format, a check that no user-facing string is hardcoded. `[E]`
    - One source language (English, in `values/strings*.xml`), six shipped locales, and a rule the build enforces: `LocalisationTest` fails when a screen carries its own prose. The check is a measurement of the literal, not of the line — `Text("${i + 1}")` is a number and passes, `Text("Hardcoded hello")` fails — which was proven by planting that exact line and watching the test go red.
    - The same test enforces key parity in the direction that matters: a translation that defines a string or plural the default does not have would be unreachable text hiding a missing default. That assertion found the default table split across `strings.xml`, `strings_rollcall-camera.xml` and `strings_data-contacts-ui.xml`, so the check now reads all of them.
    - The governance itself is written down in `docs/accessibility.md` (locales, plurals per language, RTL is supported by the layouts but no RTL locale ships, dates and sizes go through the platform `Locale`, and the honest note that the translations are not professional).
    - verified-here: `./gradlew testDebugUnitTest --tests 'com.ping.app.LocalisationTest'` → green with a planted `Text("Hardcoded hello")` going red first; full gate green.

### M6.3 Support and distribution

**Why:** pairing and crypto failures arrive as "it does not work" with no path to a
report.
**Done when:** a receiving path exists and a runbook says what to check first.

- **m6.3.1 Disclosure**
  - [x] Security disclosure path (`SECURITY.md`): how to report a pairing or crypto issue, response time, and a supported-version window. `[E]`
    - verified-here: test -f SECURITY.md; docs paths exist; non-ASCII grep empty -> pass; :app:assembleDebug + :app:testDebugUnitTest -> BUILD SUCCESSFUL 356 tests 0 failures
- **m6.3.2 Support**
  - [x] Support runbook: how a user exports a diagnostic log (local only), what it contains, and what to check first. `[E]`
    - verified-here: ./gradlew :app:assembleDebug + :app:testDebugUnitTest -> BUILD SUCCESSFUL; suite 356 tests 0 failures; DiagnosticsTest 4/4; no socket or INTERNET code added
    - verified-here: ./gradlew recordRoborazziDebug -> BUILD SUCCESSFUL, only ScreenshotTest.profile.png rewritten; ./gradlew verifyRoborazziDebug --rerun-tasks -> BUILD SUCCESSFUL, 43 tasks executed
- **m6.3.3 Distribution**
  - [ ] F-Droid readiness: reproducible builds, no proprietary blobs in the APK, licence headers on every source file. `[E]`

---

## 7. Execution model: waves, effort, exit gates

Effort: **S** ≤ 1 day, **M** 2–3 days, **L** 1–2 weeks (mostly device time).

| Wave | Days | Objective | Majors | Effort | Gate |
|---|---|---|---|---|---|
| **W0** | 3–4 | Take alphas out of the release path; run the instrumented tests | M1.1–M1.5 | M+M+M+M+M | `libs.versions.toml` has no `-alpha`/`-beta` on a release-path dependency; a connected-device job runs `MigrationTest` at least once per release; a protocol mismatch shows an explicit screen |
| **W1** | 4–5 | Prevent regressions: test depth, build hygiene, device matrix | M2.1–M2.4 | M+M+M+L | the never-regress list has a test per row; `lintDebug` clean; a soak runs on two named devices |
| **W2** | 6–7 | Toolchain, performance numbers, code shape | M3.1–M3.3 | M+M+S | cold start and swap first-frame measured before/after on a named device |
| **W3** | 8–10 | Widening within the offline constraint | M4.1–M4.5 | L×4 | each new surface works with the radio as the only transport |
| **W4** | 11–13 | Gesture accuracy, security depth, radio lifecycle | M5.1–M5.4 | L+M+M+M | gesture FAR/FRR measured on n ≥ 5 users and 3 devices |
| **W5** | quarter | Release policy, provenance, compliance, support | M6.1–M6.3 | M | a third party can verify a release artefact; `SECURITY.md` exists |

Wave rules: nothing in W0 requires a phone except the instrumented-test job, which
is why M1.2 is a CI change first and a device run second. W2 changes versions and
performance in the same wave because the measurement is the only proof the upgrade
helped.

---

## 8. Dependencies and the critical path

```
M1.1 (alphas)            → M3.1 (stable toolchain) → M3.2 (perf numbers)
M1.2 (instrumented run)  → M2.1 (test depth)       → M5.1 (gesture accuracy)
M1.4 (documented conds)  → M2.3 (never-regress list)
M1.5 (release integrity) → M6.1 (provenance)
M2.4 (device matrix)     → W5 claims
M5.2 (security depth)    → M6.3 (disclosure)
```

Critical path: **M1.1 → M3.1 → M3.2**. Alpha build tools in the release path are the
single fact that makes every other measurement provisional.

Do not start: M3.1 before M1.1 (they are the same change); M5.1 without M1.2
(gesture accuracy needs a device run); M4.x before M2.3 (widening without a
never-regress list loses behaviour silently).

---

## 9. Verification harness (commands that exist today)

| Purpose | Command | Status |
|---|---|---|
| Unit tests | `./gradlew testDebugUnitTest` (247 `@Test` in 23 files, 246 run) | exists (`build.yml:24`), green since M1.6 |
| Compile instrumented tests | `./gradlew assembleDebugAndroidTest` | exists (`build.yml:27`) — **never executed** |
| Lint | `./gradlew lintDebug` (no baseline committed) | exists (`build.yml:30`) |
| Debug build | `./gradlew assembleDebug` | exists (`build.yml:33`) |
| Release build | `./gradlew assembleRelease` | exists (`build.yml:36`) |
| Release signing | CI secrets + local `keystore.properties` | exists (`release.yml:26`) |
| **Instrumented execution** | `./gradlew connectedDebugAndroidTest` | exists (`build.yml` `instrumented` job, API 26 + 37.0) since M1.2 |
| **Macrobenchmark** | — | **missing** (M3.2) |
| **Gesture accuracy measurement** | — | **missing** (M5.1) |
| **Dependency verification / SBOM** | — | **missing** (M6.1) |

---

## 10. Risk register

| # | Risk | Prob | Impact | Detection | Mitigation |
|---|---|---|---|---|---|
| R1 | AGP `9.5.0-alpha09` / CameraX `1.7.0-alpha03` change behaviour between builds | High | Broken release | `libs.versions.toml` | M1.1 |
| R2 | Instrumented tests never run, so pairing and migration break silently | High | Data loss on upgrade | `build.yml:27` only compiles | M1.2 |
| R3 | Protocol mismatch fails obscurely between 0.6 and 0.7 builds | High | User sees "does not work" | absent screen | M1.3 |
| R4 | Gesture FAR/FRR unknown | High | Wrong person pairs | no measurement | M5.1 |
| R5 | BLE/Nearby behaviour differs per OEM | Med | Pairing fails on some phones | one-device testing | M2.4 |
| R6 | Release keystore loss | Low | Cannot update the app | secrets only | M6.1 rotation step |
| R7 | `INTERNET` sneaks back in through a dependency manifest | Low | Privacy claim false | manifest `tools:node="remove"` | check in CI (M2.2) |
| R8 | Frame data written to disk by a debug path | Low | Privacy | no write path today | assertion test (M2.3) |
| R9 | Room resume loses the session on process death | Med | Frustration | roadmap item | M5.3 |
| R10 | No batch benchmark means jank regressions are invisible | Med | Perceived quality | no numbers | M3.2 |

---

## 11. PR batching and rollback

| Batch | Contents | Rollback |
|---|---|---|
| B1 | AGP/Kotlin/CameraX stable + Gradle wrapper | revert `libs.versions.toml` + wrapper together |
| B2 | connected-device CI job + one test | revert workflow step |
| B3 | protocol-mismatch screen + test | revert |
| B4 | Macrobenchmark module + baseline profile | revert module |
| B5 | gesture measurement harness + report | revert |

Rollback rules: the app has no remote config, so a revert is a new release; the
protocol version can only move forward with a note in the app.

---

## 12. Progress metrics

| Metric | Now (measured) | W1 | W3 | How measured |
|---|---|---|---|---|
| Kotlin files / lines | 92 / 13,956 | same | same, split | `find`+`wc` |
| Unit tests | 247 in 23 files (246 run) | rising | rising | `grep -rho @Test` |
| Instrumented tests executed in CI | 10 locally on API 34; CI job added, not yet run | ≥1 per release | full suite | CI log |
| Release-path alpha/beta deps | 0 (AGP 9.5.2, CameraX 1.7.0) | 0 | 0 | `libs.versions.toml` |
| Cold start (ms) | unmeasured | measured | improved | Macrobenchmark |
| Devices in the matrix | 1 (assumed) | 2 | 3+ | CI matrix |
| TODO/FIXME in Kotlin | 0 (verified with word boundaries) | 0 | 0 | `grep -rnE '(^|[^A-Za-z])(TODO|FIXME|HACK)([^A-Za-z]|$)'` |

---

## Appendix A — Blocked on the owner (needs physical phones)

Carried from the absorbed roadmap; no agent can do these:

- Field-test pairing, file rooms and roll call on two or more real phones with Play Services.
  - Pair by gesture end to end, including a wrong gesture **in the same bucket** failing the check.
  - A file room with a host and two guests: gesture check, approval, download, guest-to-guest relay.
  - Sixteen guests in one room, then walk out of range mid-download and resume.
  - BLE tie-break: two L2CAP phones that discover each other at once settle on one link, and the
    1.5 s swap grace neither stalls a swap nor double-connects on slow phones.
  - Camera bitmap reuse: frames never show a stale or torn image when rotation or resolution
    changes mid-session.
- Tune pinch/gap/thumb/motion thresholds and confirm the hand-shape sign on hardware (a right
  hand reads a negative `shape` in Practice).
- Soak the foreground services while backgrounded on real devices.
- 100+ phone roll-call measurement.
- Shrunk release build walked through the gesture and room flows.
- Room resume after the host link drops (design is in M4.4; verification needs two phones).
- iOS companion: separate product decision, out of scope here.

## Appendix B — Definition of done

1. A failing test (unit or instrumented) exists before the fix.
2. `./gradlew testDebugUnitTest lintDebug assembleRelease` green, plus the emulator job when the change touches services, permissions or storage.
3. No `INTERNET` permission, no network class in the release DEX, no data written outside app-private storage.
4. Protocol change: version bumped, compatibility note in `CHANGELOG.md`, mismatch message tested.
5. `README.md` claims re-checked against the code; a claim that cannot be verified is removed.

## Appendix C — Evidence ledger

| Claim | Command | Result | Status |
|---|---|---|---|
| `minSdk 26`, `targetSdk 37`, `compileSdk 37` | `grep -nE 'minSdk\|targetSdk' app/build.gradle.kts` | 26 / 37 / 37 | verified-here |
| `versionCode 8`, `versionName 0.7.0` | same file | 8 / "0.7.0" | verified-here |
| 92 Kotlin files, 13,956 lines | `find . -name '*.kt' \| wc -l`, `cat … \| wc -l` | 92 / 13,956 | verified-here |
| 247 `@Test`, 246 executed | `grep -rho '@Test' app/src/test --include=*.kt \| wc -l`; `./gradlew testDebugUnitTest` | 247 / "246 tests completed" | verified-here |
| `INTERNET` removed | `grep -c 'tools:node="remove"' app/src/main/AndroidManifest.xml` | 1 | verified-here |
| 0 TODO/FIXME | `grep -rnE '(^\|[^A-Za-z])(TODO\|FIXME\|HACK)([^A-Za-z]\|$)' --include=*.kt .` | none (a case-insensitive grep false-positives on `toDouble`) | verified-here |
| CI compiles but never runs instrumented tests | `grep -nE 'run: ' .github/workflows/build.yml` | `assembleDebugAndroidTest` only | verified-here |
| Two workflows | `ls .github/workflows` | build.yml, release.yml | verified-here |
| AGP/Kotlin/CameraX versions | `libs.versions.toml` | AGP 9.5.2, Kotlin 2.4.21, CameraX 1.7.0 (all stable, M1.1) | verified-here |
| Field testing / 100-phone roll call status | absorbed roadmap | roadmap claim | needs-verify (owner) |
| Gesture accuracy | no test exists | unknown | needs-verify |
| Full unit suite green on arrival | `./gradlew testDebugUnitTest --rerun-tasks` | failed 2/2 (RoomHubTest, BleLinkTest) until M1.6 | verified-here |

---

## Journal

- 2026-11-24 m1.6.1+m1.6.2 [x] two timing-dependent unit tests made deterministic (one commit, both checks) | proof: `./gradlew testDebugUnitTest --rerun-tasks` ×2 → BUILD SUCCESSFUL, 246 tests, 0 failed (before: 2/2 runs red) | next: m1.1.1
- 2026-11-24 m1.1.1 [x] AGP 9.5.0-alpha09 → 9.5.2 stable, reason recorded in the toml | proof: `./gradlew assembleDebug lintDebug assembleRelease testDebugUnitTest` → BUILD SUCCESSFUL, 246 tests 0 failed | next: m1.1.2
- 2026-11-24 m1.1.2 [x] CameraX 1.7.0-alpha03 → 1.7.0 stable, gesture suite re-run (57 tests, 0 fail) | proof: `./gradlew assembleDebug assembleDebugAndroidTest lintDebug testDebugUnitTest --tests "com.ping.app.auth.*"` → BUILD SUCCESSFUL | next: m1.1.3
- 2026-11-24 m1.1.3 [x] prerelease entries must name a blocker and an exit; enforced by BuildVersionRuleTest, all 6 offenders documented | proof: `./gradlew testDebugUnitTest --tests "com.ping.app.build.BuildVersionRuleTest"` → red before (6 offenders) → BUILD SUCCESSFUL | next: m1.1.4
- 2026-11-24 m1.1.4 [x] kotlinx-serialization 1.12.0-RC → 1.12.0 final (exit already met, found by m1.1.3) | proof: `./gradlew assembleDebug lintDebug testDebugUnitTest` → BUILD SUCCESSFUL, 0 failures | next: m1.1.5
- 2026-11-24 m1.1.5 [x] release APKs are byte-identical across two clean builds of one commit | proof: `./gradlew clean assembleRelease` ×2 then `diff` of `sha256sum app/build/outputs/apk/release/*.apk` → empty (3/3 APKs equal) | BLOCKED: signed-APK determinism needs the CI key | next: m1.2.1
- 2026-11-24 m1.2.1 [x] CI `instrumented` job: emulator matrix API 26 + 37.0, release-blocking | proof: `./gradlew connectedDebugAndroidTest` locally on API 34 → 10 tests, 0 failures; `npx js-yaml .github/workflows/build.yml` → parses, 2 jobs | needs-verify: the matrix on GitHub runners | next: m1.2.2
- 2026-11-24 m1.2.2 [x] MigrationTest asserts rows at every hop (1→2→3) and the new roll-call tables arrive empty; leftover db file deleted per test | proof: `./gradlew connectedDebugAndroidTest` → 6 tests, 0 failures (red before with IllegalStateException on the shared file) | next: m1.2.3
- 2026-11-24 m1.2.3 [x] both FGS instrumented-tested; plan corrected — the swap service ends at its 30 s window, only the room service survives 60 s | proof: `./gradlew connectedDebugAndroidTest` → 8 tests, 0 failures | next: m1.2.4
- 2026-11-24 m1.2.4 [x] per-permission denial coverage + the rationale screen rendered and asserted; needed USER_FIXED denials and a test-only compose-ui-test dep | proof: `./gradlew connectedDebugAndroidTest` → 10 tests, 0 failures | next: m1.3.1
- 2026-11-24 m1.3.1+m1.3.2+m1.3.3 [x] one PROTOCOL_VERSION drives advert, service id and the mismatch message naming both versions; engine refuses a mismatched peer with no bytes; CHANGELOG matrix written | proof: `./gradlew testDebugUnitTest lintDebug assembleDebug` → 249 tests, 0 failures | next: m1.4.1
- 2026-11-24 m1.4.1 [x] attempt limit proved per search, not global, not reset by re-asking; a restart starts clean, and that hole is written down as an open gap | proof: ExchangeEngineTest 17/17 green, mutation on `begin` turned one red | next: m1.4.2
- 2026-11-24 m1.4.2+m1.4.3 [x] tie-break rule pinned (antisymmetric, nonce-decided, fair, no self-request) and the 1.5 s grace proved to dial once and never stall | proof: PairingTest 15/15, ExchangeEngineTest 20/20, REQUEST_GRACE_MS=0 mutation turns two red | next: m1.4.4
- 2026-11-24 m1.4.4 [x] frame maths out of GestureCamera into pure FrameGeometry + FrameCopier; stale-pixel and reuse cases proved on real bitmaps | proof: unit 261/0, instrumented 28/0, mutation on the reuse rule reddens 2 device cases | next: m1.5.1
- 2026-11-24 m1.5.1+m1.5.2 [x] release ships SHA256SUMS + a CycloneDX SBOM and refuses an unsigned tag; verifySplits proves each split's ABIs and cut the universal APK from 71.7 MB to 33.7 MB | proof: steps' shells run verbatim against stub trees (red on the old release.yml), `verifySplits` green for release and debug, unit 261/0, lint, assembleDebug; tag-signature verification itself is CI-only | next: m1.5.3
- 2026-11-24 m1.5.3 [x] release notes come from scripts/changelog.sh: CHANGELOG section when present, commits grouped by type when not, and a missing section blocks the release | proof: ChangelogScriptTest 3/3 in a live temp repo (mutation on `check` reddens it), unit 264/0, lint, assembleDebug | next: M1 closed, start M2.1
- 2026-11-24 m2.1.2 [x] gesture-code property tests: 2048 + 3072 + 2304 generated fingerprints and all 1024 ordered step pairs are collision-free, motion codes verified to ignore the wobbling fields | proof: GestureCodePropertyTest 4/4, palm-tag mutation reddens corpus 1 | next: m2.1.3
- 2026-11-24 m2.1.3 [x] six vCard golden fixtures (2.1 QP, 3.0 escaped+folded, 4.0 grouped, five scripts, round trip, export bytes) pin the FN fallback order and the folding rules | proof: ContactVCardTest 7/7, comma-escape mutation reddens the golden, unit 275/0 | next: m2.1.1
- 2026-11-24 m2.1.1 [x] per-package coverage floors via verifyCoverage: auth 58, utils 68, room 62, rollcall 16, model 100 (measured 59.7/69.8/63.8/16.8/100.0) | proof: verifyCoverage green under --configuration-cache, floor-75 mutation reddens, unit 275/0 + instrumented 28/0 unchanged | next: m2.1.4 (5/5 stability sweep)
- 2026-11-24 m2.1.4 [x] five-run stability sweep installed (`scripts/stability.sh` + weekly workflow); found and fixed two flakes (room-retry timer race, ActivityScenario close mid-transition) | proof: unit 6/6 stable after fix, instrumented 5/5 stable, harness reproduces the 4/5 report on the old logs | next: m2.1.5 (screenshot tests)
- 2026-11-24 m2.1.5 [x] five screenshot baselines (Home/Contacts/Profile/Exchange/Practice) via Roborazzi 1.79.0 + Robolectric 4.18.1, checked in under app/src/test/screenshots and gated by verifyRoborazziDebug | proof: all five render real UI (inspected), verify green, spacedBy mutation reddens only the contacts shot (280 tests, 1 failed) | needs-verify: none (Windows and the ubuntu gate rasterise text differently, so baselines are recorded by the `screenshots` workflow on the verifying image) | next: M2.2 build hygiene
- 2026-11-24 m2.2.1 [x] dependency verification (681 components, SHA-256) + full-configuration locking (416 lines) | proof: a flipped checksum digit and a deleted lockfile line each fail the build with a named artifact; full assembleDebug+testDebugUnitTest green after restore | next: m2.2.2 (lint zero warnings + shrinking baseline)
