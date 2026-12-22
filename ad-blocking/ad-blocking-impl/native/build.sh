#!/bin/sh
set -eu
cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK root}"
set -- "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*
toolchain=$1
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$PWD/target}"
cargo run --locked --release --example compile
cargo test --locked --release --lib

configure_abi() {
    abi=$1
    triple=$2
    target=$3
    if [ -x "$toolchain/bin/$target" ] && [ -z "${TERMUX_VERSION:-}" ] && [ "$(uname -s)" != Android ]; then
        linker="$toolchain/bin/$target"
    elif [ -n "${TERMUX_VERSION:-}" ] || [ "$(uname -o)" = Android ]; then
        # Termux can use its native clang with the same NDK sysroot and compiler runtime.
        linker="$CARGO_TARGET_DIR/$abi-linker"
        resource=$(echo "$toolchain"/lib/clang/*)
        printf '#!%s\nexec clang -fno-termux-rpath --target=%s --sysroot="%s/sysroot" -resource-dir="%s" -fuse-ld=lld "$@"\n' \
            "$(command -v sh)" "${target%-clang}" "$toolchain" "$resource" > "$linker"
        chmod +x "$linker"
    else
        echo "No NDK linker for $abi" >&2
        exit 1
    fi
    key=$(printf '%s' "$triple" | tr '[:lower:]-' '[:upper:]_')
    export "CARGO_TARGET_${key}_LINKER=$linker"
}
configure_abi arm64-v8a aarch64-linux-android aarch64-linux-android28-clang
configure_abi armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi28-clang
configure_abi x86_64 x86_64-linux-android x86_64-linux-android28-clang
configure_abi x86 i686-linux-android i686-linux-android28-clang
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,--no-undefined"
cargo build --lib --locked --profile android \
    --target aarch64-linux-android --target armv7-linux-androideabi \
    --target x86_64-linux-android --target i686-linux-android
install_abi() {
    mkdir -p "../src/main/jniLibs/$1"
    cp "$CARGO_TARGET_DIR/$2/android/libdilobra_adblock.so" "../src/main/jniLibs/$1/"
}
install_abi arm64-v8a aarch64-linux-android
install_abi armeabi-v7a armv7-linux-androideabi
install_abi x86_64 x86_64-linux-android
install_abi x86 i686-linux-android
python3 notices.py
