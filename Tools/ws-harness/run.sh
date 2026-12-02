#!/bin/sh
# Builds and runs the ws codec harness against the real tgnet sources.
# The .cpp is copied into build/ so its "NativeByteBuffer.h" resolves to the
# host stub here instead of the Java-backed one next to the original.
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JNI="$ROOT/TMessagesProj/jni/tgnet"
OPENSSL="$(brew --prefix openssl@3)"
rm -rf build && mkdir -p build
cp "$JNI/wsproto.cpp" "$JNI/wsproto.h" build/
cp NativeByteBuffer.h build/
clang++ -std=c++17 -O1 -g \
  -Ibuild -I"$JNI" -I"$OPENSSL/include" \
  harness.cpp build/wsproto.cpp \
  -L"$OPENSSL/lib" -lssl -lcrypto \
  -o ws-harness
./ws-harness
