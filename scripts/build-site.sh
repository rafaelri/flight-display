#!/usr/bin/env bash
# Compila os módulos Java e monta o site estático em _site/.
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -B -q package
rm -rf _site
mkdir -p _site/teavm _site/fonts
cp -r web/. _site/
cp vendor/teavm-javac/compiler.wasm vendor/teavm-javac/compiler.wasm-runtime.js \
   vendor/teavm-javac/compile-classlib-teavm.bin vendor/teavm-javac/runtime-classlib-teavm.bin _site/teavm/
cp vendor/jetbrains-mono/JetBrainsMono-Bold.woff2 _site/fonts/
cp sim/target/sim.jar _site/sim.jar
cp checker/target/checker/checker.js _site/checker.js
# as licenças acompanham os binários e a fonte (web/licenses/index.html aponta para elas)
cp vendor/teavm-javac/LICENSE _site/licenses/TeaVM-Apache-2.0.txt
cp vendor/teavm-javac/openjdk/LICENSE _site/licenses/OpenJDK-LICENSE.txt
cp vendor/teavm-javac/openjdk/ASSEMBLY_EXCEPTION _site/licenses/OpenJDK-ASSEMBLY_EXCEPTION.txt
cp vendor/teavm-javac/openjdk/ADDITIONAL_LICENSE_INFO _site/licenses/OpenJDK-ADDITIONAL_LICENSE_INFO.txt
cp vendor/jetbrains-mono/OFL.txt _site/licenses/JetBrainsMono-OFL.txt
VERSION=$(git rev-parse --short HEAD 2>/dev/null || echo dev)
if [ -n "$(git status --porcelain 2>/dev/null)" ]; then VERSION="$VERSION-$(date +%s)"; fi
sed -i "s/__VERSION__/$VERSION/g" _site/index.html
echo "Site pronto em _site/ (versão $VERSION)"
