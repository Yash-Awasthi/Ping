# Release policy

Three things have to be true for a Ping release to be a release: the version number says what
changed, two phones that install it can still swap, and the artefact can be checked by someone who
does not trust the build machine. This file is the rule for all three.

## Version numbers (semver)

`versionName` in `app/build.gradle.kts` is `MAJOR.MINOR.PATCH`, and `versionCode` is a plain counter
that only ever goes up. The rules, in terms of what a user can do after installing:

| Bump | When | Examples from this repo |
|---|---|---|
| **MAJOR** | Two phones on the old and new version can no longer swap at all, or a backup made by the old version cannot be read by the new one. | a `PROTOCOL_VERSION` bump that drops the previous handshake |
| **MINOR** | New capability, same wire: the room, roll call, practice mode. Two phones on either version still swap. | room file sharing |
| **PATCH** | Fixes only, no new capability. | the late-hang-up fix in the room |

A bump is decided by the *effect on two phones*, not by how large the diff feels. `versionCode` is
bumped with every release, including a re-cut of the same `versionName`, because Android installs by
that number.

## Protocol versioning

`Pairing.PROTOCOL_VERSION` is the wire version: the advertisement prefix, the handshake framing and
the Nearby service id. It is not the app version and does not follow it. The rule for bumping it:

- Bump when a build **cannot** speak to the previous one. A build that simply ignores a new optional
  message does not bump.
- When it bumps, add the old number to `Pairing.LEGACY_VERSION` handling so an older phone is
  *named* as outdated rather than silently ignored — `Pairing.mismatchedPeerVersion` and the
  `exchange_peer_outdated` message exist for exactly this.
- Never reuse a number. A build that once advertised `2:` means `2:` for ever.

**Both phones must run the same `PROTOCOL_VERSION`.** This is stated in the app rather than only in
this file: when a phone in range advertises another version, the exchange screen shows which
versions are involved (`exchange_peer_outdated`, e.g. "that phone runs Ping protocol 2, this one 3 —
update one of them"). The same number is in the advertisement, so a mismatch is detected before any
key material is derived; there is no half-compatible mode.

## Upgrade notes per release

Every release carries notes. `scripts/changelog.sh check <version>` fails the release when the
`CHANGELOG.md` section for that version is empty, and when the section is missing the same script
generates one from the commits since the previous tag, grouped by type so nothing is dropped.
Notes must answer two questions: *what changed for me* and *do I have to update the other phone*.
The second one is not optional — a MAJOR or protocol bump that is not in the notes is a support
ticket waiting to happen.

## Provenance

A third party who downloads `Ping-0.8.0-arm64-v8a-release.apk` should be able to check that it came
from this source tree and this release tag.

| What | Where | How it is verified |
|---|---|---|
| Dependency set | `gradle/verification-metadata.xml` | Gradle refuses an artefact whose SHA-256 is not listed; `./gradlew --write-verification-metadata sha256` is the only way to add one, and the diff is reviewed |
| SBOM | `Ping-<version>-sbom.json` on the release page (`cyclonedxDirectBom`) | the release job fails if the file is missing or empty |
| Checksums | `SHA256SUMS` on the release page | written **after** every APK and the SBOM are in `dist/`, so it covers all of them; `sha256sum -c SHA256SUMS` |
| Signed tag | the release tag | `release.yml` refuses a lightweight tag and refuses an unsigned one, and verifies against `TAG_GPG_KEY` when that secret exists |
| Built from the tag | the checkout | `fetch-depth: 0`; the release job only ever runs on `v*` tags |

What this does **not** prove: that the APK on the page was built from that tag by an honest machine.
Reproducible builds are the only real answer to that, and Ping does not have them yet — the honest
statement is "the tag is signed, the dependencies are pinned, the SBOM says what went in", not "the
binary is verifiable".

## Rolling the release signing key

The release keystore is a long-lived secret (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD`). Android identifies an app by its signing key, so rotating it is not a normal
operation: a build signed by a new key is a **different app** and cannot update an installed one.

When a rotation is genuinely needed (key compromised, or an alias about to expire):

1. **Decide the path.** A rotation that must reach existing users requires Play App Signing or a
   key-rotation API from the store; a self-distributed app cannot rotate silently. If neither is
   available, the rotation is a new application id, and that is a MAJOR release with a migration
   note: export contacts, uninstall, install, import.
2. **Create the new key** the same way the current one was made, with a different alias:
   `keytool -genkeypair -v -keystore release.jks -alias ping-release-<year> -keyalg RSA -keysize 4096 -validity 10000`.
3. **Store it** as new repository secrets and keep the old ones until the first release signed with
   the new key has shipped. Update `keystore.properties` generation in `release.yml` only if the
   alias name changed.
4. **Publish the fingerprint** in the release notes:
   `apksigner verify --print-certs Ping-<version>-arm64-v8a-release.apk | grep SHA-256`. Users who
   sideload can then tell a real update from a repackaged APK.
5. **Retire the old key** — delete the old secrets, and say in the notes which version was the last
   one signed with it.

Nothing in the app itself depends on the key, so this never touches `PROTOCOL_VERSION`: two phones
signed by different keys still swap, as long as the protocol matches.

## Checklist for a release

1. `versionName`/`versionCode` bumped; `PROTOCOL_VERSION` bumped only if the wire changed.
2. `CHANGELOG.md` has a section for the version with the "do I need to update the other phone" line.
3. Full gate green: `./gradlew testDebugUnitTest lintDebug ktlintCheck assembleDebug verifyRoborazziDebug verifyCoverage assembleDebugAndroidTest assembleRelease verifySplits verifyNoInternet verifyNoNetworkCode verifyR8Keeps`.
4. `git tag -s v<version> -m "Ping <version>"` and push the tag.
5. The release job publishes the APKs, the SBOM, `SHA256SUMS` and the notes — check that all four
   are attached, and that `sha256sum -c SHA256SUMS` passes on a fresh download.
