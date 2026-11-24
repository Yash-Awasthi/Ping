#!/usr/bin/env bash
# These are copied from the verified Roborazzi baselines, see docs/screenshots/before/README.md.
#
# Copies the five checked-in Roborazzi baselines into docs/screenshots/before/.
# Run :app:verifyRoborazziPlayDebug first, so the sources are known to match the code.
# Never writes to app/src/test/screenshots; safe to re-run.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
src_dir="$repo_root/app/src/test/screenshots"
dst_dir="$repo_root/docs/screenshots/before"
prefix="com.ping.app.ui.screenshots.ScreenshotTest"

screens=(home contacts profile exchange practice)

mkdir -p "$dst_dir"

for screen in "${screens[@]}"; do
    src="$src_dir/$prefix.$screen.png"
    if [[ ! -f "$src" ]]; then
        echo "missing baseline: $src" >&2
        exit 1
    fi
    cp "$src" "$dst_dir/$screen.png"
done

echo "copied ${#screens[@]} baselines to $dst_dir"
