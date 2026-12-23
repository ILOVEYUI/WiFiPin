<div align="center">
  <img src="docs/icon.svg" width="84" alt="WiFiPin">
  <h1>WiFiPin · 接入点管家</h1>
  <strong>简体中文</strong> · <a href="README.en.md">English</a>
</div>

家里、办公室或宿舍的几个接入点共用一个 Wi-Fi 名称，手机却总是连到较远的那台？WiFiPin 可以让 Android 为**当前网络**记住你选中的接入点地址（BSSID）。你可以固定当前连接、从同名列表中换一个地址，或者恢复自动漫游。

**[下载 Android 安装包](https://github.com/ILOVEYUI/WiFiPin/releases/latest)** · [图文说明书 PDF](docs/WiFiPin-zh-CN.pdf) · [Shizuku 官方下载](https://shizuku.rikka.app/zh-hans/download/)

<p align="center">
  <img src="docs/ui-zh.png" width="30%" alt="WiFiPin · 简体中文">
  <img src="docs/ui-tw.png" width="30%" alt="WiFiPin · 繁體中文">
  <img src="docs/ui-en.png" width="30%" alt="WiFiPin · 英文">
</p>

## 界面语言

从 2.1.0 开始，WiFiPin 默认跟随手机系统语言，支持简体中文、繁体中文和英文。系统语言列表中没有受支持的语言时，界面使用英文。切换语言不会更改已保存的 Wi-Fi 设置，网络名和 BSSID 按原样显示。

Android 13 及以上版本还可以在手机设置中搜索「应用语言」，单独为 WiFiPin 选择语言。想恢复自动切换时，选择「系统默认」。具体入口因手机品牌而异。

## 开始使用

适用于 Android 11 及以上版本。修改已有的 Wi-Fi 配置推荐搭配 **Shizuku 13.6.0**，无需 Root。设备系统需要支持指定 BSSID。

1. 安装 WiFiPin，先在系统设置里连接需要管理的 Wi-Fi。
2. 按 [Shizuku 官方手册](https://shizuku.rikka.app/zh-hans/guide/setup/) 完成无线调试配对，点「启动」。看到「Shizuku 正在运行」后回到 WiFiPin，点「授权 Shizuku」。
3. 核对顶部网络名，点「刷新列表」。第一行是当前连接。选中它可固定当前地址，也可选其他同名、加密方式兼容的地址，或手动输入完整 BSSID。
4. 确认网络和地址，点底部固定按钮。加密网络需输入当前网络的 Wi-Fi 密码。输错密码可能导致断网。
5. 看到「已保存并核对」后，关闭再打开手机 Wi-Fi。重新连接后点刷新，检查**顶部的实际地址**和**系统固定**是否都与目标一致。

> 同名 Wi-Fi 也可能由其他人设置。手动输入前，请核实接入点可信。远离固定接入点时，手机可能会断网。

### 解除固定与换网

- **恢复漫游**。连接该网络，选「自动漫游」，点「恢复自动漫游」并确认。重新连接后，「系统固定」应显示「自动漫游」。
- **切换网络**。在手机设置中连接其他 Wi-Fi，回到应用后刷新。选择会按当前网络重置，原网络的固定设置仍留在系统中。确认前若检测到网络已变化，应用会中止本次保存。
- **接入点已离线**。先尝试回到覆盖范围内解除固定。若无法重连，确认知道密码并记下自定义设置后，可在手机 WLAN 设置中忽略该网络再加入。忽略网络会清除这条配置。
- **重启或卸载**。系统保存的限制通常会保留，Shizuku 无需持续运行。重启后再次修改时可能需要重新启动 Shizuku。卸载前请按需解除固定。

## 兼容与排查

| 情况 | 应对方法 |
| --- | --- |
| WPA2 / WPA3 个人网络 | 支持尝试固定和解除。密码限可打印 ASCII 字符，WPA2 为 8–63 位，WPA3 为 1–63 位。 |
| 开放 / 增强开放（OWE） | 无需输入密码。 |
| 企业认证、WEP、无法识别的安全类型 | 仅显示可读取的当前连接，不写入配置。 |
| 看不到接入点 | 确认已连接 Wi-Fi。启用 Shizuku 或允许前台精确位置并打开系统定位，再刷新。系统可能限制扫描频率。 |
| 系统提示同名网络已存在 | Android 的系统确认页可能跳过已有网络。点底部方式栏切换为 Shizuku。 |
| 显示「重试 Shizuku」 | 检查服务是否运行以及 WiFiPin 的授权。当前实现依赖 Shizuku 13 的进程接口，其他版本不保证兼容。 |

安装成功不代表设备支持写入。厂商定制、多链路连接、隐藏网络和非文本 SSID 均可能影响结果。**读回系统配置**和**实际连上目标接入点**是两项独立检查。

## 权限与数据

WiFiPin 未声明 `INTERNET` 权限，不上传扫描结果，不保存输入的密码，也不读取系统存储的明文密码。网络名和密码通过标准输入传给本地进程，随后由 Android Wi-Fi 命令处理。系统确认方式由 Android 设置接收配置。

普通模式使用 Android Wi-Fi 接口及前台位置权限。增强模式通过用户授权的 Shizuku 查询和更新配置。Shizuku 拥有较高的调试权限，只向可信应用授权。完成后可关闭无线调试并撤销不用的授权。

## 从源码构建

在 Windows 上使用 PowerShell 7、JDK 22 和 `curl.exe`。从仓库根目录运行以下命令。

```powershell
./test.ps1
./prepare.ps1
./build.ps1
```

- `test.ps1` 运行离线逻辑测试，核对各语言的条目和格式占位符，无需手机。`prepare.ps1` 下载并核对 Android SDK 和依赖文件的 SHA-256。`build.ps1` 编译、签名、校验并生成 `build/WiFiPin.apk`。
- 首次构建会生成本地签名文件。请将 `signing/app.p12` 与 `signing/build.pass` 一起安全备份，勿提交或分享。也可用 `./build.ps1 -SigningDir <私有目录>` 指定路径。自行签名的 APK 无法覆盖签名不同的安装包。
- 公开版包名为 `io.github.iloveyui.wifipin`，与早期内部构建独立安装。两个应用修改的是同一台手机的系统 Wi-Fi 设置。

已授权并运行 Shizuku 后，可通过 USB 进行以下可选的只读自检。它会重启应用进程，返回状态和数量，不改动 Wi-Fi 设置。

```powershell
adb -d shell am instrument -w -r io.github.iloveyui.wifipin/.ReadCheck
```

`result=OK` 表示命令通道可用。`profile_read=true` 表示已读回网络配置，`matches_current=true` 表示当前连接与固定地址相同。自动漫游时最后一项可为 false。

## 许可证

项目代码采用 [MIT 许可证](LICENSE)。[Shizuku API](https://github.com/RikkaApps/Shizuku-API) 保留其 [MIT 声明](deps/Shizuku-LICENSE.txt)。Shizuku 管理器由上游独立发布。
