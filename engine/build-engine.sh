#!/bin/bash
# Rebuilds the speech engine (libptts_ffi.so) for all four Android CPU types and puts it in
# app/src/main/jniLibs. You only need this if you change the engine: the repo already has it.
#
# Needs: git, Rust (rustup), cargo-ndk (`cargo install cargo-ndk`) and the Android NDK
# (set ANDROID_NDK_HOME). Run from anywhere: bash engine/build-engine.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
repo="$(dirname "$here")"
work="$here/xn-ptts"

# Gradium's Phonon runtime, at the version this app was made with (0.8.5).
UPSTREAM=https://github.com/gradium-ai/xn-ptts.git
COMMIT=8ca8cb0
if [ ! -d "$work" ]; then
    git clone --quiet "$UPSTREAM" "$work"
fi
cd "$work"
git checkout --quiet --force "$COMMIT"
git apply "$here/ptts-ffi.patch"   # adds ptts_set_condition (speaking rate)

# Strip symbols but keep the exported ptts_* functions; 16 KB pages for Android 15+.
# --remap-path-prefix keeps the builder's folder names (and so user name) out of the library.
# The flags go in CARGO_ENCODED_RUSTFLAGS (separated by 0x1f) so folders with spaces work.
flags() {
    local f=(-C strip=symbols -C link-arg=-Wl,-z,max-page-size=16384
        "--remap-path-prefix=$(native "$(cargo_home)/registry/src")=/cargo"
        "--remap-path-prefix=$(native "$work")=/xn-ptts" "$@")
    local IFS=$'\x1f'
    echo "${f[*]}"
}
cargo_home() { echo "${CARGO_HOME:-$HOME/.cargo}"; }
# The path as the compiler sees it (C:\... in Git Bash on Windows).
native() { if command -v cygpath >/dev/null; then cygpath -w "$1"; else echo "$1"; fi; }
unset RUSTFLAGS CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS \
    CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS CARGO_TARGET_I686_LINUX_ANDROID_RUSTFLAGS

rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android >/dev/null
out="$repo/app/src/main/jniLibs"
rm -rf "$out"
build() {  # abi, then extra compiler flags
    local abi=$1; shift
    CARGO_ENCODED_RUSTFLAGS="$(flags "$@")" cargo ndk -t "$abi" -o "$out" build --release -p ptts-ffi
}
# arm64 uses the int8 dot-product and fp16 instructions (ARMv8.2, about every phone since 2019).
build arm64-v8a -C target-cpu=generic -C target-feature=+dotprod,+fp16
build armeabi-v7a
build x86_64 -C target-cpu=x86-64
build x86
git checkout --quiet --force "$COMMIT"   # leave the clone clean
ls -la "$out"/*/libptts_ffi.so
