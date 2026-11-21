# Performance: what is measured, how, and what the numbers mean

Ping's promises about speed are measurable or they are not promises. This file records the three
measurements the product actually cares about, the command that produces them, and the machine they
came from — because a number without its device is a story.

## The three numbers

| Benchmark | Metric | What it answers |
|---|---|---|
| `coldStartup` | `timeToInitialDisplayMs` | How long from tapping the icon, after the phone has forgotten us, until the home screen is visible. |
| `swapScreenFirstFrame` | `timeToInitialDisplayMs`, `frameCount` | How long until the swap screen — the one with the camera — shows its first frame when launched from a shortcut. |
| `contactsScroll` | `frameCount` | How many frames six swipes through the list take. Fewer, bigger frames is not better on its own; a rising count for the same gesture is a regression. |

`FrameTimingMetric` reports percentiles, not averages: an average hides the one janky second a user
remembers.

## How to run it

```bash
# A connected phone or emulator, app installed by the task itself
./gradlew :benchmark:connectedBenchmarkAndroidTest

# Where the numbers land
benchmark/build/outputs/connected_android_test_additional_output/benchmark/connected/<device>/com.ping.app.benchmark-benchmarkData.json
```

The module is deliberately outside the PR gate: it needs a device, five iterations per case, and a
few minutes of wall clock. It is also deliberately outside the release gate: a benchmark that fails a
build teaches people to skip benchmarks.

A device is a better source than an emulator. The runner passes
`androidx.benchmark.suppressErrors=EMULATOR,LOW-BATTERY,UNLOCKED` so the numbers are still produced on
a CI emulator, and every recorded result says whether it came from one.

## Recorded results

`benchmarks/perf.json` holds the measurements taken so far. The `representative` flag is the honest
part: an emulator's CPU and disk are not a phone's, and nothing here should be quoted as "Ping starts
in X ms".

| Date | Device | coldStartup (median) | swap first frame (median) | contactsScroll frames (median) |
|---|---|---|---|---|
| 2026-11-25 | `ping_ci34` emulator, API 34, 4 cores | 5217.8 ms | 1783.4 ms | 103 |

A phone measurement is `needs-verify` until one is run: the same command on a physical device, then
the row is replaced.

## What is not measured yet

- **Room list scroll.** A room needs a second phone. The contacts list is the same lazy list with the
  same row composable, so it is the stand-in — and the comment in `StartupBenchmark` says so rather
  than pretending the room screen was measured.
- **Swap itself.** Pairing two phones from a benchmark is a research project, not a test.
- **Memory and battery.** Battery has its own protocol (`docs/battery.md`); memory is covered by the
  soak run (`scripts/soak.sh`) rather than by a single number.
- **Startup under a cold file cache.** `CompilationMode.Partial()` measures the compiled profile the
  app actually ships with; a fully cold-cache run would need a device reset between iterations.
