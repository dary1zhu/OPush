# OPush 伪装模块

This module follows the OPlusZygisk architecture and hooks Android property
reads inside selected app processes through Zygisk. It masks only the OPPO /
OPlus compatibility properties listed in `magisk/defaults/device.conf`.

By default no ordinary app is selected for model spoofing. On OxygenOS with
the official `com.heytap.mcs` provider and no OPush APK (`com.coloros.mcs`),
only the two CN market-region properties in the official provider process are
overridden; ordinary app rules are ignored. When OPush is installed, explicitly
configured app/process rules are enabled instead. `spoof=off` disables both
modes. Unreadable or invalid device-wide package inventory fails closed.

Upgrading clears an exact legacy factory target list only after backing up the
original as `app.conf.legacy-default-v1.0.14.bak` in the configuration directory.
Existing settings, explicit writes and custom/mixed rules are preserved; review
any inherited targets in OPush's target editor. The new default contains no
target rules.

Values are loaded from `/data/adb/opush_zygisk/device.conf`, so the module
can use the exact values extracted from the target factory firmware without
rebuilding the native library. Do not use guessed values for production.

Build from the module root with the included `build.sh`; set
`opush_zygisk_BUILD_ABIS=arm64-v8a` for the connected ARM64 device.

Android installer scripts and configuration files must use LF line endings.
The repository attributes enforce LF on checkout, and `build.sh` normalizes
the staged text files before packaging. Run `sh scripts/test_installer.sh`
to verify KernelSU installation without the optional cut helper and confirm
that existing user configuration is preserved.

Based on MiPushZygisk by magisk317 (GPL-3.0-only). The bundled
zygisk-api bindings by Paskal Sitepu are licensed under 0BSD.
