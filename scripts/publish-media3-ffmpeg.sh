#!/usr/bin/env bash
# Builds Media3's FFmpeg audio decoder extension (decoder_ffmpeg) from the Media3 source and publishes it to
# ~/.m2 (mavenLocal) as androidx.media3:media3-decoder-ffmpeg:<MEDIA3_REF>, matching `media3` in
# gradle/libs.versions.toml. The extension is not on Maven, and Media3's own audio decoding on phones lacks
# AC3 / E-AC3 / DTS / TrueHD, which is what makes many 4K files play without sound.
#
# Usage: scripts/publish-media3-ffmpeg.sh [work-dir]      (default ./media3-ffmpeg-src)
#   MEDIA3_REF   Media3 tag to build (default: the `media3` version in gradle/libs.versions.toml)
#   FFMPEG_REF   FFmpeg branch/tag (default: release/6.0, the one Media3's README builds against)
#   ANDROID_NDK_HOME / ANDROID_NDK_ROOT must point to an NDK (r26+ recommended); API level 24 = minSdk.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIR="${1:-media3-ffmpeg-src}"
REF="${MEDIA3_REF:-$(sed -nE 's/^media3 = "(.*)"/\1/p' "$ROOT/gradle/libs.versions.toml")}"
FFMPEG_REF="${FFMPEG_REF:-release/6.0}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
API=24
# Only the codecs phones' MediaCodec commonly lacks (Dolby / DTS). AAC, MP3, FLAC, Opus, Vorbis are decoded by
# Android itself on every device, so they stay out to keep the native library (and the APK) small.
DECODERS=(ac3 eac3 dca mlp truehd)

if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  echo "Set ANDROID_NDK_HOME to an installed NDK (sdkmanager \"ndk;27.2.12479018\")" >&2; exit 1
fi

if [ ! -d "$DIR/.git" ]; then
  git clone --filter=blob:none https://github.com/androidx/media.git "$DIR"
fi
git -C "$DIR" fetch --depth 1 origin "refs/tags/$REF:refs/tags/$REF"
git -C "$DIR" checkout --force "tags/$REF"
echo "Media3 $REF: $(git -C "$DIR" rev-parse HEAD)"

# decoder_ffmpeg is not set up for publishing upstream; enable the same plugin the other modules use.
# (Media3Modules.kt already registers its artifactId, media3-decoder-ffmpeg.)
BUILD_FILE="$DIR/libraries/decoder_ffmpeg/build.gradle.kts"
if ! grep -q 'media3.publish' "$BUILD_FILE"; then
  sed -i 's|^plugins { id("media3.android-library") }|plugins {\n  id("media3.android-library")\n  id("media3.publish")\n}|' "$BUILD_FILE"
fi
grep -q 'media3.publish' "$BUILD_FILE" || { echo "Could not enable publishing in $BUILD_FILE" >&2; exit 1; }

MODULE="$(cd "$DIR" && pwd)/libraries/decoder_ffmpeg/src/main"
JNI="$MODULE/jni"
if [ ! -d "$JNI/ffmpeg/.git" ]; then
  rm -rf "$JNI/ffmpeg"
  git clone --depth 1 --branch "$FFMPEG_REF" https://github.com/FFmpeg/FFmpeg.git "$JNI/ffmpeg"
fi

( cd "$JNI" && ./build_ffmpeg.sh "$MODULE" "$NDK" linux-x86_64 "$API" "${DECODERS[@]}" )

chmod +x "$DIR/gradlew"
# Maven Central answers 429 (Too Many Requests) to CI runners now and then; retry a few times with a pause.
for attempt in 1 2 3 4; do
  if ( cd "$DIR" && ANDROID_NDK_HOME="$NDK" ./gradlew --no-daemon --no-configuration-cache --stacktrace \
      :lib-decoder-ffmpeg:publishToMavenLocal ); then
    exit 0
  fi
  echo "Gradle attempt $attempt failed" >&2
  [ "$attempt" -lt 4 ] && sleep $((attempt * 45))
done
echo "Publishing media3-decoder-ffmpeg failed after 4 attempts" >&2
exit 1
