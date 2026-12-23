#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
signer="${1:?Pass the Android SDK apksigner.jar path}"
aapt="${signer%/*}/../aapt2"
if [[ ! -x "$aapt" && -x "$aapt.exe" ]]; then aapt="$aapt.exe"; fi
readonly expected_cert=90d2e8a129df146eed1966c86e1943d390931e201f437170285f02588930c711
keydir="${ANDROID_CERTS_DIR:-$HOME/.android-certs}"
input=app/build/outputs/apk/release/app-release-unsigned.apk
output=app/build/outputs/signed
version=$(python3 -c '
import json, sys
metadata = json.load(sys.stdin)
element, = metadata["elements"]
if metadata["applicationId"] != "com.coloros.mcs" or element["outputFile"] != "app-release-unsigned.apk":
    sys.exit("Unexpected release package or APK filename")
print(element["versionName"])
' < "${input%/*}/output-metadata.json")
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 1

check_package() {
    local badging
    badging=$("$aapt" dump badging "$1") || return 1
    if [[ "$badging" != "package: name='com.coloros.mcs' versionCode="*" versionName='$version' "* ]]; then
        echo "Expected com.coloros.mcs version $version" >&2
        return 1
    fi
}
check_package "$input"
mkdir -p "$output"
temporary=$(mktemp "$output/OPush-XXXXXXXX.apk")
trap 'rm -f -- "$temporary"' EXIT
java -jar "$signer" sign --key "$keydir/releasekey.pk8" --cert "$keydir/releasekey.x509.pem" \
    --v4-signing-enabled false --out "$temporary" "$input"
check_package "$temporary"
certificates=$(java -jar "$signer" verify --print-certs "$temporary")
digests=$(printf '%s\n' "$certificates" | awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}')
if [[ "$digests" != "$expected_cert" ]]; then
    echo "Unexpected OPush release signing certificate" >&2
    exit 1
fi
filename="OPush-$version.apk"
mv -f -- "$temporary" "$output/$filename"
(cd "$output" && sha256sum "$filename" > "$filename.sha256")
