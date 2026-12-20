# OPush

OPush 让接入 OPPO Push SDK 的应用在 Android 12 及以上设备上接收推送。基础推送无需 Root，通知委托需要 Root。

## 开始使用

1. 打开 OPush，在「状态」页完成设备登记，等待长连接上线。
2. 打开需要接收推送的应用，再回到 OPush 的「应用」页确认注册状态。

如果没有收到通知，可在「日志」页按应用名搜索注册和推送记录。

<details>
<summary>从源码构建</summary>

需要 JDK 17、Android SDK 37、Build Tools 36.1.0 和 NDK 27.3.13750724。构建前请确认有权访问私有子模块 [OPush-Vendor](https://github.com/walkonbothsides/OPush-Vendor)，并按其说明准备两份本地运行文件。

```sh
git clone --recurse-submodules https://github.com/walkonbothsides/OPush.git
cd OPush
./gradlew :app:assembleRelease -PopushRuntimeDir=/path/to/runtime
```

生成的 APK 位于 `app/build/outputs/apk/release/`，签名后即可安装。

</details>
