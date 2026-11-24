#!/usr/bin/env bash
# Build-time budget for a fixed task set.
#
#   scripts/buildtime.sh record   # measure now and write the baseline for this context
#   scripts/buildtime.sh check    # measure now and fail when 25% slower than the baseline
#
# Two numbers are kept, because they answer different questions:
#   coldMs — every task runs again (`--rerun-tasks`): compiler, R8 and test time
#   warmMs — the same command again: what a developer pays on every edit (configuration cache
#            reused, tasks up to date)
#
# A baseline is per context (`local` here, `ci` on a runner) because a 2-core runner and a laptop
# are not comparable, and a budget that mixes them either never fails or always does. With no
# baseline for the current context the script records one and says so; the next run polices it.
set -euo pipefail

cd "$(dirname "$0")/.."

MODE=${1:-check}
CACHE=none
BUDGET=${BUILDTIME_BUDGET:-0.25}
CONTEXT=${BUILDTIME_CONTEXT:-$([ -n "${CI:-}" ] && echo ci || echo local)}
BASELINE="benchmarks/build-times.$CONTEXT.json"
TASKS=(assemblePlayDebug testPlayDebugUnitTest)

command -v java >/dev/null 2>&1 || export PATH="$JAVA_HOME/bin:$PATH"

ms_now() {
    local t=${EPOCHREALTIME/[.,]/}   # bash 5: seconds.microseconds, comma in some locales
    echo $((t / 1000))
}

# One timed run. The log is kept so a failed measurement can be read, and so the
# configuration-cache verdict can be reported rather than assumed.
time_run() {
    local log
    log=$(mktemp)
    local start
    start=$(ms_now)
    if ! ./gradlew "${TASKS[@]}" --configuration-cache "$@" >"$log" 2>&1; then
        echo "buildtime: gradle failed for: ${TASKS[*]} $*" >&2
        tail -40 "$log" >&2
        rm -f "$log"
        return 1
    fi
    local elapsed=$(( $(ms_now) - start ))
    if grep -q "Configuration cache entry reused" "$log"; then
        CACHE=reused
    elif grep -q "Configuration cache entry stored" "$log"; then
        CACHE=stored
    else
        CACHE=none
    fi
    rm -f "$log"
    echo "$elapsed $CACHE"
}

json_number() { sed -n 's/.*"'"$1"'": *\([0-9][0-9]*\).*/\1/p' "$BASELINE" 2>/dev/null | head -1; }

measure() {
    echo "buildtime: ${TASKS[*]} (context: $CONTEXT)"
    read -r COLD_MS CACHE < <(time_run --rerun-tasks)
    echo "  cold  $((COLD_MS / 1000))s — every task re-executed (cache: $CACHE)"
    read -r WARM_MS CACHE < <(time_run)
    echo "  warm  $((WARM_MS / 1000))s — same command again (cache: $CACHE)"
}

record() {
    mkdir -p benchmarks
    local gradle_version
    gradle_version=$(sed -n 's/.*gradle-\([0-9.]*\)-bin.*/\1/p' gradle/wrapper/gradle-wrapper.properties)
    cat >"$BASELINE" <<EOF
{"tasks": "${TASKS[*]}", "coldMs": $COLD_MS, "warmMs": $WARM_MS, "measuredAt": "$(date -u +%Y-%m-%dT%H:%M:%SZ)", "gradle": "$gradle_version", "context": "$CONTEXT"}
EOF
    echo "buildtime: baseline written to $BASELINE"
}

measure

if [ "$MODE" = record ]; then
    record
    exit 0
fi

if [ ! -f "$BASELINE" ]; then
    echo "buildtime: no baseline for context '$CONTEXT' yet — recording this run as the first one"
    record
    exit 0
fi

fail=0
# A fixed amount of slack per number is added to the percentage budget. The warm number is
# dominated by Gradle startup and up-to-date checks (a few seconds), where a 25% percentage is
# pure noise; the cold number is a minute of real work, where 25% is a real regression.
for entry in "cold:$COLD_MS:1000" "warm:$WARM_MS:3000"; do
    what=${entry%%:*}
    rest=${entry#*:}
    now=${rest%%:*}
    slack=${rest##*:}
    then=$(json_number "${what}Ms")
    if [ -z "$then" ]; then
        echo "buildtime: $BASELINE has no ${what}Ms — rewriting it"
        record
        exit 0
    fi
    limit=$(awk -v base="$then" -v b="$BUDGET" -v s="$slack" 'BEGIN { printf "%d", base * (1 + b) + s }')
    pct=$(awk -v base="$then" -v now="$now" 'BEGIN { printf "%+.1f", 100 * (now - base) / base }')
    if [ "$now" -gt "$limit" ]; then
        echo "  $what  $((now / 1000))s vs baseline $((then / 1000))s ($pct%) — over the ${BUDGET} budget" >&2
        fail=1
    else
        echo "  $what  $((now / 1000))s vs baseline $((then / 1000))s ($pct%) — within budget"
    fi
done

if [ "$fail" -ne 0 ]; then
    echo "buildtime: BUILD TIME REGRESSED. Either make it fast again or record the new cost on purpose:" >&2
    echo "  scripts/buildtime.sh record   # and say why in the commit message" >&2
    exit 1
fi
echo "buildtime: within budget (${BUDGET} over $BASELINE)"
