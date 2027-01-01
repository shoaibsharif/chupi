#!/usr/bin/env bash
# Run after :app:assembleRelease. apksigner reads the keystore password from stdin.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${CHUPI_KEYSTORE:?Set CHUPI_KEYSTORE to a private keystore outside this project}"
tools="$ANDROID_HOME/build-tools/36.0.0"
input=app/build/outputs/apk/release/app-release-unsigned.apk
output=../dist/release
name=Chupi-arm64.apk
mkdir -p "$output"
tmp="$(mktemp -d "$output/.sign.XXXXXXXX")"
trap 'rm -f "$tmp/$name" "$tmp/$name.sha256"; rmdir "$tmp"' EXIT
options=(--ks "$CHUPI_KEYSTORE" --ks-key-alias "${CHUPI_ALIAS:-chupi}" --v4-signing-enabled false)
if [[ -n "${CHUPI_LINEAGE:-}" ]]; then
    # All supported devices can verify the new signer through APK Signature Scheme v3.
    options+=(--lineage "$CHUPI_LINEAGE" --rotation-min-sdk-version 28
              --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true)
fi
"$tools/apksigner" sign "${options[@]}" --out "$tmp/$name" "$input"
"$tools/apksigner" verify --verbose --print-certs "$tmp/$name"
"$tools/zipalign" -c -P 16 4 "$tmp/$name"
(cd "$tmp" && shasum -a 256 "$name" > "$name.sha256")
mv "$tmp/$name" "$tmp/$name.sha256" "$output/"
echo "Verified $output/$name"
