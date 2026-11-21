#!/usr/bin/env bash
# Soak the radio-facing parts of the app on one emulator: a long scan, then ten swap lifecycles.
#
#   scripts/soak.sh             # the plan's numbers: 30 minutes of scanning, then 10 swaps
#   scripts/soak.sh --quick     # 3 minutes and 3 swaps, for checking the script itself
#
# What it asserts, because "it ran" is not a result:
#   * the process is still alive at every sample (a crash during a scan is the bug this looks for);
#   * PSS at the end is not more than GROWTH_LIMIT_PCT above the PSS after warm-up — a leak in a
#     30-minute scan shows up here, and nothing else in this repository looks at memory at all;
#   * no exchange or room service is still running after a swap's window has closed, so a stuck
#     foreground service is a failure rather than a leftover.
#
# Reads: adb, one attached device, the debug build installed (run `./gradlew installDebug` first).
#
# The permissions are granted by the script: without them the first launch shows the system ask
# dialog, and a soak that measures the app behind a dialog proves nothing.
set -uo pipefail

quick=0
[ "${1:-}" = "--quick" ] && quick=1

if [ "$quick" = 1 ]; then
    scan_seconds=180
    swaps=3
else
    scan_seconds=1800
    swaps=10
fi
sample_seconds=30
growth_limit_pct=40
# The swap window is 30 s; give the engine two of them per cycle before calling the service stuck.
swap_window_seconds=75

pkg="com.ping.app.debug"
activity="$pkg/com.ping.app.ui.MainActivity"
route_extra="com.ping.app.extra.ROUTE"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
adb="$sdk/platform-tools/adb"
[ -x "$adb" ] || { echo "no adb at $adb" >&2; exit 2; }
device=$("$adb" devices | awk '/device$/{print $1; exit}')
[ -n "$device" ] || { echo "no device attached" >&2; exit 2; }

say() { echo "$(date +%H:%M:%S) $*"; }
pss() { "$adb" -s "$device" shell dumpsys meminfo "$pkg" | awk '/^\s*TOTAL/{print $2; exit}' | tr -d '\r'; }
alive() { "$adb" -s "$device" shell pidof "$pkg" | tr -d '\r'; }
# dumpsys is already filtered to the package, so the service class name is enough. The component is
# written as com.ping.app.debug/com.ping.app.service.NearbyExchangeService, so matching the full
# "<package>/service." path silently counts zero.
services() { "$adb" -s "$device" shell dumpsys activity services "$pkg" | grep -E "ServiceRecord\{.*(NearbyExchangeService|RoomHubService)" | wc -l | tr -d '\r'; }
open_route() { "$adb" -s "$device" shell am start -a android.intent.action.VIEW -n "$activity" --es "$route_extra" "$1" >/dev/null 2>&1; }

# The swap screen is up when its service is: waiting on the service is waiting on the thing the soak
# actually cares about, not on a process that a permission dialog also produces.
wait_for_service() { # wait_for_service <seconds>
    local end=$(($(date +%s) + $1))
    while [ "$(services)" -lt 1 ]; do
        [ "$(date +%s)" -lt "$end" ] || return 1
        sleep 1
    done
    return 0
}

# The stop path: leaving the screen must stop the service. This is the assertion that catches an
# orphaned foreground service, and it is the only honest one — while the screen is open, the service
# is supposed to be running.
wait_until_stopped() { # wait_until_stopped <seconds>
    local end=$(($(date +%s) + $1))
    while [ "$(services)" -ne 0 ]; do
        [ "$(date +%s)" -lt "$end" ] || return 1
        sleep 1
    done
    return 0
}

# am force-stop returns before the process is gone; launching straight after it loses the start.
wait_until_dead() { # wait_until_dead <seconds>
    local end=$(($(date +%s) + $1))
    while [ -n "$(alive)" ]; do
        [ "$(date +%s)" -lt "$end" ] || return 1
        sleep 1
    done
    return 0
}

# am start returns before the process exists; asking for the pid in the next breath is a race, and a
# flaky harness is worse than no harness.
wait_until_alive() { # wait_until_alive <seconds>
    local end=$(($(date +%s) + $1))
    while [ -z "$(alive)" ]; do
        [ "$(date +%s)" -lt "$end" ] || return 1
        sleep 1
    done
    return 0
}

leave_screen() { "$adb" -s "$device" shell input keyevent 4 >/dev/null 2>&1; }

fail=0
samples=""

fail_with() {
    echo "SOAK FAILED: $*" >&2
    fail=1
}

say "device $device, package $pkg, ${scan_seconds}s scan then $swaps swaps"

# Granted up front, like the instrumented smoke does: the ask dialog would otherwise sit on top of
# the swap screen for the whole run and the service count would be a lie.
for permission in CAMERA BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT \
    POST_NOTIFICATIONS NEARBY_WIFI_DEVICES ACCESS_FINE_LOCATION; do
    "$adb" -s "$device" shell pm grant "$pkg" "android.permission.$permission" >/dev/null 2>&1 || true
done

# A dialog left over from an earlier run swallows the back press the launch would need.
if "$adb" -s "$device" shell dumpsys activity activities 2>/dev/null | grep -q "permissioncontroller"; then
    say "dismissing a leftover permission dialog"
    "$adb" -s "$device" shell input keyevent 4 >/dev/null 2>&1
    sleep 2
fi

# Start from a clean process so the baseline is not someone else's leftovers.
"$adb" -s "$device" shell am force-stop "$pkg" >/dev/null 2>&1
wait_until_dead 20
open_route exchange
wait_for_service 30 || { echo "the swap screen never started scanning (permission dialog, or the route did not open)" >&2; exit 1; }
sleep 20    # let the engine and the camera settle: the first samples are warm-up, not a baseline
base=$(pss)
say "warm-up done, PSS ${base} kB"

elapsed=0
while [ "$elapsed" -lt "$scan_seconds" ]; do
    sleep "$sample_seconds"
    elapsed=$((elapsed + sample_seconds))
    if [ -z "$(alive)" ]; then
        fail_with "the process died during the scan, after ${elapsed}s"
        break
    fi
    now=$(pss)
    samples="$samples $now"
    say "scan ${elapsed}/${scan_seconds}s, PSS ${now} kB, services $(services)"
done

# Leaving the screen is the stop path: the scan must not keep a foreground service alive afterwards.
leave_screen
finished=$(pss)
say "after the scan: PSS ${finished} kB, services $(services)"
wait_until_stopped 20 || fail_with "the exchange service outlived the scan screen"
if [ -n "$base" ] && [ "$finished" -gt $((base + base * growth_limit_pct / 100)) ]; then
    fail_with "PSS grew from ${base} kB to ${finished} kB, more than ${growth_limit_pct}%"
fi

for i in $(seq 1 "$swaps"); do
    say "swap $i/$swaps"
    "$adb" -s "$device" shell am force-stop "$pkg" >/dev/null 2>&1
    wait_until_dead 20 || fail_with "swap $i: the process survived force-stop"
    open_route exchange
    wait_until_alive 20 || fail_with "swap $i: the app is not running after launch"
    wait_for_service 30 || fail_with "swap $i: the swap screen never started scanning"
    # A whole swap window with the screen open, then leave: the service has to go with the screen.
    sleep "$swap_window_seconds"
    leave_screen
    wait_until_stopped 20 || fail_with "swap $i: the exchange service outlived the screen"
    [ -n "$(alive)" ] || fail_with "swap $i: the process died"
    p=$(pss)
    samples="$samples $p"
    say "swap $i done, PSS ${p} kB, services $(services)"
done

# Memory after all ten cycles against the scan baseline: same limit, since each cycle creates and
# tears down an engine, a camera binding and a service.
last=$(pss)
if [ -n "$base" ] && [ "$last" -gt $((base + base * growth_limit_pct / 100)) ]; then
    fail_with "PSS grew from ${base} kB to ${last} kB over $swaps swaps"
fi

out=".tmp-logs/soak"
mkdir -p "$out"
{
    echo "device=$device package=$pkg"
    echo "scan_seconds=$scan_seconds swaps=$swaps sample_seconds=$sample_seconds"
    echo "base_pss_kb=$base"
    echo "pss_samples_kb:$samples"
    echo "final_pss_kb=$last"
} > "$out/soak-$(date +%Y%m%d-%H%M%S).txt"

echo
if [ "$fail" = 0 ]; then
    echo "SOAK PASSED: ${scan_seconds}s scan and $swaps swaps, PSS ${base} -> ${last} kB, no stuck service"
else
    echo "SOAK FAILED" >&2
    exit 1
fi
