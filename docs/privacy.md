# Privacy statement

Ping is an offline app. It has no account, no server, and no way to send anything anywhere: the
`INTERNET` permission is removed from the merged manifest and three separate build checks fail if it
or a networking stack ever appears in a shipped APK (`verifyNoInternet`, `verifyNoNetworkCode`,
`ManifestTest`). There is no analytics SDK, no crash reporter, no advertising identifier and no
remote config in the dependency set.

## What Ping stores, and where

| Data | Where | Why | Leaves the phone? |
|---|---|---|---|
| Your own card (name, phone, email, social handle, note) | app-private database (`profile` table) | it is what a swap offers | only to a phone you swap with, and only the fields you tick |
| Contacts you received | app-private database (`contacts` table) | the point of the app | never |
| Roll-call sessions and attendance | app-private database | the teacher's record | only as a CSV file you export yourself |
| Room files you send | app-private cache, then the receiving phone's `Downloads/Ping` | the file you chose | only to the approved guests |
| Room files you receive | `Downloads/Ping` in app-private external storage | so you can open them | never |
| Gesture fingerprints | memory only, during a swap | to name the pose on screen | never; the advertisement carries a 4-bit bucket, not the code |
| Camera frames | memory only | on-device hand landmarks | never; the frames are not saved, uploaded or logged |
| Backup files | wherever you save them | export and restore | only if you share the file |

Nothing above is written anywhere else. There is no log file that contains a card, a contact, a
gesture code or a file name: logging is compiled on in debug builds only (`Timber` to logcat,
`ENABLE_LOGGING = false` in release), and Ping never writes a log to disk.

## Permissions, and what each one is for

`ManifestTest` asserts that the installed app asks for exactly this set and nothing else:

| Permission | Purpose | Ceiling |
|---|---|---|
| `CAMERA` | see the hand pose; frames are processed on device and discarded | — |
| `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` | find and connect to the other phone (API 31+) | — |
| `NEARBY_WIFI_DEVICES` | Wi-Fi Direct for room transfers (API 33+) | — |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | the only way to scan for BLE/Wi-Fi peers before API 33 | `maxSdkVersion=32` |
| `BLUETOOTH`, `BLUETOOTH_ADMIN` | the only Bluetooth API before API 31 | `maxSdkVersion=30` |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE`, `CHANGE_WIFI_STATE` | read and set up the Wi-Fi Direct group Nearby Connections uses | — |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS` | keep a swap or a room alive with a visible notification | — |
| `VIBRATE` | haptic feedback when the pose locks | — |

No `INTERNET`. No `READ_CONTACTS`/`WRITE_CONTACTS`: Ping never reads or writes the system address
book — its contacts are its own table, and a `.vcf` export is a file you share.

## What is not collected

- No device identifiers, no advertising ID, no install ID.
- No usage events, no screen views, no timing telemetry.
- No crash reports: a crash stays on the phone, in the system's own log.
- No location is derived or stored: the location permissions above are the pre-API-33 requirement
  for a Bluetooth/Wi-Fi scan, and `usesPermissionFlags="neverForLocation"` is set on the modern ones.

## Your control

- Delete a contact, or the whole address book, inside the app; uninstalling removes the database.
- A backup is written only when you ask for it, and is sealed with your passphrase unless you
  deliberately choose a plain file.
- Declining the camera or Bluetooth permission leaves Ping usable for reading your own card and
  contacts; only swapping needs the radio and the camera.
- Revoking a permission at any time stops the feature that needs it; the app says which one and why
  rather than failing silently.

## Store data-safety answers (Play Console)

These are the answers this build supports, in the console's own vocabulary:

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No.** Nothing is transmitted off the device. Data users create (contacts, roll-call records) is stored locally only. |
| Is all of the user data collected by your app encrypted in transit? | Not applicable — no data leaves the device. (Peer-to-peer swaps are sealed with AES-256-GCM regardless.) |
| Do you provide a way for users to request that their data be deleted? | Yes — delete inside the app, or uninstall. |
| Data types accessed | Contacts-like data the user enters *inside Ping* (not the system address book), photos/files the user chooses to share, camera (on-device only). |
| Data types collected | None. |
| Data types shared | None. |

The one thing to state carefully in a listing: Ping asks for the location permission on older
Android versions. The answer is "used for Bluetooth scanning only, never stored" — which the
manifest enforces with `maxSdkVersion=32` and `neverForLocation` on the modern permissions.

## Keeping this true

The three claims that matter are machine-checked, not just written here:

- `verifyNoInternet` — no packaged APK asks for `INTERNET` (byte search of the binary manifest).
- `verifyNoNetworkCode` — no HTTP client or socket in the release DEX, and no `java.net`/`okhttp`
  use in `src/main/java`.
- `ManifestTest` — the installed app requests exactly the 17 permissions above, with the same
  ceilings.
