#!/usr/bin/env bash
# Voice input: tinyasr (Apache-2.0, https://github.com/dkaraush/tinyasr) built as libkitsuasr.so.
#   ANDROID_NDK=/path/to/ndk native/asr.sh        Android, into native/out/<abi>/
#   JAVA_HOME=/path/to/jdk native/asr.sh host     this computer, for tests/cat/kitsune/tube/AsrTest.java
# Needs cargo. The models are fetched by build.py, not here.
set -euo pipefail

TINYASR=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
API=31

here=$(cd "$(dirname "$0")" && pwd)
src="$here/work-asr"
out="$here/out"
if [ ! -f "$src/Cargo.toml" ]; then
    rm -rf "$src"
    git init -q "$src"
    git -C "$src" remote add origin https://github.com/dkaraush/tinyasr
    # only the source: the repository holds every model, over a gigabyte
    git -C "$src" sparse-checkout set src include
    git -C "$src" fetch -q --depth 1 --filter=blob:none origin "$TINYASR"
    git -C "$src" checkout -q FETCH_HEAD
fi
export CARGO_TARGET_DIR="$src/target"

build() { # rust target, compiler and flags..., then the output folder last
    local triple=$1 dir=${!#}
    shift
    cargo build -q --release --features c-api --target "$triple" --manifest-path "$src/Cargo.toml"
    mkdir -p "$dir"
    "${@:1:$#-1}" -O2 -fPIC -shared -I"$src/include" "$here/asr.c" "$CARGO_TARGET_DIR/$triple/release/libtinyasr.a" \
        -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384 -lm -ldl -o "$dir/libkitsuasr.so"
}

if [ "${1:-}" = host ]; then
    build x86_64-unknown-linux-gnu cc -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -lpthread "$out/host"
else
    : "${ANDROID_NDK:?set ANDROID_NDK}"
    bin=$(echo "$ANDROID_NDK"/toolchains/llvm/prebuilt/*/bin)
    rustup target add aarch64-linux-android armv7-linux-androideabi
    build aarch64-linux-android "$bin/clang" --target=aarch64-linux-android$API "$out/arm64-v8a"
    build armv7-linux-androideabi "$bin/clang" --target=armv7a-linux-androideabi$API "$out/armeabi-v7a"
    "$bin/llvm-strip" "$out"/*/libkitsuasr.so
fi
ls -l "$out"/*/libkitsuasr.so
