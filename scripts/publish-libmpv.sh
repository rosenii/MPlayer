#!/usr/bin/env bash
# Builds the latest release of libmpv-android with the audio filters the app's effects need and publishes it to ~/.m2 (mavenLocal) as
# dev.jdtech.mpv:libmpv:<LIBMPV_VERSION>, arm64-v8a only (the only ABI of the -Pmpv build). The Maven Central
# artifact is built with --disable-filters, so equalizer, reverb and compressor cannot work with it.
#
# Usage: scripts/publish-libmpv.sh [work-dir]      (default ./libmpv-android-src; Linux, run once before -Pmpv)
#   ANDROID_HOME must point to an Android SDK with cmdline-tools; NDK, CMake etc. are installed by upstream's script.
#   LIBMPV_REF=vX.Y.Z builds that release tag instead of the latest one.
#   Needs: curl git wget unzip autoconf pkg-config libtool ninja nasm gperf python3-jinja2 meson, JDK 21.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")" && pwd)"
DIR="${1:-libmpv-android-src}"
REPO=https://github.com/jarnedemeulemeester/libmpv-android.git
REF="${LIBMPV_REF:-}"
if [ -z "$REF" ]; then
  # /releases/latest redirects to /releases/tag/<tag>; unlike the REST API it has no anonymous rate limit.
  url=$(curl -fsSL --retry 3 -o /dev/null -w '%{url_effective}' "${REPO%.git}/releases/latest")
  REF="${url##*/}"
fi
[[ "$REF" =~ ^v[0-9]+(\.[0-9]+)*$ ]] || { echo "Unexpected libmpv-android release tag: '$REF'" >&2; exit 1; }
UPSTREAM_VERSION="${REF#v}"
# app/build.gradle.kts takes the newest version found in mavenLocal.
LIBMPV_VERSION="$UPSTREAM_VERSION-mplayer.2"
echo "Building libmpv-android $REF as $LIBMPV_VERSION"
# aresample / aformat / anull: FFmpeg inserts them to convert sample formats between the decoder and the effects.
FILTERS=(aresample aformat anull volume equalizer aecho acompressor)

if [ -z "${ANDROID_HOME:-}" ] || [ ! -d "$ANDROID_HOME" ]; then
  echo "Set ANDROID_HOME to an Android SDK" >&2; exit 1
fi

[ -d "$DIR/.git" ] || git clone "$REPO" "$DIR"
DIR="$(cd "$DIR" && pwd)"
git -C "$DIR" fetch --depth 1 origin "refs/tags/$REF"
git -C "$DIR" checkout --force FETCH_HEAD

FFMPEG_SH="$DIR/buildscripts/scripts/ffmpeg.sh"
GRADLE="$DIR/libmpv/build.gradle.kts"
list=$(IFS=,; echo "${FILTERS[*]}")
# Later options win in FFmpeg's configure: enable the filters back right after upstream disables all of them.
sed -i "s|^\(\s*\)--disable-{muxers,encoders,devices,filters} \\\\|&\n\1--enable-filter=$list \\\\|" "$FFMPEG_SH"
grep -q -- "--enable-filter=$list" "$FFMPEG_SH" || { echo "Could not patch $FFMPEG_SH" >&2; exit 1; }
# Own version, no signing (mavenLocal only), and no JNI build for the ABIs that are not compiled below.
sed -i \
  -e "s|version = \"$UPSTREAM_VERSION\"|version = \"$LIBMPV_VERSION\"|" \
  -e '/signAllPublications()/d' \
  -e 's|^\(\s*\)minSdk = 26|&\n\1ndk { abiFilters += "arm64-v8a" }|' \
  "$GRADLE"
for expected in "$LIBMPV_VERSION" 'abiFilters'; do
  grep -q -- "$expected" "$GRADLE" || { echo "Could not patch $GRADLE ($expected)" >&2; exit 1; }
done

# libmpv.so links mbedTLS and curl (both new in v1.1.0) statically, so their objects have to be position independent.
MBEDTLS_SH="$DIR/buildscripts/scripts/mbedtls.sh"
CURL_SH="$DIR/buildscripts/scripts/curl.sh"
sed -i 's|^make -j$cores no_test$|make -j$cores CFLAGS="-O2 -fPIC" no_test|' "$MBEDTLS_SH"
grep -q -- '-fPIC' "$MBEDTLS_SH" || { echo "Could not patch $MBEDTLS_SH" >&2; exit 1; }
# Releases before v1.1.0 have no curl.
if [ -f "$CURL_SH" ]; then
  sed -i 's|--disable-shared --enable-static|& --with-pic|' "$CURL_SH"
  grep -q -- '--with-pic' "$CURL_SH" || { echo "Could not patch $CURL_SH" >&2; exit 1; }
fi

# Upstream's scripts look for the SDK here.
mkdir -p "$DIR/buildscripts/sdk"
ln -sfn "$ANDROID_HOME" "$DIR/buildscripts/sdk/android-sdk-linux"
(
  cd "$DIR/buildscripts"
  IN_CI=1 ./download.sh
  ./patch.sh
  # Bit-perfect (USB exclusive) output in ao_audiotrack.
  python3 "$SCRIPTS/patch-mpv-usb.py" deps/mpv
  ./build.sh --arch arm64
)

# An unknown filter name is only a warning to configure, so check what was really compiled.
config="$DIR/buildscripts/deps/ffmpeg/_build-arm64/config_components.h"
for filter in "${FILTERS[@]}"; do
  grep -q "^#define CONFIG_${filter^^}_FILTER 1$" "$config" || { echo "Filter $filter is not in the build" >&2; exit 1; }
done

( cd "$DIR" && ./gradlew --no-daemon --no-configuration-cache :libmpv:publishToMavenLocal )
