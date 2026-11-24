# Support and diagnostics

Ping can write a small text file describing the build it is running. On the profile screen the
action is labelled **Export diagnostics**. It builds the file, then hands it to the Android share
sheet so you can send it wherever you want.

## What the export contains

One `key=value` line per fact, in this order:

| Key | Meaning |
| --- | --- |
| `version_name` | The app version, for example `1.4.0` |
| `version_code` | The numeric build code |
| `protocol_version` | The wire version used for a swap |
| `sdk_level` | The Android API level of the phone |
| `device_model` | The phone model string, for example `Pixel 7` |
| `build_type` | `debug` or `release` |
| `contacts` | How many contacts are stored, a count only |
| `rooms_saved` | Always `unavailable (not persisted in this build)` |
| `rollcall_sessions` | Always `unavailable (not persisted in this build)` |
| `foreground_service` | `running` or `stopped` |
| `last_swap` | Always `none recorded on this build` |

`contacts` is a number, never a list. Rooms and roll-call sessions live only in memory in this
build, so nothing about them is stored on disk and the file says so instead of showing a number
that would be zero every time. There is no last-swap record persisted in this build either, so
`last_swap` says that plainly.

Every value is reduced to printable ASCII before it is written: anything outside that range,
including line breaks, becomes `?`, so a malformed value cannot add lines to the file.

## What it never contains

- No contact names, phone numbers, emails, social handles, notes or memos.
- No pairing codes, tokens, keys or other secrets.
- No Bluetooth MAC addresses or other hardware addresses.
- No file paths.
- No account or device identifier beyond the device model and the Android API level.

## Where it is written

The file is `export/diagnostics.txt` inside the app's private cache directory. Only Ping can read
that directory. The system may clear the cache when storage runs low, and uninstalling the app
removes it. Ping has no INTERNET permission and no socket code, so the file is never uploaded by
the app.

## How it leaves the device

Only when you pick a target in the Android share sheet. The app itself sends nothing; the share
sheet belongs to the system and the target app is your choice.

## Where `foreground_service` comes from

The value is read from `ActivityManager.getRunningServices`, filtered to this app's package and to
`NearbyExchangeService`. From Android 8 the system only reports the calling app's own services,
which is exactly the question being asked. When the Ping process is not alive the answer is
`stopped`.

## What to check first

Try these in order before reporting a swap that will not work:

1. Both phones show the same `version_name` and `protocol_version` in the export. The exchange
   screen shows the peer's protocol number when the two differ, which means the builds cannot
   talk to each other.
2. Bluetooth and camera permissions are granted on both phones.
3. The foreground service is running, which shows as a notification.
4. Battery optimisation is not restricting Ping on either phone.
5. There is free storage for the incoming swap and for the export itself.
6. Reproduce the problem with exact steps and attach the diagnostics file from both phones.

## How to report

Security issues go through [SECURITY.md](../SECURITY.md); the repository may not have that file in
a given change, in which case ask the maintainer for the disclosure path before posting details in
public. Everything else: see [privacy.md](privacy.md) for what Ping stores and open a normal issue
with your steps and the diagnostics file attached.
