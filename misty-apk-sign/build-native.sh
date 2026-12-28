#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK path}"
NDK=${ANDROID_NDK_HOME:-"$ANDROID_HOME/ndk/27.3.13750724"}
case $(uname -s) in Linux) HOST=linux-x86_64;; Darwin) HOST=darwin-x86_64;; *) echo 'Use build-native.ps1 on Windows.' >&2; exit 1;; esac
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK/toolchains/llvm/prebuilt/$HOST/bin/aarch64-linux-android26-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS='-C link-arg=-Wl,-z,max-page-size=16384'
cd "$ROOT/rust"
cargo test --locked
cargo build --locked --release --target aarch64-linux-android
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
cp target/aarch64-linux-android/release/libfineid_probe.so "$ROOT/app/src/main/jniLibs/arm64-v8a/"
