#!/usr/bin/env bash
# Rebuilds the vendored in-browser compiler from teavm-javac source (needs JDK 22+, e.g. 25).
# The files hosted on teavm.org/playground are older (June 2025) and can't resolve wait()/notify().
#   usage: JAVA_HOME=/path/to/jdk25 scripts/build-teavm-javac.sh [checkout-dir]
set -euo pipefail
REPO_DIR=$(cd "$(dirname "$0")/.." && pwd)
COMMIT=b89345ad7448692ca06fc5e77dfef96eccdbea88   # 2026-11-22 "Switch to stable TeaVM version" (TeaVM 0.17.0)
SRC=${1:-$HOME/.local/opt/src/teavm-javac}
[ -d "$SRC/.git" ] || git clone https://github.com/konsoletyper/teavm-javac.git "$SRC"
cd "$SRC"
git fetch -q origin && git checkout -q "$COMMIT"
./gradlew -q :compiler:build -x test
OUT="$REPO_DIR/vendor/teavm-javac"
cp compiler/build/generated/teavm/wasm-gc/compiler.wasm compiler/build/generated/teavm/wasm-gc/compiler.wasm-runtime.js \
   compiler/build/classlib/compile-classlib-teavm.bin compiler/build/classlib/runtime-classlib-teavm.bin "$OUT/"
( cd "$OUT" && sha256sum compiler.wasm compiler.wasm-runtime.js compile-classlib-teavm.bin runtime-classlib-teavm.bin LICENSE > SHA256SUMS )
echo "vendor/teavm-javac rebuilt from $COMMIT"
