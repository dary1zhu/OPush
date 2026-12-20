#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
signer="${1:?Pass the Android SDK apksigner.jar path}"
keydir="${ANDROID_CERTS_DIR:-$HOME/.android-certs}"
input=app/build/outputs/apk/release/app-release-unsigned.apk
output=app/build/outputs/signed
version=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["elements"][0]["versionName"])' < "${input%/*}/output-metadata.json")
[[ "$version" =~ ^[0-9][0-9a-zA-Z.+-]*$ ]] || exit 1
mkdir -p "$output"
temporary=$(mktemp "$output/OPush-XXXXXXXX.apk")
trap 'rm -f -- "$temporary"' EXIT
java -jar "$signer" sign --key "$keydir/releasekey.pk8" --cert "$keydir/releasekey.x509.pem" \
    --v4-signing-enabled false --out "$temporary" "$input"
java -jar "$signer" verify --print-certs "$temporary"
filename="OPush-$version.apk"
mv -f -- "$temporary" "$output/$filename"
(cd "$output" && sha256sum "$filename" > "$filename.sha256")
