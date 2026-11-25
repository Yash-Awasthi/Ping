# Battery and memory

Two numbers that never show up in a test result but decide whether people keep the app installed: how
much battery a swap or a file room costs, and whether a long scan leaks memory. Both are measured on a
device, with a script, and recorded per release so a regression is a diff rather than an opinion.

## Protocol

`scripts/battery.sh` implements the plan's rule: **screen on**, 10 minutes scanning, then 10 minutes
sitting in a file room. Screen on matters — the camera is the expensive part of a scan and a sleeping
screen hides it. The screen is pinned with `svc power stayon true` for the run and released at the end.

Per phase the script resets `dumpsys batterystats`, starts the phase's screen, waits, and reads the
app's attributed drain back:

```bash
scripts/battery.sh          # 600 s per phase
scripts/battery.sh --quick  # 60 s per phase, to check the harness
```

Results are appended to `benchmarks/battery.json` with the device model, API level, phase length and a
`representative` flag. An emulator run is recorded with `representative: false`: it proves the harness
ran, not what a phone costs.

Comparing releases: same phone, same room, same screen brightness, both phases long enough for the
radio to settle. A change of more than ~15% in either phase is worth explaining before it ships.

## Memory

`scripts/soak.sh` is the other half: a 30-minute continuous scan, then ten swap lifecycles, sampling
`dumpsys meminfo` PSS every 30 s. It fails when the process dies, when PSS at the end is more than 40%
above the post-warm-up baseline, or when an exchange or room service is still running after a window
has closed. A leak in a scan and a stuck foreground service are the two failure modes that a
single-shot test cannot see.

```bash
scripts/soak.sh          # the plan's numbers, ~45 minutes
scripts/soak.sh --quick  # 3 minutes and 3 swaps
```

Its log lands in `.tmp-logs/soak/`.

## Current results

| date | device | api | phase length | scan | room | representative |
| ---- | ------ | --- | ------------ | ---- | ---- | -------------- |
| 2026-11-25 | `emulator-5556` (`sdk_gphone64_x86_64`) | 34 | 600 s | 0 mAh | 0 mAh | no |

The record is in `benchmarks/battery.json`. An emulator has no battery model: `dumpsys batterystats`
reports `Computed drain: 0` with no per-UID entries at all, so both phases read 0 mAh. That does not
mean the app costs nothing — it means this device cannot answer the question, which is why the entry
carries `representative: false` and the script says so in its last line.

What the run did prove: the protocol executes end to end on a real platform (reset, screen pinned on,
scan screen for 600 s, room screen for 600 s, read back, write the record) and the phases are the ones
the plan asks for. A phone measurement is a `needs-verify` item for whoever signs a release; nothing in
this repository can stand in for it.
