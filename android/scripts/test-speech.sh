#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
assets=app/src/androidTest/assets
mkdir -p "$assets"
tmp="$(mktemp -d)"
generated=()
cleanup_samples() {
    for file in "${generated[@]}"; do rm -f "$file"; done
    rm -f "$tmp/sample.aiff"
    rmdir "$tmp"
}
trap cleanup_samples EXIT
speech_sample() {
    local file="$assets/$1.raw"
    if [[ -e "$file" ]]; then echo "Already exists: $file" >&2; exit 1; fi
    say -v "$2" -r "$3" -o "$tmp/sample.aiff" "$4"
    generated+=("$file")
    ffmpeg -nostdin -loglevel error -i "$tmp/sample.aiff" -ar 16000 -ac 1 -f s16le "$file"
}
speech_sample speech Samantha 145 "I would like to meet you at five tomorrow. Please bring some coffee and a book."
speech_sample bangla Piya 140 "আমি আজ বিকেলে বাজারে যাব। তুমি কি আমার সঙ্গে যাবে? কাল আমরা সবাই মিলে ঢাকা যাব।"
# Piya voices the same name differently with these spellings.
speech_sample name-alone Piya 140 "শোআইব"
speech_sample name-sentence Piya 140 "আমার নাম শোআইব।"
speech_sample name-taught Piya 140 "আমার নাম শোয়াইব।"
speech_sample name-negative Piya 140 "আমার নাম সজীব।"
./gradlew :app:connectedDebugAndroidTest "$@"
