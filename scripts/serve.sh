#!/usr/bin/env bash
# Serves _site/ on http://localhost:${1:-8000}/ (python's http.server maps .wasm to application/wasm).
cd "$(dirname "$0")/../_site" && exec python3 -m http.server "${1:-8000}"
