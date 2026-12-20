has_zygisk() {
  if command -v magisk >/dev/null 2>&1 &&
      magisk --sqlite "SELECT value FROM settings WHERE key='zygisk';" 2>/dev/null |
      grep -qx 'value=1'; then
    return 0
  fi
  for provider in zygisksu rezygisk zygisk_next; do
    directory="/data/adb/modules/$provider"
    if [ -f "$directory/module.prop" ] && [ ! -e "$directory/disable" ] &&
        [ ! -e "$directory/remove" ]; then
      return 0
    fi
  done
  return 1
}

has_zygisk || abort "! 未检测到已启用的 Zygisk，请先启用 Zygisk 后再安装。"
