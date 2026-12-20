#!/bin/sh
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TMP_DIR=$(mktemp -d)
trap 'rm -rf "$TMP_DIR"' EXIT HUP INT TERM

MODPATH=$TMP_DIR/module
mkdir -p "$MODPATH"
cp -R "$ROOT/magisk/." "$MODPATH/"
sed "s|^CONFIG_DIR=.*$|CONFIG_DIR=$TMP_DIR/config|" \
    "$ROOT/magisk/customize.sh" > "$TMP_DIR/customize.sh"

KSU=true
ui_print() { echo "$*"; }
abort() { echo "$*" >&2; exit 1; }

. "$TMP_DIR/customize.sh"
[ "$MODE" = spoof ]
[ -z "$REPLACE" ]
[ -z "$(find "$MODPATH" -name .replace -print)" ]
cmp "$ROOT/magisk/defaults/app.conf" "$CONFIG_FILE"
cmp "$ROOT/magisk/defaults/device.conf" "$DEVICE_CONFIG_FILE"

printf 'profile=oplus\nspoof=off\ncom.example.client\n' > "$CONFIG_FILE"
printf 'ro.oplus.regionmark=TEST\n' > "$DEVICE_CONFIG_FILE"
cp "$CONFIG_FILE" "$TMP_DIR/app.before"
cp "$DEVICE_CONFIG_FILE" "$TMP_DIR/device.before"
. "$TMP_DIR/customize.sh"
cmp "$TMP_DIR/app.before" "$CONFIG_FILE"
cmp "$TMP_DIR/device.before" "$DEVICE_CONFIG_FILE"

echo 'KernelSU property-only installer tests passed'
