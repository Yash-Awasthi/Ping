# How Ping chooses a radio

Two phones have to find each other without a server, and Android gives two answers: Google Nearby
Connections (BLE discovery, then Wi-Fi Direct for the bytes) and Ping's own BLE L2CAP link. The
choice is made once, at startup, from two facts — the API level and whether Play Services is usable
(`TransportModule.chooseTransport`), and it is tested as a table rather than on a phone.

| Play Services | API | Transport | What it means in practice |
|---|---|---|---|
| usable | any | Nearby Connections | BLE finds the peer; Wi-Fi Direct carries the bytes when both phones support it; Nearby falls back to Bluetooth on its own when it does not. |
| missing | 29+ | BLE L2CAP | Slower, but ours end to end: an ephemeral P-256 handshake and AES-256-GCM frames over a Bluetooth socket. Works on a phone with no Google account. |
| missing | 26–28 | none | L2CAP channels arrived in API 29, so there is nothing to fall back to. The screens say the phone cannot swap; the app does not pretend. |

## Why Wi-Fi Direct is not selected by hand

Nearby Connections picks the medium per connection: it prefers Wi-Fi Direct (or its hotspot
"star" fallback) and downgrades to Bluetooth when the other phone cannot do it. Ping cannot see or
improve on that decision — the API does not expose a "use Wi-Fi Direct only" switch — so the honest
rule is the one above: if Nearby is available, let it choose; if it is not, use the link we control.

The visible consequences are worth knowing:

- A Wi-Fi Direct link is much faster for a room transfer, so a room on a phone without Play
  Services is slower, not broken.
- "Wi-Fi Direct unavailable" is not a case Ping detects. It is a case Nearby handles, and the
  evidence that it does is a successful transfer between two phones where one of them has Wi-Fi
  off — the link comes up over Bluetooth.
- The L2CAP fallback ships the same protocol frames (`RoomProtocol`, `Pairing`, `Pake`), so a room
  and a swap behave identically on both transports.

## What a user sees when there is no transport

`TransportKind.NONE` (API 26–28 without Play Services) still binds a transport object so the app
starts, but no endpoint will ever appear: the exchange screen times out with the same
"No match" message it shows when nobody in range shares the gesture. Put plainly, that phone is
outside the supported matrix for swapping — `docs/supported-devices.md` says so in the table rather
than leaving it to be discovered.

## Where this is enforced

- `app/src/main/java/com/ping/app/di/TransportModule.kt` — `chooseTransport`, the rule.
- `app/src/test/java/com/ping/app/di/TransportChoiceTest.kt` — the table above, including the API 29
  boundary.
- `docs/supported-devices.md` — which of these levels has actually been run.
