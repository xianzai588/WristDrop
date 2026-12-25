<p>
  <img src="docs/icon.png" width="72" height="72" align="left" alt="MiBand7Box" />
  <strong>MiBand7Box（米环7工具箱）</strong><br />
  小米手环 7 的 Android 蓝牙直装工具。复用官方 App 现有连接，不抢密钥、不掉小爱同学。<br />
  <a href="https://github.com/xianzai588/MiBand7Box/releases/latest">下载 APK</a> · <a href="README_EN.md">English</a> · <a href="https://github.com/xianzai588/MiBand7Box/issues">反馈问题</a>
</p>

<br clear="left" />

## 界面

<p>
  <img src="docs/screenshots/home-light.png" width="210" alt="手环页浅色" />
  <img src="docs/screenshots/install-light.png" width="210" alt="安装页浅色" />
  <img src="docs/screenshots/manage-light.png" width="210" alt="管理页浅色" />
  <img src="docs/screenshots/home-dark.png" width="210" alt="手环页深色" />
</p>

## 怎么用

1. 保持「小米运动健康」或「Zepp Life」在后台连着小米手环 7。
2. 打开 **米环7工具箱**，点「搜索并连接」（或直接点已配对的手环 7）。
3. 切到「安装」选 `.bin` / `.zip` / `.zab` 文件写入手环。

平时不需要登录账号，也不需要提取 AuthKey。极少数没装官方 App 的场景，可以在「连接设置」里打开独立连接开关。

## 为什么不会影响官方设置和小爱

不少第三方工具在共享 BLE 链路上会重新走一遍 `0x0082` 密钥握手，直接顶掉官方 App 的加密会话。官方 App 看不出底层断连，结果就是电量还能读，但设置不生效、小爱唤不醒。

本项目默认先发 `0xD2` 探测现有会话（失败隔 `400ms` 重试一次），检测到已认证就直接复用；`0017` 通知只对本 App 当前请求的端点回 ACK，断开时不关远端 CCCD。扫描列表也只保留手环 7 相关特征，避免旁边一堆耳机和手表。

## 支持范围与已知限制

- 仅支持 **小米手环 7 标准版与 NFC 版**（`260` / `M2130B1` 国行 NFC、`261` 海外 NFC、`262` / `M2129B1` 国行标准、`263` 海外标准）。不支持手环 7 Pro 及 8 / 9 / 10。
- 手环蓝牙协议本身不返回旧软件的原名，尤其是替换法安装的第三方表盘/小程序，ID 仍是官方底包 ID。本 App 装过的会自动记录名称和图标；更早装的可以在「管理」页手动标注类型和备注。
- 固件包（`0xFD`）有变砖风险，刷前务必确认型号和电量。
- 无自建后端，不上传任何数据。

## 构建

环境：JDK 21、Android SDK（`compileSdk 36`，`minSdk 26`）、Gradle 8.14。

```bash
gradle testDebugUnitTest assembleDebug
```

协议层代码在 `app/src/main/java/com/band7/installer/protocol/`，不依赖 Android SDK，可直接跑 JVM 单测。

## 致谢

- [Suiteki](https://github.com/sky130/Suiteki) — 会话探测与安装协议参考
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Huami 2021 / Zepp OS 协议资料
- [米坛社区](https://www.bandbbs.cn/resources/categories/90/) — 手环 7 中文玩家社区
- 字体使用 SIL OFL 开源的 [Inter](https://rsms.me/inter/) 与 [JetBrains Mono](https://www.jetbrains.com/lp/mono/)

非官方项目，与小米 / 华米无隶属关系。基于 [MIT License](LICENSE) 开源。
