#!/system/bin/sh

# OPlusCut is enabled only when the stock Xiaomi Service Framework directory
# and at least one APK are present. Do not infer the decision from mutable
# device or ROM properties: users and custom ROMs may spoof those values.

OPlusCut_has_stock_xmsf() {
  OPlusCut_target="${1:-/product/app/split-XiaomiServiceFrameworkCN}"

  [ -d "$OPlusCut_target" ] || return 1
  find "$OPlusCut_target" -maxdepth 1 -type f -name '*.apk' -print -quit 2>/dev/null \
    | grep -q .
}

OPlusCut_state_is_enabled() {
  [ -f "$1" ] \
    && grep -F -x -q enabled "$1"
}

OPlusCut_state_is_disabled() {
  [ -f "$1" ] \
    && grep -F -x -q disabled "$1"
}

OPlusCut_has_replace_marker() {
  OPlusCut_module_path="$1"

  [ -f "$OPlusCut_module_path/system/product/app/split-XiaomiServiceFrameworkCN/.replace" ] \
    || [ -f "$OPlusCut_module_path/product/app/split-XiaomiServiceFrameworkCN/.replace" ]
}

OPlusCut_has_kernelsu_metamodule() {
  OPlusCut_metamodule_path="${1:-/data/adb/metamodule}"

  [ -e "$OPlusCut_metamodule_path" ] || [ -L "$OPlusCut_metamodule_path" ]
}

OPlusCut_cleanup_nested_product() {
  OPlusCut_content_root="${1:-/data/adb/metamodule/mnt/opush_zygisk}"
  OPlusCut_nested_product="$OPlusCut_content_root/product/product"

  [ -d "$OPlusCut_nested_product" ] || return 0
  rm -rf "$OPlusCut_nested_product"
}

# Pre-mark the replacement target inside a metamodule image root.
#
# Only metamodules that relocate module content into a mounted image (such as
# meta-overlayfs) expose /data/adb/metamodule/mnt/<module>. Metamodules that
# mount module directories in place (such as meta-magic_mount-rs) have no such
# root; for them the REPLACE marker applied by the installer's mark_replace is
# the only mechanism and pre-marking must not be treated as a failure.
#
# Return codes:
#   0 - image root present and the target was marked opaque
#   1 - image root present but marking failed (broken xattr support)
#   2 - no image root: in-place metamodule, nothing to pre-mark
OPlusCut_mark_image_replace() {
  OPlusCut_content_root="${1:-/data/adb/metamodule/mnt/opush_zygisk}"
  OPlusCut_image_target="$OPlusCut_content_root/product/app/split-XiaomiServiceFrameworkCN"

  [ -d "$OPlusCut_content_root" ] || return 2
  mkdir -p "$OPlusCut_image_target" || return 1
  command -v setfattr >/dev/null 2>&1 || return 1
  setfattr -n trusted.overlay.opaque -v y "$OPlusCut_image_target"
}

OPlusCut_should_enable_with_state() {
  OPlusCut_previous_replace="${3:-false}"

  # Preserve an explicit previous decision during module updates. The old
  # replacement may make the real product path temporarily invisible.
  if OPlusCut_state_is_enabled "${2:-/data/adb/opush_zygisk/OPlusCut.state}"; then
    return 0
  fi
  if OPlusCut_state_is_disabled "${2:-/data/adb/opush_zygisk/OPlusCut.state}"; then
    return 1
  fi

  # Releases before persistent state recorded the decision in the module's
  # .replace marker. The installer captures that marker before replacing the
  # old module directory.
  if [ "$OPlusCut_previous_replace" = "true" ]; then
    return 0
  fi

  OPlusCut_has_stock_xmsf "${1:-/product/app/split-XiaomiServiceFrameworkCN}"
}

OPlusCut_save_state() {
  OPlusCut_state_file="$1"
  OPlusCut_state="$2"
  case "$OPlusCut_state_file" in
    */*) OPlusCut_state_dir="${OPlusCut_state_file%/*}" ;;
    *) OPlusCut_state_dir=. ;;
  esac
  OPlusCut_tmp_file="$OPlusCut_state_file.tmp.$$"

  mkdir -p "$OPlusCut_state_dir" || return 1
  printf '%s\n' "$OPlusCut_state" > "$OPlusCut_tmp_file" || return 1
  chmod 600 "$OPlusCut_tmp_file" 2>/dev/null || true
  mv -f "$OPlusCut_tmp_file" "$OPlusCut_state_file"
}

OPlusCut_should_enable() {
  OPlusCut_has_stock_xmsf "${1:-/product/app/split-XiaomiServiceFrameworkCN}"
}

# ---------------------------------------------------------------------------
# Installer mode selection and safety gates
# ---------------------------------------------------------------------------

# True when SystemUI runs inside the android.uid.system (uid 1000) shared user.
# On such ROMs (older MIUI/HyperOS ports) hiding the platform-signed stock XMSF
# can flip the shared user's seinfo base to "default", which has no
# seapp_contexts ":complete" entry and makes zygote abort SystemUI forks.
OPlusCut_systemui_shared_uid1000() {
  OPlusCut_pkg_list="${1:-/data/system/packages.list}"
  [ -r "$OPlusCut_pkg_list" ] || return 1
  OPlusCut_systemui_uid=$(awk '$1 == "com.android.systemui" { print $2; exit }' "$OPlusCut_pkg_list" 2>/dev/null)
  [ "$OPlusCut_systemui_uid" = "1000" ]
}

# Read the spoof master switch from app.conf. Absent line defaults to on; the
# XMSF marker prop (mipush.zygisk.enabled) is handled separately and stays on.
OPlusCut_read_spoof_state() {
  OPlusCut_conf="${1:?}"
  [ -f "$OPlusCut_conf" ] || { echo on; return; }
  OPlusCut_spoof=$(grep -E '^[[:space:]]*spoof[[:space:]]*=' "$OPlusCut_conf" | tail -n 1 | cut -d= -f2 | tr -d '[:space:]')
  [ "$OPlusCut_spoof" = off ] && { echo off; return; }
  echo on
}

# Patch the spoof= master switch into app.conf without touching package lines.
OPlusCut_write_spoof_state() {
  OPlusCut_conf="${1:?}"
  OPlusCut_spoof="${2:-on}"
  [ "$OPlusCut_spoof" = on ] || OPlusCut_spoof=off
  if [ ! -f "$OPlusCut_conf" ]; then
    mkdir -p "${OPlusCut_conf%/*}" 2>/dev/null || true
    printf '# OPush 伪装模块 config\nspoof=%s\n' "$OPlusCut_spoof" > "$OPlusCut_conf" || return 1
    chmod 600 "$OPlusCut_conf" 2>/dev/null || true
    return 0
  fi
  if grep -qE '^[[:space:]]*spoof[[:space:]]*=' "$OPlusCut_conf"; then
    sed -i.bak "s|^[[:space:]]*spoof[[:space:]]*=.*|spoof=$OPlusCut_spoof|" "$OPlusCut_conf" \
      && rm -f "$OPlusCut_conf.bak" || return 1
  else
    printf 'spoof=%s\n' "$OPlusCut_spoof" >> "$OPlusCut_conf" || return 1
  fi
  chmod 600 "$OPlusCut_conf" 2>/dev/null || true
  return 0
}

# Default install mode from persisted decisions: both|cut|spoof.
OPlusCut_default_mode() {
  if OPlusCut_state_is_enabled "${1:-}"; then
    OPlusCut_spoof=$(OPlusCut_read_spoof_state "${2:-}")
    [ "$OPlusCut_spoof" = off ] && { echo cut; return; }
    echo both
    return
  fi
  if OPlusCut_state_is_disabled "${1:-}"; then
    echo spoof
    return
  fi
  echo both
}

OPlusCut_ui_print() {
  if command -v ui_print >/dev/null 2>&1; then
    ui_print "$1"
  else
    echo "$1"
  fi
}

# Wait for a volume key press, following the canonical Volume-Key-Selector
# pattern (Magisk-Modules-Repo/HideNavBar): getevent runs in the background
# writing to a file, the caller polls the file every 0.5s. This keeps the
# installer stdout free and never blocks on a pipe. Returns 0 = Vol+,
# 1 = Vol-, 2 = timeout or no input device (blind install).
# Start the volume-key listener for the whole install (90s). Keys pressed
# while extraction/UI lag is still running must be captured too: KSU install
# output is delayed and reordered, so the user cannot see when a prompt
# window opens - listening must start before anything else.
OPlusCut_start_listener() {
  OPlusCut_EVFILE=''
  command -v getevent >/dev/null 2>&1 || { OPlusCut_ui_print "- ! getevent 不可用 unavailable"; return 1; }
  command -v timeout >/dev/null 2>&1 || { OPlusCut_ui_print "- ! timeout 不可用 unavailable"; return 1; }
  local OPlusCut_cand
  for OPlusCut_cand in "${TMPDIR:-}" /data/local/tmp /data/adb/opush_zygisk /tmp; do
    [ -n "$OPlusCut_cand" ] || continue
    if : > "$OPlusCut_cand/OPlusCut_events" 2>/dev/null; then
      OPlusCut_EVFILE="$OPlusCut_cand/OPlusCut_events"
      break
    fi
  done
  [ -n "$OPlusCut_EVFILE" ] || { OPlusCut_ui_print "- ! 无可写事件文件 no writable events file"; return 1; }
  : > "$OPlusCut_EVFILE"
  # Stream the whole window (no -c 1: a stray first event must not end the
  # listener before the volume key arrives).
  # -s KILL: after the install ends the installer cgroup freezes the orphaned
  # listener; a plain SIGTERM is queued but never delivered, so getevent
  # lingered forever. SIGKILL works on frozen processes.
  timeout -s KILL 90 getevent -lq > "$OPlusCut_EVFILE" 2>&1 &
  return 0
}

# Count DOWN occurrences of a key pattern in the event stream. The running
# getevent holds the file open with its own write offset, so truncating the
# file between questions corrupts the stream (new events land after a NUL
# hole). Questions instead diff occurrence counts.
OPlusCut_count_keys() {
  local n
  n=$(grep -c "$1" "${OPlusCut_EVFILE:-}" 2>/dev/null)
  [ -n "$n" ] || n=0
  echo "$n"
}

# Wait up to $1 seconds for the next volume key in the stream.
# Returns 0 = Vol+, 1 = Vol-, 2 = nothing captured.
OPlusCut_take_key() {
  [ -n "${OPlusCut_EVFILE:-}" ] || return 2
  local base_up="${OPlusCut_BASE_UP:-0}" base_down="${OPlusCut_BASE_DOWN:-0}"
  local count=0 up down
  while [ $count -lt $(($1 * 2)) ]; do
    sleep 0.5
    count=$((count + 1))
    up=$(OPlusCut_count_keys 'KEY_VOLUMEUP *DOWN')
    down=$(OPlusCut_count_keys 'KEY_VOLUMEDOWN *DOWN')
    [ "$up" -gt "$base_up" ] && return 0
    [ "$down" -gt "$base_down" ] && return 1
  done
  local OPlusCut_debug_n
  OPlusCut_debug_n=$(wc -l < "${OPlusCut_EVFILE:-}" 2>/dev/null || echo '?')
  OPlusCut_ui_print "- ! debug: 未捕获按键 events_lines=$OPlusCut_debug_n"
  return 2
}

# Yes/no prompt. Timeout defaults to NO so unattended installs stay safe.
OPlusCut_confirm() {
  OPlusCut_BASE_UP=$(OPlusCut_count_keys 'KEY_VOLUMEUP *DOWN')
  OPlusCut_BASE_DOWN=$(OPlusCut_count_keys 'KEY_VOLUMEDOWN *DOWN')
  OPlusCut_ui_print "- 音量+ Vol+ = 是 YES"
  OPlusCut_ui_print "- 音量- Vol- = 否 NO"
  OPlusCut_ui_print "- 超时 timeout ${1:-10}s = NO"
  OPlusCut_take_key "${1:-10}"
  [ "$?" = 0 ]
}

# Interactive install mode picker. Sets the global MIPUSH_SELECTED_MODE to
# cut|spoof|both. KSU install output is not reliably visible while the
# installer blocks (the metamodule delays/reorders customize.sh output), so
# the prompts are two blind yes/no questions with direct key mapping instead
# of a cycling menu:
#   Q1 enable OPlusCut?  Q2 enable device spoof?
#   Vol+ = yes, Vol- = no; no key within the window keeps the question's
#   default, which mirrors the previous install's persisted decision.
# /data/adb/opush_zygisk/install_mode (cut|spoof|both) overrides both
# prompts and skips the interaction entirely.
OPlusCut_choose_mode() {
  MIPUSH_SELECTED_MODE=both
  local OPlusCut_mode_file="${1%/*}/install_mode"
  if [ -f "$OPlusCut_mode_file" ]; then
    local OPlusCut_preset
    OPlusCut_preset=$(cat "$OPlusCut_mode_file" 2>/dev/null)
    case "$OPlusCut_preset" in
      cut|spoof|both)
        MIPUSH_SELECTED_MODE=$OPlusCut_preset
        OPlusCut_ui_print "- 预置模式 preset install_mode: $MIPUSH_SELECTED_MODE"
        return 0
        ;;
    esac
  fi

  local OPlusCut_cut=yes OPlusCut_spoof=yes
  if OPlusCut_state_is_disabled "${1:-}"; then
    OPlusCut_cut=no
  fi
  if [ "$(OPlusCut_read_spoof_state "${2:-}")" = off ]; then
    OPlusCut_spoof=no
  fi

  OPlusCut_ui_print "- ========= 模式选择 mode ========="

  OPlusCut_ui_print "- Q1: 启用精简 OPlusCut?"
  OPlusCut_ui_print "-  (隐藏 stock XMSF)"
  OPlusCut_ui_print "- 音量+ Vol+ = 是 YES"
  OPlusCut_ui_print "- 音量- Vol- = 否 NO"
  OPlusCut_ui_print "- 无按键 no key = $OPlusCut_cut"
  OPlusCut_ui_print "- (8s)"
  OPlusCut_BASE_UP=0
  OPlusCut_BASE_DOWN=0
  # take_key returns 0 (Vol+) / 1 (Vol-) / 2 (timeout). A plain `cmd || key=$?`
  # only captures non-zero returns, so a detected Vol+ silently fell back to
  # the question default. Capture all three return codes explicitly.
  if OPlusCut_take_key 8; then
    OPlusCut_key=0
  else
    OPlusCut_key=$?
  fi
  [ "$OPlusCut_key" = 1 ] && OPlusCut_cut=no
  [ "$OPlusCut_key" = 0 ] && OPlusCut_cut=yes
  # Q2 diffs against the counts as of now: only NEW presses count.
  OPlusCut_BASE_UP=$(OPlusCut_count_keys 'KEY_VOLUMEUP *DOWN')
  OPlusCut_BASE_DOWN=$(OPlusCut_count_keys 'KEY_VOLUMEDOWN *DOWN')
  OPlusCut_ui_print "- -> OPlusCut: $OPlusCut_cut"

  OPlusCut_ui_print "- Q2: 启用伪装 device spoof?"
  OPlusCut_ui_print "- 音量+ Vol+ = 是 YES"
  OPlusCut_ui_print "- 音量- Vol- = 否 NO"
  OPlusCut_ui_print "- 无按键 no key = $OPlusCut_spoof"
  OPlusCut_ui_print "- (8s)"
  # take_key returns 0 (Vol+) / 1 (Vol-) / 2 (timeout). A plain `cmd || key=$?`
  # only captures non-zero returns, so a detected Vol+ silently fell back to
  # the question default. Capture all three return codes explicitly.
  if OPlusCut_take_key 8; then
    OPlusCut_key=0
  else
    OPlusCut_key=$?
  fi
  [ "$OPlusCut_key" = 1 ] && OPlusCut_spoof=no
  [ "$OPlusCut_key" = 0 ] && OPlusCut_spoof=yes
  OPlusCut_ui_print "- -> spoof: $OPlusCut_spoof"

  if [ "$OPlusCut_cut" = no ] && [ "$OPlusCut_spoof" = no ]; then
    # Both answers NO = nothing enabled: abort instead of silently installing
    # a module that does nothing (the picker default must not leak through).
    abort "! 精简与伪装均未选择 / both OPlusCut and spoof answered NO - nothing to install. 重刷 reflash 并至少启用一项."
  fi
  if [ "$OPlusCut_cut" = yes ] && [ "$OPlusCut_spoof" = yes ]; then
    MIPUSH_SELECTED_MODE=both
  elif [ "$OPlusCut_cut" = yes ]; then
    MIPUSH_SELECTED_MODE=cut
  elif [ "$OPlusCut_spoof" = yes ]; then
    MIPUSH_SELECTED_MODE=spoof
  fi
  OPlusCut_ui_print "- ========= 结果 result ========="
  OPlusCut_ui_print "- 精简 cut: $OPlusCut_cut"
  OPlusCut_ui_print "- 伪装 spoof: $OPlusCut_spoof"
  OPlusCut_ui_print "- 已选模式 mode: $MIPUSH_SELECTED_MODE"
}
