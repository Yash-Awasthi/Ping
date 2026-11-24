# Ping threat model

What Ping protects, from whom, and what is left over. Every claim here names the code that
implements it and the test that would fail if it stopped being true; a claim without both is
marked as a residual risk instead.

Ping is an offline app. Nothing it does leaves the two phones: no account, no server, no
analytics, and the `INTERNET` permission is actively removed from the merged manifest
(`app/src/main/AndroidManifest.xml`, `tools:node="remove"`) and checked on the packaged APKs
(`verifyNoInternet`) and on the installed app (`ManifestTest`).

## Assets

| Asset | Where it lives | Worst outcome if it leaks |
|---|---|---|
| The gesture code | In memory only, plus a 4-bit bucket in the advertisement | A stranger can pair with the phone without seeing the gesture |
| The contact card | Sealed in transit, then the Room database | A name, phone number and memo are readable by someone else |
| The contact database | App-private storage (`/data/data/com.ping.app…/databases`) | The whole address book |
| A backup file | Wherever the user puts it, optionally sealed | Same, plus memos, if the passphrase is weak |
| Room file contents | App-private cache, then the user's chosen export | The document itself |

## Adversaries

### 1. Passive eavesdropper on the radio

*Sees:* BLE advertisements, the Nearby Connections handshake, and possibly payload bytes.

*Protection:* the advertisement carries the display name and a **4-bit bucket** of the gesture
code (`Pairing.token()`), not the code. Everything else that matters is sealed: the card is
AES-256-GCM under a key that exists only after the PAKE finishes, and the key itself never
travels. In the L2CAP fallback every frame is sealed under per-direction keys with counter
nonces.

*Residual:* the advertisement tells an observer that a Ping device is nearby, its display name,
and roughly which of sixteen gesture buckets it is waiting for. That is a "is someone
swapping here" signal, not content. There is no rotating identifier.

*Tests:* `PakeTest` (a recorded handshake does not confirm on another link),
`PairingTest` (the token is a bucket, not the code), `Room*Test` (frames are sealed).

### 2. Active relay / man in the middle

*Tries:* sit between two phones, forward the PAKE messages, learn the key.

*Protection:* each leg of a relay has a **different link token**, and the token is part of the
HKDF salt (`Pake.context(...)`, mixed into the ISK). Both sides also bind the two sorted
advertisements, so re-labelling a leg fails. The confirmation tags are HMACs over both shares,
in both orders, and a reflected tag is rejected.

*Residual:* a relay can make two phones *fail* (a denial of service) at the cost of burning one
guess on each side. It cannot make them succeed with different peers.

*Tests:* `PakeTest` — *a relay with a different link token on each leg fails confirmation*, *a
relay that swaps in other advertisements fails confirmation*, *a reflected tag is rejected*,
*a recorded handshake cannot be replayed onto a new link*.

### 3. Offline guessing from a recording

*Tries:* record a handshake, then test candidate gestures against it at home, at GPU speed.

*Protection:* this is the reason for a PAKE rather than "hash the gesture and use it as a key".
Nothing on the wire is a function of the gesture alone: the gesture picks the curve generator,
both sides add fresh scalars, and the ISK depends on the transcript. A recording is therefore
worth **one online guess per connection**, not an unlimited offline search. There is no server
to attack, so the whole attack surface is the phone in front of you.

*Residual, stated honestly:* the reachable gesture space is small. The fingerprint has a 5-bit
finger mask, a 3-state palm, an optional motion and a hand side, and only a few hundred of those
combinations are things a human hand actually does (`GestureNames` names about forty). An
attacker who can watch the phone and guess repeatedly is limited by the attempt budget, not by
the size of the space: `ExchangeEngine.MAX_ATTEMPTS = 3` per swap window, `RoomHub.MAX_GUESSES =
5` per guest connection, and the window itself closes after 30 s
(`ExchangeEngine.WINDOW_SECONDS`). Both counters are seeded from `AttemptBudget`, which persists
across process death, so force-stopping Ping does not hand out fresh guesses. Three guesses out of
a few hundred poses is roughly a 1 in
100 chance per attempt *if* the attacker can also see the phone — which is why the gesture is
not the only lock: **the human confirms the peer's name on screen before any card is written.**

*Tests:* `PakeTest` (one guess per connection is structural), `ExchangeEngineTest` (the attempt
budget drops the peer and stops searching), `RoomHubTest` (a guest gets five guesses).

### 4. Shoulder surfer

*Tries:* watch the pose and copy it.

*Protection:* the pose is held for a moment, not typed, so there is nothing to read off a
keyboard; the partner name shown on both screens before the confirm step is the check that the
person you are looking at is the person you are swapping with. Two-gesture sequences
(`GestureFingerprint.sequenceCode`) raise the space when the user wants it.

*Residual:* a recorded video of the pose is enough. Ping cannot detect a copy.

### 5. Malicious peer in a room

*Tries:* join a room, then read or write more than it should.

*Protection:* the host approves every guest by name before a manifest is sent
(`RoomHub` pending → decide). Paths from the wire are reduced to a file name and re-joined under
the app's own download directory (`RoomProtocol.safeName`/`safePath` and `RoomFiles.downloadFile`), so `../` cannot escape; a rejected
manifest entry never reaches the filesystem. Relay volume is capped at 2 GiB per transfer, the
guest count at `RoomProtocol.MAX_GUESTS` (16), and a guest's own files are never written outside
`cache`/`files`/`ext` — a real transfer and a source scan both enforce that
(`RoomStorageBoundaryTest`, `StorageBoundaryTest`).

*Residual:* a guest sees the file list the host chose to share with the whole room, by design.
The host's approval is a human decision, not a cryptographic one.

*Tests:* `RoomHubTest` (approval, denial, path checks), `RoomFilesTest` (name reduction,
collisions, never overwrite), `RoomStorageBoundaryTest`.

### 6. Stolen phone, or a stolen backup file

*Tries:* open the address book, or open a backup copied off the phone.

*Protection:* the database is in app-private storage, which on a locked, non-rooted phone is not
readable by other apps. A backup is sealed with a PBKDF2-HMAC-SHA256 key (310 000 iterations,
16-byte salt, per-file) and AES-256-GCM, with the header authenticated as AAD. The file carries
its own format version and KDF parameters, and a crafted iteration count outside
100 000…5 000 000 is refused instead of being obeyed.

*Residual:* **if the passphrase is lost, the backup is lost.** There is no recovery code, no
escrow, no reset link — by design, because all three would be a second way in. Ping says so on
the export screen and in `README`. A weak passphrase is the user's choice; there is no strength
meter beyond the platform's.

*Tests:* `ContactBackupTest` (version, tamper, foreign/newer files, wrong passphrase,
iteration bounds), `ContactsViewModelRestoreTest` (a failed restore writes nothing),
`CryptoUtilsTest` (PBKDF2 known vector, AAD authenticated, fresh IV per seal).

### 7. A hostile dependency, or a regression that phones home

*Tries:* ship an HTTP client, or add `INTERNET` through a merged manifest.

*Protection:* three independent gates. `verifyNoInternet` byte-searches every packaged APK's
binary manifest, not the source. `verifyNoNetworkCode` reads every `classes*.dex` in every APK and
fails on an HTTP stack or a socket in release, plus a source scan. `ManifestTest` re-checks on the
installed app that the requested set is exactly the expected 17 permissions. Dependency
verification pins every artifact by SHA-256 (`gradle/verification-metadata.xml`).

*Residual:* none known for the internet half. A malicious dependency could still exfiltrate over
a channel that is not HTTP and is not in the dex scan's list; the permission gate is what
actually stops it, since a socket without `INTERNET` gets `EACCES`.

### 8. A roll call with a stranger looking at the screen

*Protection:* roll call is a host-only view over peers that were approved by name; the CSV export
is a deliberate user action, written to app-private cache and then shared by the user.

*Residual:* the seat grid shows student names on screen. Ping does not blur or hide it.

## What Ping explicitly does not defend against

- A rooted phone, a debug build with `run-as`, or an attacker with the device unlock code.
- A camera pointed at the user while they hold the pose.
- A malicious *host* who shares a document that is itself malicious — Ping moves bytes, it does
  not scan them.
- Traffic analysis: timing and size of a room transfer are visible to anyone watching the radio.
- A user who approves the wrong name. The confirm step is the only place a human decision
  protects the swap, and it is a single tap.

## Where the tests live

| Claim | Test |
|---|---|
| The gesture is never sent | `PairingTest`, `PakeTest` |
| A relay cannot complete | `PakeTest` |
| A recording cannot be replayed | `PakeTest` |
| Attempts are bounded | `ExchangeEngineTest`, `RoomHubTest` |
| Nothing escapes the app's storage | `StorageBoundaryTest`, `RoomStorageBoundaryTest` |
| A backup cannot be brute-forced cheaply | `ContactBackupTest`, `CryptoUtilsTest` |
| A failed restore changes nothing | `ContactsViewModelRestoreTest` |
| No internet, ever | `verifyNoInternet`, `verifyNoNetworkCode`, `ManifestTest` |
