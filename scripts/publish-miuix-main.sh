#!/usr/bin/env bash
# Builds Miuix from the upstream `main` branch and publishes it to ~/.m2 (mavenLocal)
# under the fixed version used by gradle/libs.versions.toml (0.9.5-alpha-main).
#
# Usage: scripts/publish-miuix-main.sh [path-to-miuix-checkout]
#   - If the path is omitted, ./miuix-src is used and cloned from GitHub when missing.
#   - Set MIUIX_REF to build a specific branch/tag/commit (default: main).
set -euo pipefail

DIR="${1:-miuix-src}"
REF="${MIUIX_REF:-e58b388ffe3ed8d29af2c4d38eedc5907a58066c}"

if [ ! -d "$DIR/.git" ]; then
  git clone --filter=blob:none https://github.com/compose-miuix-ui/miuix.git "$DIR"
fi
git -C "$DIR" fetch --depth 1 origin "$REF"
git -C "$DIR" checkout --force FETCH_HEAD
echo "Miuix commit: $(git -C "$DIR" rev-parse HEAD)"

chmod +x "$DIR/gradlew"
# "-Palpha=-main" makes upstream's publication plugin emit version "<LIBRARY_VERSION>-alpha-main".
# Only the modules MPlayer depends on (plus their project dependencies) are published.
(
  cd "$DIR"
  ./gradlew --no-daemon --no-configuration-cache --stacktrace -Palpha=-main \
    :miuix-core:publishToMavenLocal \
    :miuix-squircle:publishToMavenLocal \
    :miuix-icons-symbol:publishToMavenLocal \
    :miuix-material:publishToMavenLocal \
    :miuix-blur:publishToMavenLocal \
    :miuix-ui:publishToMavenLocal \
    :miuix-nav:publishToMavenLocal \
    :miuix-preference:publishToMavenLocal \
    :miuix-glass:publishToMavenLocal
)
