#!/usr/bin/env bash
# Builds the Khronos Vulkan loader (vulkan-1.dll) from a pinned tag. libmpv-2.dll imports it at load time, and Windows
# only has one when a GPU driver installed it (often missing on Windows on ARM, VMs and old GPUs).
# Usage: scripts/build-vulkan-loader.sh <x64|ARM64> <output-dir>
set -euo pipefail
ARCH="$1"
mkdir -p "$2"
OUT="$(cd "$2" && pwd)"
TAG="${VULKAN_TAG:-v1.4.357}"
WORK="$(mktemp -d)"
for repo in Vulkan-Headers Vulkan-Loader; do
  git clone --depth 1 --branch "$TAG" "https://github.com/KhronosGroup/$repo.git" "$WORK/$repo"
done
cmake -S "$WORK/Vulkan-Headers" -B "$WORK/headers-build" -A "$ARCH"
cmake --install "$WORK/headers-build" --prefix "$WORK/prefix"
cmake -S "$WORK/Vulkan-Loader" -B "$WORK/loader-build" -A "$ARCH" -DCMAKE_PREFIX_PATH="$WORK/prefix" -DBUILD_TESTS=OFF
cmake --build "$WORK/loader-build" --config Release --parallel
dll="$(find "$WORK/loader-build" -name vulkan-1.dll | head -n 1)"
test -s "$dll"
cp "$dll" "$OUT/vulkan-1.dll"
cp "$WORK/Vulkan-Loader/LICENSE.txt" "$OUT/vulkan-loader-LICENSE.txt"
