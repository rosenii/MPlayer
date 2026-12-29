#!/usr/bin/env bash
# Builds Miuix from the upstream `main` branch and publishes it to ~/.m2 (mavenLocal)
# using the current upstream version with the -alpha-main suffix.
#
# Usage: scripts/publish-miuix-main.sh [path-to-miuix-checkout]
#   - If the path is omitted, ./miuix-src is used and cloned from GitHub when missing.
#   - Set MIUIX_REF to build a specific branch/tag/commit (default: main).
set -euo pipefail

DIR="${1:-miuix-src}"
REF="${MIUIX_REF:-main}"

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
  modules=(core squircle icons-symbol material blur ui nav preference glass)
  tasks=()
  flags=()
  for module in "${modules[@]}"; do
    if [[ $(uname -s) == Darwin ]]; then
      # Upstream uses KOTLIN_ARCHIVE. Emit distinct Native publications for mavenLocal.
      for target in KotlinMultiplatform IosArm64 IosSimulatorArm64; do
        tasks+=(":miuix-${module}:publish${target}PublicationToMavenLocal")
      done
    elif [[ $(uname -s) == MINGW* || $(uname -s) == MSYS* ]]; then
      # Windows only needs the desktop (JVM) publication.
      for target in KotlinMultiplatform Desktop; do
        tasks+=(":miuix-${module}:publish${target}PublicationToMavenLocal")
      done
      # Kotlin/Native does not run on Windows ARM64, which turns off the KotlinMultiplatform publication that the
      # desktop one is resolved through. Nothing native is published here.
      flags=(-Pkotlin.internal.mpp.allowMultiplatformPublicationsOnUnsupportedHost=true)
    else
      tasks+=(":miuix-${module}:publishToMavenLocal")
    fi
  done
  ./gradlew --no-daemon --no-configuration-cache --stacktrace -Palpha=-main \
    -Pkotlin.publicationFormat=LEGACY_MULTIPLE_PUBLICATIONS ${flags[@]+"${flags[@]}"} "${tasks[@]}"
)
