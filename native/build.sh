#!/usr/bin/env bash
# The two native parts of "ByeDPI", built with the Android NDK (run on GitHub Actions).
#   ANDROID_NDK=/path/to/ndk native/build.sh
# Output: native/out/<abi>/libbyedpi.so (a program, run as a child process) and
#         native/out/<abi>/libhev-socks5-tunnel.so (a JNI library for cat.kitsune.tube.Tun).
# ByeDPI and hev-socks5-tunnel are MIT, lwIP is BSD-3-Clause; see NOTICE.md.
set -euo pipefail

BYEDPI=7efde1b1296eaaa187b70e951894dde17527489c   # v0.17.3
TUNNEL=74a76b9eca60f34b72f333f8664d353a0c9adf20   # 2.21.0
ABIS="arm64-v8a armeabi-v7a"
API=31

here=$(cd "$(dirname "$0")" && pwd)
work="$here/work"
out="$here/out"
: "${ANDROID_NDK:?set ANDROID_NDK}"
rm -rf "$work" "$out"
mkdir -p "$work" "$out"

fetch() { # folder url commit
    git init -q "$1"
    git -C "$1" remote add origin "$2"
    git -C "$1" fetch -q --depth 1 origin "$3"
    git -C "$1" checkout -q FETCH_HEAD
}

fetch "$work/byedpi" https://github.com/hufrea/byedpi "$BYEDPI"
fetch "$work/jni" https://github.com/heiher/hev-socks5-tunnel "$TUNNEL"
git -C "$work/jni" submodule update -q --init --recursive --depth 1

# KitsuTube's one change to ByeDPI: datagrams to port 443 (QUIC) are not passed on, so that
# YouTube falls back to TCP, where the bypass works.
python3 - "$work/byedpi/proxy.c" <<'PY'
import sys
path = sys.argv[1]
text = open(path, encoding="utf-8").read()
after = 'LOG(LOG_E, "udp parse error\\n");\n                return -1;\n            }\n'
assert text.count(after) == 1, "proxy.c changed: the QUIC patch does not apply"
text = text.replace(after, after + '            /* KitsuTube: no QUIC */\n'
                    '            if (addr.in.sin_port == htons(443)) {\n                continue;\n            }\n')
open(path, "w", encoding="utf-8").write(text)
PY

# the same source for this computer, for the tests (tests/cat/kitsune/tube/ByeDpiTest.java)
mkdir -p "$out/host"
(cd "$work/byedpi" && cc -D_DEFAULT_SOURCE -I. -std=c99 -O2 -w \
    packets.c main.c conev.c proxy.c desync.c mpool.c extend.c -o "$out/host/byedpi")

bin=$(echo "$ANDROID_NDK"/toolchains/llvm/prebuilt/*/bin)
for abi in $ABIS; do
    case $abi in
        arm64-v8a) target=aarch64-linux-android ;;
        armeabi-v7a) target=armv7a-linux-androideabi ;;
    esac
    mkdir -p "$out/$abi"
    (cd "$work/byedpi" && "$bin/clang" --target=$target$API -D_DEFAULT_SOURCE -I. -std=c99 -O2 -fPIE -pie \
        -Wno-unused -Wno-unused-parameter -Wl,-z,max-page-size=16384 \
        packets.c main.c conev.c proxy.c desync.c mpool.c extend.c -o "$out/$abi/libbyedpi.so")
    "$bin/llvm-strip" "$out/$abi/libbyedpi.so"
done

"$ANDROID_NDK/ndk-build" -C "$work" -j"$(nproc)" \
    NDK_PROJECT_PATH="$work" APP_BUILD_SCRIPT="$work/jni/Android.mk" NDK_APPLICATION_MK="$work/jni/Application.mk" \
    APP_ABI="$ABIS" APP_PLATFORM=android-$API APP_MODULES=hev-socks5-tunnel \
    APP_CFLAGS="-O3 -DPKGNAME=cat/kitsune/tube -DCLSNAME=Tun"
for abi in $ABIS; do
    cp "$work/libs/$abi/libhev-socks5-tunnel.so" "$out/$abi/"
done
ls -l "$out"/*
