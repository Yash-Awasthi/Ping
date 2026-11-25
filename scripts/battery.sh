#!/usr/bin/env bash
# Battery protocol from the plan: screen on, 10 minutes scanning, then 10 minutes in a room.
#
#   scripts/battery.sh            # exactly that: two 10-minute phases
#   scripts/battery.sh --quick    # 60 s per phase, for checking the script itself
#
# The measurement is `dumpsys batterystats --charged`, reset before each phase, read after it. That
# gives the app's own estimated drain in mAh without a lab supply, which is enough to compare one
# release with the next on the same phone. On an emulator the numbers are synthetic: the script says
# so in the record instead of pretending a fanless CPU is a phone battery.
set -uo pipefail

quick=0
[ "${1:-}" = "--quick" ] && quick=1
phase_seconds=$([ "$quick" = 1 ] && echo 60 || echo 600)

pkg="com.ping.app.debug"
activity="$pkg/com.ping.app.ui.MainActivity"
route_extra="com.ping.app.extra.ROUTE"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
adb="$sdk/platform-tools/adb"
out="benchmarks/battery.json"
[ -x "$adb" ] || { echo "no adb at $adb" >&2; exit 2; }
device=$("$adb" devices | awk '/device$/{print $1; exit}')
[ -n "$device" ] || { echo "no device attached" >&2; exit 2; }

say() { echo "$(date +%H:%M:%S) $*"; }
uid() { "$adb" -s "$device" shell dumpsys package "$pkg" | awk '/userId=/{print $1; exit}' | cut -d= -f2 | tr -d '\r'; }
# The package uid, as a plain number. `dumpsys package` prints `uid=10314 gids=...` once per
# permission block; the first one is the package's own uid.
uid() { "$adb" -s "$device" shell dumpsys package "$pkg" | grep -m1 -oE 'uid=[0-9]+' | cut -d= -f2 | tr -d '\r'; }
# batterystats names user-0 app uids as u0a + (uid - 10000), so 10314 is reported as Uid u0a314.
drained() {
    "$adb" -s "$device" shell dumpsys batterystats --charged | awk -v id="u0a$1" '
        /Estimated power use/ { f = 1 }
        f && $1 == "Uid" && $2 == id ":" { print $3; found = 1; exit }
        END { if (!found) print "0" }' | tr -d '\r'
}
open_route() { "$adb" -s "$device" shell am start -a android.intent.action.VIEW -n "$activity" --es "$route_extra" "$1" >/dev/null 2>&1; }
wake() {
    "$adb" -s "$device" shell input keyevent 224 >/dev/null 2>&1
    "$adb" -s "$device" shell wm dismiss-keyguard >/dev/null 2>&1
}
phase() { # phase <name> <route> <seconds>
    local name=$1 route=$2 seconds=$3
    "$adb" -s "$device" shell dumpsys batterystats --reset >/dev/null 2>&1
    "$adb" -s "$device" shell am force-stop "$pkg" >/dev/null 2>&1
    wake
    open_route "$route"
    say "$name: ${seconds}s"
    sleep "$seconds"
    local mAh
    mAh=$(drained $(($(uid) - 10000)))
    say "$name: ${mAh} mAh"
    echo "$name $mAh"
}

app_uid=$(uid)
[ -n "$app_uid" ] || { echo "$pkg is not installed; run ./gradlew installDebug" >&2; exit 2; }
model=$("$adb" -s "$device" shell getprop ro.product.model | tr -d '\r')
api=$("$adb" -s "$device" shell getprop ro.build.version.sdk | tr -d '\r')
emulator=$("$adb" -s "$device" shell getprop ro.kernel.qemu | tr -d '\r')
say "device $device ($model, api $api), package $pkg, ${phase_seconds}s per phase"

# The screen is the biggest variable, so it is pinned on for both phases and never allowed to sleep.
"$adb" -s "$device" shell svc power stayon true >/dev/null 2>&1

scan=$(phase "scan" exchange "$phase_seconds" | tail -1)
room=$(phase "room" room "$phase_seconds" | tail -1)

"$adb" -s "$device" shell svc power stayon false >/dev/null 2>&1

node - "$out" "$device" "$model" "$api" "$emulator" "$phase_seconds" "$scan" "$room" <<'JS'
const fs = require("fs");
const [file, device, model, api, emulator, seconds, scan, room] = process.argv.slice(2);
const mAh = (line) => Number(line.split(" ")[1]);
const all = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, "utf8")) : { runs: [] };
all.runs.push({
    device,
    model,
    api: Number(api),
    emulator: emulator === "1",
    seconds: Number(seconds),
    scan_mAh: mAh(scan),
    room_mAh: mAh(room),
    measured: new Date().toISOString().slice(0, 10),
    representative: emulator !== "1",
});
fs.writeFileSync(file, JSON.stringify(all, null, 2) + "\n");
JS

echo
if [ "$emulator" = "1" ]; then
    echo "Recorded to $out. This was an emulator: the numbers prove the protocol ran, not what a phone costs."
    # An emulator has no battery model, so batterystats attributes nothing at all. Saying "0 mAh"
    # without that sentence would read as "the app is free", which is the opposite of a measurement.
    if [ "${scan#* }" = "0" ] && [ "${room#* }" = "0" ]; then
        echo "Both phases read 0 mAh because the platform attributed no drain: unmeasurable here, not zero cost."
    fi
else
    echo "Recorded to $out: scan ${scan#* } mAh, room ${room#* } mAh over ${phase_seconds}s each."
fi
