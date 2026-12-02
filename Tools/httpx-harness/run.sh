#!/bin/sh
# Builds and runs the HTTP long-poll codec harness against the real tgnet
# sources. Same pattern as ../ws-harness: the .cpp is copied into build/ so a
# local include can win over the Android-only one.
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JNI="$ROOT/TMessagesProj/jni/tgnet"
rm -rf build && mkdir -p build
cp "$JNI/httpx.cpp" "$JNI/httpx.h" build/
clang++ -std=c++17 -O1 -g -Wall -Wextra -Wno-unused-parameter \
  -Ibuild \
  harness.cpp build/httpx.cpp \
  -o httpx-harness
./httpx-harness
