# OPush 伪装模块

This module follows the OPlusZygisk architecture and hooks Android property
reads inside selected app processes through Zygisk. It masks only the OPPO /
OPlus compatibility properties listed in `magisk/defaults/device.conf`.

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
