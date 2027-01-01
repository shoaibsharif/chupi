#!/usr/bin/env bash
set -euo pipefail
assets="${1:?Pass a destination directory for the TinyASR models}"
models=0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239
mkdir -p "$assets"
while read -r digest name; do
    file="$assets/$name"
    if [[ ! -f "$file" ]] || ! echo "$digest  $file" | shasum -a 256 -c - >/dev/null; then
        curl --retry 3 -fL "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$models/models/$name" -o "$file.tmp"
        echo "$digest  $file.tmp" | shasum -a 256 -c -
        mv "$file.tmp" "$file"
    fi
done < "$(dirname "$0")/models.sha256"
