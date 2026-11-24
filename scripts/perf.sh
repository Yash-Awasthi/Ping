#!/usr/bin/env bash
# Runs the Macrobenchmark module on the attached device and stores the numbers in
# benchmarks/perf.json, where docs/perf.md reads them.
#
# One device at a time, on purpose: two runs sharing a CPU measure each other.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

log=".tmp-logs/perf.log"
mkdir -p .tmp-logs

echo "==> running :benchmark:connectedBenchmarkReleaseAndroidTest (log: $log)"
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest 2>&1 | tee "$log" | grep -E "^BUILD|^> Task :benchmark:connected|FAILED"

if ! grep -q "^BUILD SUCCESSFUL" "$log"; then
  echo "benchmark run failed; see $log" >&2
  exit 1
fi

result="$(find benchmark/build/outputs/connected_android_test_additional_output -name "*-benchmarkData.json" -print -quit)"
if [ -z "$result" ]; then
  echo "no benchmarkData.json was produced; the tests did not run" >&2
  exit 1
fi

node -e '
const fs = require("fs")
const [src, out] = process.argv.slice(1)
const data = JSON.parse(fs.readFileSync(src, "utf8"))
const results = []
for (const bench of data.benchmarks) {
  for (const [metric, stats] of Object.entries(bench.metrics || {})) {
    if (!stats || stats.median === undefined) continue
    results.push({
      benchmark: bench.name,
      metric,

      min: stats.minimum,
      median: stats.median,
      max: stats.maximum,
    })
  }
}
const ctx = data.context
const record = {
  $comment:
    "Macrobenchmark results. representative=false means the figures came from an emulator, whose CPU and disk are not a phone'"'"'s: use them as a trend, never as a budget.",
  recorded: new Date().toISOString().slice(0, 10),
  command: "./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest",
  device: {
    device: ctx.build.model,
    model: ctx.build.model,
    api: ctx.build.version.sdk,
    cores: ctx.cpuCoreCount,
    type: ctx.build.type,
  },
  representative: ctx.build.type !== "user",
  results,
}
fs.writeFileSync(out, JSON.stringify(record, null, 2) + "\n")
console.log(`wrote ${out} (${results.length} metric rows)`)
' "$result" benchmarks/perf.json
