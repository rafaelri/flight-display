#!/usr/bin/env bash
# Serve _site/ em http://localhost:${1:-8000}/ (o http.server do Python usa application/wasm para .wasm).
cd "$(dirname "$0")/../_site" && exec python3 -m http.server "${1:-8000}"
