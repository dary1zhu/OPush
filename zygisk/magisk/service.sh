#!/system/bin/sh
# Self-heal for OPlusCut. On ROMs where SystemUI shares the android.uid.system
# (uid 1000) shared user with stock XMSF, hiding the platform-signed stock
# package can flip the shared user's seinfo base to "default"; that seinfo has
# no seapp_contexts ":complete" entry and zygote aborts every SystemUI fork.
# After boot, sample SystemUI's persisted seinfo and auto-disable OPlusCut so
# the next boot recovers. Only OPlusCut is rolled back; spoofing stays on.

MODDIR="${0%/*}"
CONFIG_DIR=/data/adb/opush_zygisk
STATE_FILE=$CONFIG_DIR/OPlusCut.state
LOG_FILE=$CONFIG_DIR/OPlusCut_selfheal.log
PACKAGES_LIST=/data/system/packages.list

OPlusCut_systemui_seinfo() {
  awk '$1 == "com.android.systemui" { print $5; exit }' "$PACKAGES_LIST" 2>/dev/null
}

OPlusCut_selfheal() {
  [ "$(cat "$STATE_FILE" 2>/dev/null)" = "enabled" ] || return 0

  OPlusCut_waited=0
  while [ "$(getprop sys.boot_completed 2>/dev/null)" != "1" ]; do
    [ "$OPlusCut_waited" -lt 180 ] || return 0
    sleep 1
    OPlusCut_waited=$((OPlusCut_waited + 1))
  done

  # packages.list is rewritten by PMS after the boot scan; sample twice so an
  # early stale snapshot cannot mask the flip (a missed detection simply retries
  # on the next boot, the state file stays enabled until a flip is observed).
  sleep 15
  OPlusCut_seinfo=$(OPlusCut_systemui_seinfo)
  case "$OPlusCut_seinfo" in default:*) ;; *) sleep 45 ;; esac
  OPlusCut_seinfo=$(OPlusCut_systemui_seinfo)
  case "$OPlusCut_seinfo" in
    default:*) ;;
    *) return 0 ;;
  esac

  printf 'disabled\n' > "$STATE_FILE.tmp" && mv -f "$STATE_FILE.tmp" "$STATE_FILE"
  chmod 600 "$STATE_FILE" 2>/dev/null || true
  {
    echo "$(date '+%Y-%m-%d %H:%M:%S') systemui seinfo='$OPlusCut_seinfo' (default base); OPlusCut disabled for the next boot"
  } >> "$LOG_FILE"
  chmod 600 "$LOG_FILE" 2>/dev/null || true
  cmd notification post -S bigtext -t "OPush 伪装模块" OPlusCut_selfheal \
    "OPlusCut auto-disabled: SystemUI seinfo flipped to default; reboot to recover" \
    >/dev/null 2>&1 || true
}

OPlusCut_selfheal &
