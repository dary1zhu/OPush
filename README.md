# OPush

OPush 是面向 Android 12 及以上系统的 OPPO 推送兼容服务。它为接入 OPPO Push SDK 的应用提供注册、长连接和通知展示，可在控制台查看接入状态和运行日志。

## 构建条件

使用 JDK 17、Android SDK 37、Build Tools 36.1.0 和 NDK 27.3.13750724。应用包名为 `com.coloros.mcs`。如果设备已安装同包名服务，请先核对签名与版本码。

完整在线功能依赖三份本地文件，详见 [运行文件清单](app/src/release/assets/mcs-runtime/README.md)。源码仓库不包含这些文件。缺少它们时，生成的 APK 无法完成在线登记与连接。发布包含这些文件的安装包前需确认再分发权限。

## 正式构建

普通 Release 先生成未签名 APK。在项目根目录用 PowerShell 执行：

```powershell
.\gradlew.bat :app:assembleRelease :app:testReleaseUnitTest
if ($LASTEXITCODE -eq 0) {
    wsl.exe -d Ubuntu-24.04 --exec bash sign-release.sh /mnt/e/OPlus/toolchain/android-sdk/build-tools/36.1.0/lib/apksigner.jar
}
```

签名脚本使用 WSL 的 `~/.android-certs/releasekey.pk8` 和 `releasekey.x509.pem`，可用 `ANDROID_CERTS_DIR` 指定证书目录。验证通过后，在 `app/build/outputs/signed/` 下生成 `OPush-<版本名>.apk` 和对应的 `.sha256` 校验文件。升级需要兼容的签名，卸载会清除应用数据。

默认版本为 1.0.0（10000）。发版时可用 `-PopushVersionName=1.0.1` 指定版本，版本码自动按「主版本 × 10000 + 次版本 × 100 + 修订版本」计算。主版本范围为 1–99999，次版本和修订版本范围为 0–99。第三方 SDK 可从系统读取安装版本。HTTPDNS、设备登记、长连接元数据和推送消息的兼容判断使用独立的 MCS 版本 5.36.4（53604）。

通知以来源应用身份发布时，系统显示应用名称。由 OPush 代为显示时，副标题标明来源应用。

开启推送服务后，SDK 接入和长连接共用一条 OPush 常驻通知。服务器确认连接后显示「已连接」，重试期间显示「正在重连」。仅显示「推送服务运行中」时，可点按通知进入应用查看状态。

在「设置 → 设备与权限」中查看设备登记、通知权限和电池优化。点按「扩展权限」下的「Root 权限」会请求授权并显示本次检查结果。权限变更后可再次点按检查。普通推送无需 Root。

「设置 → 高级设置」可管理通知委托（需要 Root）和 Zygisk 目标应用。开启通知委托后，可在状态旁点「重新配置」重试。

控制台支持在「设置 → 外观」中选择照片、预览并应用自定义壁纸，可随时恢复默认背景。

设备登记失败时，控制台显示失败环节及具体原因，例如「HTTPDNS · 域名解析失败」。
诊断包会保留异常类型及可用的 HTTP 状态和服务端代码。
