# Security Policy

Ping swaps contacts and files between two nearby phones and removes `INTERNET` from the
manifest on purpose. Pairing, transport and the local storage boundary are therefore the parts
where a bug becomes a security bug. This file says which builds receive fixes, how to report a
problem, and what to expect back.

## Supported versions

| Version | Support |
|---|---|
| 0.7.x (current) | Receives fixes, including security fixes. |
| 0.6.x (previous minor) | Receives security fixes. |
| Older than 0.6.x | Not supported. Update to the current release. |

The current release build is `versionCode = 8`, `versionName = "0.7.0"`, set in
`app/build.gradle.kts`.

Older builds have to be updated for a reason that is not only policy. `docs/release.md` defines
the version rules, and one of them is hard: **both phones must run the same `PROTOCOL_VERSION`**.
That number is currently 2 and is defined in `Pairing.kt`
(`app/src/main/java/com/ping/app/service/Pairing.kt`). A phone on an older build advertises a
version the current build does not speak, so the exchange is refused before any key material is
derived. Stale builds are not just unsupported, they cannot complete a swap with a current one.
See [docs/release.md](docs/release.md) for the full rule.

## How to report a vulnerability

Only non-sensitive bugs belong in public issues. If a bug does not expose keys, gestures or
contact data, open a normal issue with the bug template
(`.github/ISSUE_TEMPLATE/bug_report.md`) on the public repository.

If the problem involves pairing, the PAKE exchange, gesture authentication or anything that
could weaken key derivation, do not open a public issue. The intended private channel is GitHub
Security Advisories on this repository. Be aware of the dependency: that path only works if the
maintainer has enabled private vulnerability reporting for the repository, which is a repository
setting rather than a file in the tree. If the advisory form is not available, say only that you
have a security report in a public issue and wait for the maintainer to open a private channel.
Never put keys, gestures or contact data into a public issue, even in a request to be contacted.

## What to include

A useful report has:

- `versionName` and `versionCode` of the build you tested.
- `PROTOCOL_VERSION` of both phones, if two devices were involved.
- Android version and API level of each phone.
- Phone model of each phone.
- Steps to reproduce, in order.
- Whether the gesture was accepted or rejected, and what the screen showed.

## What never to include

Do not post, in any issue or advisory:

- Gesture recordings, photos or descriptions precise enough to replay a gesture.
- Contact data, names, phone numbers or anything copied out of the contacts list.
- Pairing keys, tokens or any other secret material.

## Response commitments

Ping has a single maintainer, and support is best effort. Given that:

- Acknowledgement of a report within 7 days.
- Triage, meaning a severity call and a first answer, within 14 days.
- Fix or mitigation aimed at by severity: critical and high severity issues, where keys could be
  recovered or data exposed without user action, are worked ahead of everything else with a
  mitigation target of 30 days from triage. Medium and low severity issues are aimed at the next
  release.
- There is no bug bounty and no payment for reports.

If a report cannot be handled in that window, you will be told rather than left waiting.

## Scope

In scope:

- The PAKE exchange and gesture authentication.
- The BLE transport.
- Pairing, including version negotiation.
- The storage boundary, meaning what is written to disk and what leaves it.

Out of scope:

- A stolen device where the attacker has the unlocked phone.
- A rooted device or one with an unlocked bootloader.
- Third-party ROMs and modified system images.

## Further reading

- [docs/threat-model.md](docs/threat-model.md): what Ping does and does not defend against.
- [docs/release.md](docs/release.md): version and `PROTOCOL_VERSION` rules.
- [docs/privacy.md](docs/privacy.md): what is stored and what never leaves the phone.
