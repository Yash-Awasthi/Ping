#!/usr/bin/env bash
# Repeats a Gradle test task N times and reports every test that did not pass in all N runs.
# A test that is 4/5 is not evidence; it is a flake waiting to hide a real failure.
#
#   scripts/stability.sh [runs] [task]
#   scripts/stability.sh 5 testPlayDebugUnitTest
#   scripts/stability.sh 5 connectedPlayDebugAndroidTest
#
# Exits 1 when any run failed or any test was not stable, so CI can gate on it.
set -uo pipefail

runs=${1:-5}
task=${2:-testPlayDebugUnitTest}
out=".tmp-logs/stability/$task"
rm -rf "$out"
mkdir -p "$out"

if [[ "$task" == test* ]]; then
    # test<Flavour>DebugUnitTest -> test-results/test<Flavour>DebugUnitTest
    results="app/build/test-results/$task"
else
    # connected<Flavour>DebugAndroidTest -> androidTest-results/connected/<flavour>/debug
    flavour=$(printf '%s' "${task#connected}" | sed -E 's/DebugAndroidTest$//' | tr '[:upper:]' '[:lower:]')
    results="app/build/outputs/androidTest-results/connected/$flavour/debug"
fi

failed_runs=0
for i in $(seq 1 "$runs"); do
    echo "== run $i/$runs: $task"
    if ./gradlew "$task" --rerun --no-daemon --configuration-cache > "$out/run-$i.log" 2>&1; then
        echo "   pass"
    else
        echo "   FAILED (see $out/run-$i.log)"
        failed_runs=$((failed_runs + 1))
    fi
    mkdir -p "$out/run-$i"
    cp "$results"/*.xml "$out/run-$i/" 2>/dev/null || true
done

# Compare every test case across the runs that produced results.
report=$(node - "$out" "$runs" <<'JS'
const fs = require("fs");
const path = require("path");
const [out, runs] = [process.argv[2], Number(process.argv[3])];

const seen = new Map(); // "class > name" -> [passed per run]
for (let i = 1; i <= runs; i++) {
  const dir = path.join(out, `run-${i}`);
  if (!fs.existsSync(dir)) continue;
  for (const file of fs.readdirSync(dir).filter((f) => f.endsWith(".xml"))) {
    const xml = fs.readFileSync(path.join(dir, file), "utf8");
    // Attribute order differs between Gradle (name then classname) and Android (classname first).
    const cases = xml.matchAll(/<testcase([\s\S]*?)(?:\/>|>([\s\S]*?)<\/testcase>)/g);
    for (const m of cases) {
      const attrs = m[1];
      const attr = (key) => (attrs.match(new RegExp(`${key}="([^"]*)"`)) ?? [])[1] ?? "?";
      const id = `${attr("classname")} > ${attr("name")}`;
      const body = m[2] ?? "";
      const passed = !/<failure|<error|<skipped/.test(body);
      if (!seen.has(id)) seen.set(id, []);
      const slot = seen.get(id);
      // A class-level suite may repeat a name; keep the worst outcome for that run.
      slot[i - 1] = slot[i - 1] === false ? false : passed;
    }
  }
}

const unstable = [];
for (const [id, runsSeen] of seen) {
  const total = runsSeen.filter((x) => x !== undefined).length;
  const passed = runsSeen.filter((x) => x === true).length;
  if (passed !== runs || total !== runs) unstable.push(`${id} — ${passed}/${runs} passed (present in ${total}/${runs} runs)`);
}

const tests = seen.size;
console.log(`tests seen: ${tests}`);
if (unstable.length === 0) {
  console.log(`stable: every test passed in all ${runs} runs`);
} else {
  console.log(`UNSTABLE (${unstable.length}):`);
  for (const line of unstable) console.log(`  ${line}`);
  process.exitCode = 1;
}
if (tests === 0) {
  console.log("no results parsed — check the results path");
  process.exitCode = 1;
}
JS
)
echo "$report"
echo "$report" > "$out/report.txt"

if [ "$failed_runs" -ne 0 ]; then
    echo "runs that failed to build or pass: $failed_runs/$runs"
    exit 1
fi
echo "$report" | grep -q "^stable:" || exit 1
