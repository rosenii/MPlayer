#!/usr/bin/env bash
# Builds quickjs.dll (the native half of quickjs-kt, which runs the MusicFree plugins) for Windows ARM64. The Maven
# artifact only carries an x64 DLL for Windows. Sources come from the same quickjs-kt tag as the Gradle dependency,
# with the flags of its native/CMakeLists.txt, cross-compiled with Zig (QuickJS does not build with MSVC).
# Usage: scripts/build-quickjs-windows-arm64.sh <output-dir>    (needs JAVA_HOME, git and python with pip)
set -euo pipefail
mkdir -p "$1"
OUT="$(cd "$1" && pwd)"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ZIG_VERSION="${ZIG_VERSION:-0.15.2}"
# The DLL has to match the Kotlin side, so the version is read from the dependency itself.
VERSION="$(sed -nE 's/.*io\.github\.dokar3:quickjs-kt:([0-9][^"]*)".*/\1/p' "$ROOT/shared/build.gradle.kts" | head -n 1)"
test -n "$VERSION"
PYTHON="$(command -v python || command -v python3)"
WORK="$(mktemp -d)"

git clone --depth 1 --branch "v$VERSION" https://github.com/dokar3/quickjs-kt.git "$WORK/quickjs-kt"
git -C "$WORK/quickjs-kt" submodule update --init --depth 1
"$PYTHON" -m venv "$WORK/venv"
VENV_PYTHON="$WORK/venv/bin/python"
[[ -x "$VENV_PYTHON" ]] || VENV_PYTHON="$WORK/venv/Scripts/python.exe"
"$VENV_PYTHON" -m pip install --quiet "ziglang==$ZIG_VERSION"

# Windows runners give JAVA_HOME with backslashes. The JNI headers are the same for x64 and ARM64.
JDK="${JAVA_HOME//\\//}"
cd "$WORK/quickjs-kt/quickjs/native"
# Relative paths from here on: Git Bash would otherwise have to translate them for the native compiler.
shopt -s nullglob
"$VENV_PYTHON" -m ziglang cc -target aarch64-windows-gnu -shared -std=gnu99 -O3 -s -fno-sanitize=undefined -Wno-date-time \
  -DNDEBUG -DCONFIG_WIN32 -DCONFIG_BIGNUM "-DCONFIG_VERSION=\"$(tr -d '[:space:]' < quickjs/VERSION)\"" \
  -Iquickjs -Icommon -Ic-vector -Ijni -Ijni/mapping -Iwinpthreads/include \
  "-I$JDK/include" "-I$JDK/include/win32" \
  quickjs/{cutils,dtoa,libregexp,libunicode,quickjs}.c \
  common/{quickjs_version,quickjs_interrupt,quickjs_lock,quickjs_module_import,stack_chk}.c \
  jni/*.c jni/mapping/*.c winpthreads/src/*.c winpthreads/src/*.S \
  quickjs.def -o quickjs.dll

test -s quickjs.dll
cp quickjs.dll "$OUT/quickjs.dll"
{
  for file in ../../LICENSE* quickjs/LICENSE c-vector/LICENSE* winpthreads/COPYING; do
    printf '===== %s =====\n' "${file#../../}"
    cat "$file"
    printf '\n'
  done
} > "$OUT/quickjs-LICENSE.txt"
