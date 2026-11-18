#!/usr/bin/env bash
# Release notes for a version: the CHANGELOG.md section when it has one, otherwise generated from
# the commits since the previous tag. `check` fails a release whose notes would be empty.
#
#   scripts/changelog.sh print 0.7.0   # the section body for 0.7.0 (generated if missing)
#   scripts/changelog.sh check 0.7.0   # exit 1 when CHANGELOG.md has no non-empty section
#
# Commit subjects are grouped by Conventional Commit type; this repo's `m<phase>.<n>: …` subjects
# and anything else land under "Changed" so no commit is dropped from the notes.
set -euo pipefail

mode="${1:-print}"
version="${2:?usage: changelog.sh print|check <version>}"
changelog="${CHANGELOG:-CHANGELOG.md}"

section() {
  [ -f "$changelog" ] || return 0
  awk -v h="## [$version]" 'index($0, h) == 1 {on=1; next} /^## / {on=0} on' "$changelog"
}

generated() {
  local prev range="HEAD"
  prev="$(git tag --list 'v*' --sort=-v:refname | grep -v "^v${version}$" | head -n 1 || true)"
  [ -n "$prev" ] && range="$prev..HEAD"
  # Sort key per subject (A Added, B Changed, C Fixed, D Changed, E Internal), then group.
  git log --no-merges --pretty=%s "$range" |
    awk '{
      s = $0
      if (s ~ /^feat(\(.*\))?!?:/) key = "A"
      else if (s ~ /^fix(\(.*\))?!?:/) key = "C"
      else if (s ~ /^perf(\(.*\))?!?:/) key = "B"
      else if (s ~ /^(docs|test|tests|build|ci|chore|refactor|style)(\(.*\))?!?:/) key = "E"
      else key = "B"
      sub(/^[a-z]+(\(.*\))?!?:[[:space:]]*/, "", s)
      if (length(s) > 0) printf "%s\t- %s\n", key, s
    }' |
    sort -k1,1 -s |
    awk -F'\t' '
      BEGIN { name["A"] = "Added"; name["B"] = "Changed"; name["C"] = "Fixed"; name["E"] = "Internal" }
      {
        if ($1 != last) {
          if (last != "") printf "\n"
          printf "### %s\n", name[$1]
          last = $1
        }
        print $2
      }'
}

body="$(section)"
has_body=no
[ -n "$(printf '%s' "$body" | tr -d '[:space:]')" ] && has_body=yes

if [ "$has_body" = "no" ] && [ "$mode" = "check" ]; then
  echo "::error::CHANGELOG.md has no section for $version. Add '## [$version] - <date>' with at least one bullet, or run scripts/changelog.sh print $version."
  exit 1
fi

if [ "$has_body" = "yes" ]; then
  printf '%s\n' "$body"
else
  generated
fi
