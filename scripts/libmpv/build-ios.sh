#!/usr/bin/env bash
# Builds MPV.xcframework (iOS device arm64 + simulator) for MPlayer. LGPL configuration (no enable-gpl).
# mpv and FFmpeg are compiled from source; the other dependencies are MPVKit's prebuilt static libraries,
# pinned by SHA-256 in deps.lock.
#   bash scripts/libmpv/build-ios.sh            full build (macOS + Xcode + Homebrew)
#   bash scripts/libmpv/build-ios.sh --prepare  fetch, verify and patch only
set -euo pipefail

MPVKIT_TAG=1.1.1
MPVKIT_COMMIT=a92e5605ec66108cb9d11ec8e5d9165feba0b255
MPV_DIR=libmpv-v0.42.0
MPV_COMMIT=b0841e8c4d156b8403dc1876c4cbd9011eb583f3
FFMPEG_DIR=FFmpeg-n9.1
FFMPEG_COMMIT=74e4393595cf2b5857f0da925c4e0dd74ea306e5

HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$HERE/../.." && pwd)
WORK="${LIBMPV_WORK:-$ROOT/build/libmpv}"
OUT="$ROOT/iosApp/Frameworks"
SRC="$WORK/MPVKit"
die() { echo "error: $*" >&2; exit 1; }
sha256() { if command -v shasum >/dev/null; then shasum -a 256 "$1"; else sha256sum "$1"; fi | awk '{print $1}'; }

# A half-built tree would be reused by the upstream driver without re-applying patches, so start clean.
rm -rf "$SRC"; mkdir -p "$WORK/downloads" "$OUT"
git -c advice.detachedHead=false clone -q --depth 1 --branch "$MPVKIT_TAG" https://github.com/mpvkit/MPVKit.git "$SRC"
[[ $(git -C "$SRC" rev-parse HEAD) == "$MPVKIT_COMMIT" ]] || die "MPVKit tag $MPVKIT_TAG moved"

while read -r name version hash url; do
  [[ $name == \#* || -z $name ]] && continue
  zip="$WORK/downloads/$name-$version.zip"
  [[ -f $zip && $(sha256 "$zip") == "$hash" ]] || curl -fsSL --retry 3 -o "$zip" "$url"
  [[ $(sha256 "$zip") == "$hash" ]] || die "SHA-256 mismatch: $url"
  # The upstream driver skips its own download and unzip when <name>.zip already exists.
  dir="$SRC/dist/$name-$version"
  mkdir -p "$dir"; cp "$zip" "$dir/$name.zip"; (cd "$dir" && unzip -qo "$name.zip")
done < "$HERE/deps.lock"

# Upstream disables all demuxers and re-enables a list that lacks external PGS (.sup) and VobSub (.idx/.sub).
main="$SRC/Sources/BuildScripts/XCFrameworkBuild/main.swift"
sed 's/"--enable-demuxer=srt",/"--enable-demuxer=srt", "--enable-demuxer=sup", "--enable-demuxer=vobsub",/' "$main" > "$main.new"
mv "$main.new" "$main"
grep -q -- '--enable-demuxer=sup' "$main" || die "could not patch the FFmpeg demuxer list"

if [[ ${1:-} == --prepare ]]; then echo "prepared: $SRC"; exit 0; fi
[[ $(uname) == Darwin ]] || die "the build needs macOS with Xcode"

(cd "$SRC" && make build platform=ios)
DIST="$SRC/dist"
[[ $(git -C "$DIST/$MPV_DIR" rev-parse HEAD) == "$MPV_COMMIT" ]] || die "mpv source is not the pinned commit"
[[ $(git -C "$DIST/$FFMPEG_DIR" rev-parse HEAD) == "$FFMPEG_COMMIT" ]] || die "FFmpeg source is not the pinned commit"
for demuxer in SUP VOBSUB MATROSKA; do
  grep -rq "define CONFIG_${demuxer}_DEMUXER 1" "$DIST/FFmpeg/ios/scratch/arm64" || die "$demuxer demuxer missing"
done

# One static library per platform/arch. smbclient is GPL (and unused: SMB goes through AMSMB2); luajit is macOS only.
merge() { # platform arch output
  local libs=() lib
  while IFS= read -r lib; do libs+=("$lib"); done < <(
    find "$DIST" -path "*/$1/thin/$2/lib/*.a" ! -path "$DIST/libsmbclient*" ! -path "$DIST/libluajit*" | sort)
  [[ ${#libs[@]} -gt 0 ]] || die "no libraries for $1/$2"
  printf '%s\n' "${libs[@]#"$DIST"/}" > "$3.inputs.txt"
  xcrun libtool -static -o "$3" "${libs[@]}"
}
S="$WORK/merged"; rm -rf "$S" "$OUT/MPV.xcframework"; mkdir -p "$S/device" "$S/sim" "$S/include"
merge ios arm64 "$S/device/libMPV.a"
merge isimulator arm64 "$S/sim/arm64.a"
merge isimulator x86_64 "$S/sim/x86_64.a"
xcrun lipo -create "$S/sim/arm64.a" "$S/sim/x86_64.a" -output "$S/sim/libMPV.a"
cp -R "$DIST/libmpv/ios/thin/arm64/include/mpv" "$S/include/"
xcodebuild -create-xcframework \
  -library "$S/device/libMPV.a" -headers "$S/include" \
  -library "$S/sim/libMPV.a" -headers "$S/include" \
  -output "$OUT/MPV.xcframework"

# Link check (device and simulator). The simulator binary is run by the workflow.
FLAGS=(-lc++ -lbz2 -liconv -lexpat -lresolv -lxml2 -lz)
for f in AVFoundation AudioToolbox CoreAudio CoreFoundation CoreGraphics CoreMedia CoreText CoreVideo \
         Foundation IOSurface Metal OpenGLES QuartzCore Security UIKit VideoToolbox; do FLAGS+=(-framework "$f"); done
link() { # sdk triple library output
  xcrun --sdk "$1" clang -target "$2" -I "$S/include" "$HERE/smoke.c" "$3" "${FLAGS[@]}" -o "$4"
}
link iphoneos arm64-apple-ios16.0 "$S/device/libMPV.a" "$WORK/smoke-device"
link iphonesimulator arm64-apple-ios16.0-simulator "$S/sim/libMPV.a" "$WORK/smoke-sim"

for symbol in mpv_create mpv_render_context_create mpv_stream_cb_add_ro; do
  xcrun nm -gU "$S/device/libMPV.a" 2>/dev/null | grep " _$symbol\$" >/dev/null || die "missing symbol $symbol"
done

{
  echo "MPVKit $MPVKIT_TAG $MPVKIT_COMMIT"
  echo "mpv $MPV_COMMIT"
  echo "FFmpeg $FFMPEG_COMMIT"
  xcodebuild -version
  echo; echo "== FFmpeg configuration (ios/arm64)"
  grep -rh "define FFMPEG_CONFIGURATION" "$DIST/FFmpeg/ios/scratch/arm64/config.h"
  echo; echo "== mpv build options (ios/arm64)"
  cat "$DIST/libmpv/ios/scratch/arm64/meson-info/intro-buildoptions.json"
  echo; echo "== enabled components"
  grep -rhE "define CONFIG_[A-Z0-9_]+_(DECODER|DEMUXER|PROTOCOL) 1" "$DIST/FFmpeg/ios/scratch/arm64" | sort -u
  echo; echo "== linked libraries"; cat "$S/device/libMPV.a.inputs.txt"
  echo; echo "== prebuilt inputs"; cat "$HERE/deps.lock"
} > "$OUT/MPV-build-info.txt"
echo "done: $OUT/MPV.xcframework"
