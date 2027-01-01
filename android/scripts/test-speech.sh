#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/androidTest/assets
tmp="$(mktemp -d)"
trap 'rm -f "$tmp/speech.aiff" "$tmp/bangla.aiff" app/src/androidTest/assets/speech.raw app/src/androidTest/assets/bangla.raw; rmdir "$tmp"' EXIT
say -v Samantha -r 145 -o "$tmp/speech.aiff" "I would like to meet you at five tomorrow. Please bring some coffee and a book."
ffmpeg -loglevel error -i "$tmp/speech.aiff" -ar 16000 -ac 1 -f s16le app/src/androidTest/assets/speech.raw
say -v Piya -r 140 -o "$tmp/bangla.aiff" "আমি আজ বিকেলে বাজারে যাব। তুমি কি আমার সঙ্গে যাবে? কাল আমরা সবাই মিলে ঢাকা যাব।"
ffmpeg -loglevel error -i "$tmp/bangla.aiff" -ar 16000 -ac 1 -f s16le app/src/androidTest/assets/bangla.raw
./gradlew :app:connectedDebugAndroidTest "$@"
