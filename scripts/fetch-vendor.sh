#!/usr/bin/env bash
# Baixa os arquivos de terceiros que servimos nós mesmos e confere contra SHA256SUMS.
# Se um SHA256SUMS não existir, ele é criado (primeira vendorização); depois passa a ser a referência.
set -euo pipefail
cd "$(dirname "$0")/../vendor"

fetch() { # dir url [nome]
    local dir=$1 url=$2 name=${3:-$(basename "$2")}
    curl -fsSL -o "$dir/$name" "$url"
}

# O compilador (compiler.wasm etc.) é compilado do código-fonte: veja scripts/build-teavm-javac.sh.
fetch teavm-javac https://raw.githubusercontent.com/konsoletyper/teavm/master/LICENSE
( cd teavm-javac && sha256sum -c --quiet SHA256SUMS )

fetch jetbrains-mono https://cdn.jsdelivr.net/npm/@fontsource/jetbrains-mono@5.3.1/files/jetbrains-mono-latin-700-normal.woff2 JetBrainsMono-Bold.woff2
fetch jetbrains-mono https://raw.githubusercontent.com/JetBrains/JetBrainsMono/v2.304/OFL.txt

for dir in jetbrains-mono; do
    ( cd "$dir"
      if [ -f SHA256SUMS ]; then
          sha256sum -c --quiet SHA256SUMS
      else
          sha256sum $(ls | grep -v -e SHA256SUMS -e SOURCE.md) > SHA256SUMS
          echo "created $dir/SHA256SUMS"
      fi )
done
echo "vendor files OK"
