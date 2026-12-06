#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/deps
jar=build/deps/zxing-core-3.5.3.jar
sha=8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82
verify(){ printf '%s  %s\n' "$sha" "$1" | sha256sum -c --status - >/dev/null 2>&1; }
# Standard output is used as a path by callers; keep checksum diagnostics out of it.
if [[ ! -f "$jar" ]] || ! verify "$jar"; then
    tmp=$(mktemp build/deps/zxing.XXXXXX)
    trap 'rm -f "$tmp"' EXIT
    curl --fail --silent --show-error --retry 2 --proto '=https' \
        https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar -o "$tmp"
    verify "$tmp" || { echo "ZXing checksum mismatch" >&2; exit 1; }
    mv "$tmp" "$jar"
fi
printf '%s\n' "$PWD/$jar"
