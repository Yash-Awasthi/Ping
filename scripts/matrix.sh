#!/usr/bin/env bash
# One cheap smoke per supported API level: boot the level's emulator, run SmokeTest, record it.
#
#   scripts/matrix.sh            # every level in benchmarks/device-matrix.json that has an AVD here
#   scripts/matrix.sh 34 36      # only those levels
#   scripts/matrix.sh --list     # what the matrix promises, what this machine can actually boot
#
# The matrix in benchmarks/device-matrix.json is the promise; this script is what turns it into
# evidence on one machine at a time. A level with no AVD is reported as missing, not as passing.
set -uo pipefail

matrix="benchmarks/device-matrix.json"
results="benchmarks/device-matrix-results.json"
avd_prefix="ping_api"          # an AVD named ping_api34 runs API 34
smoke="com.ping.app.SmokeTest"

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$sdk" ] || { echo "ANDROID_HOME or ANDROID_SDK_ROOT must point at an SDK" >&2; exit 2; }
adb="$sdk/platform-tools/adb"
emu="$sdk/emulator/emulator"
[ -x "$adb" ] || { echo "no adb at $adb" >&2; exit 2; }

levels=$(node -e "const m=require('./$matrix');console.log(m.levels.join(' '))")
[ -n "$levels" ] || { echo "no levels in $matrix" >&2; exit 2; }

avds=$("$emu" -list-avds 2>/dev/null)

# The device already attached, if any: a level whose AVD is booted can use it instead of a new boot.
booted=$("$adb" devices | awk '/device$/{print $1; exit}')
booted_api=""
if [ -n "$booted" ]; then
    booted_api=$("$adb" -s "$booted" shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r')
fi

wanted="${*:-$levels}"
if [ "${1:-}" = "--list" ]; then
    for level in $levels; do
        if printf '%s\n' "$avds" | grep -qx "$avd_prefix$level"; then
            echo "api $level: AVD $avd_prefix$level"
        elif [ "$level" = "$booted_api" ]; then
            echo "api $level: attached device $booted"
        else
            echo "api $level: MISSING (no AVD $avd_prefix$level, no attached device on that level)"
        fi
    done
    exit 0
fi

record() { # record <level> <result> <seconds>
    node - "$results" "$1" "$2" "$3" <<'JS'
const fs = require("fs");
const [file, level, result, seconds] = process.argv.slice(2);
const all = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, "utf8")) : { runs: [] };
all.runs = (all.runs || []).filter((r) => r.level !== Number(level)).concat({
    level: Number(level),
    result,
    seconds: Number(seconds),
    measured: new Date().toISOString().slice(0, 10),
});
all.runs.sort((a, b) => a.level - b.level);
fs.writeFileSync(file, JSON.stringify(all, null, 2) + "\n");
JS
}

failed=0
missing=0
for level in $wanted; do
    started=$(date +%s)
    device=""
    if [ "$level" = "$booted_api" ]; then
        device="$booted"
        echo "== api $level on the attached $device"
    elif printf '%s\n' "$avds" | grep -qx "$avd_prefix$level"; then
        echo "== api $level booting $avd_prefix$level"
        "$emu" -avd "$avd_prefix$level" -no-window -no-audio -no-boot-anim -no-snapshot &
        booting=$!
        "$adb" wait-for-device
        for _ in $(seq 1 120); do
            [ "$("$adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
            sleep 1
        done
        "$adb" shell input keyevent 82 >/dev/null 2>&1
    else
        echo "== api $level MISSING: no AVD $avd_prefix$level and no attached device on that level"
        record "$level" "missing" 0
        missing=$((missing + 1))
        continue
    fi

    if ./gradlew connectedPlayDebugAndroidTest --no-daemon \
        -Pandroid.testInstrumentationRunnerArguments.class="$smoke" > ".tmp-logs/matrix-api$level.log" 2>&1; then
        took=$(($(date +%s) - started))
        echo "   pass in ${took}s"
        record "$level" "pass" "$took"
    else
        took=$(($(date +%s) - started))
        echo "   FAILED in ${took}s (see .tmp-logs/matrix-api$level.log)"
        record "$level" "fail" "$took"
        failed=$((failed + 1))
    fi

    if [ -n "${booting:-}" ]; then
        "$adb" emu kill >/dev/null 2>&1
        wait "$booting" 2>/dev/null
        booting=""
    fi
done

echo
echo "results: $results"
[ "$failed" -eq 0 ] || { echo "$failed level(s) failed the smoke" >&2; exit 1; }
[ "$missing" -eq 0 ] || { echo "$missing level(s) could not be run here; the matrix is bigger than this machine" >&2; exit 0; }
