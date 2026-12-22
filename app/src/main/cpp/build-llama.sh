#!/usr/bin/env sh
# Builds libdilobra_llama.so for Android ABIs using llama.cpp and Android NDK.
# Requires: ANDROID_NDK_HOME, git, cmake, ninja.
set -eu

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    echo "Set ANDROID_NDK_HOME to your Android NDK path (e.g. \$ANDROID_HOME/ndk/30.0.16248370)." >&2
    exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
LLAMA_DIR="${LLAMA_CPP_DIR:-$SCRIPT_DIR/.llama.cpp}"
OUT_ROOT="$SCRIPT_DIR/../jniLibs"
BUILD_ROOT="$SCRIPT_DIR/.build-llama"

if [ ! -d "$LLAMA_DIR/.git" ]; then
    git clone --depth 1 https://github.com/ggml-org/llama.cpp.git "$LLAMA_DIR"
fi

for ABI in ${ABIS:-arm64-v8a armeabi-v7a x86_64 x86}; do
    echo "Building libdilobra_llama.so for $ABI..."
    cmake -S "$SCRIPT_DIR" -B "$BUILD_ROOT/$ABI" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM=android-28 \
        -DCMAKE_BUILD_TYPE=Release \
        -DLLAMA_CPP_DIR="$LLAMA_DIR"
    cmake --build "$BUILD_ROOT/$ABI" --target dilobra_llama --parallel
    mkdir -p "$OUT_ROOT/$ABI"
    cp "$BUILD_ROOT/$ABI/libdilobra_llama.so" "$OUT_ROOT/$ABI/libdilobra_llama.so"
done

echo "Done. Prebuilt libraries copied to $OUT_ROOT"
