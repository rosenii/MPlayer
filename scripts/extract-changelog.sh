#!/usr/bin/env bash
# Prints the body of the CHANGELOG.md section for one version (without its "## [x.y.z]" heading).
#
#   scripts/extract-changelog.sh 1.3.2 [CHANGELOG.md]
#
# A section starts at a level-2 heading whose first token is the version: "## [1.3.2] - 2026-12-20", "## 1.3.2" or
# "## v1.3.2" all match; it ends at the next level-2 heading. Exits 1 (printing nothing) if the section is missing or
# empty, so CI can refuse to publish a release without notes.
set -euo pipefail

version="${1:?usage: extract-changelog.sh <version> [file]}"
version="${version#v}"
file="${2:-CHANGELOG.md}"

body="$(awk -v ver="$version" '
  /^##[[:space:]]/ {
    if (on) exit
    head = $0
    sub(/^##[[:space:]]+/, "", head)
    gsub(/[\[\]]/, "", head)
    split(head, parts, /[[:space:]]+/)
    tok = parts[1]
    sub(/^[vV]/, "", tok)
    if (tok == ver) on = 1
    next
  }
  on { print }
' "$file")"

# Trim leading/trailing blank lines.
body="$(printf '%s\n' "$body" | sed -e '/./,$!d' | sed -e ':a' -e '/^\n*$/{$d;N;ba' -e '}')"

if [ -z "$(printf '%s' "$body" | tr -d '[:space:]')" ]; then
  echo "No (or empty) section for version $version in $file" >&2
  exit 1
fi
printf '%s\n' "$body"
