<p>
  <img src="docs/icon.png" width="72" height="72" align="left" alt="腕落 WristDrop" />
  <strong>腕落（WristDrop）</strong><br />
  小米手环 7 的 Android 蓝牙直装工具。复用官方 App 现有连接，不抢密钥、不掉小爱同学。<br />
  <a href="https://github.com/xianzai588/WristDrop/releases/latest">下载 APK</a> · <a href="README_EN.md">English</a> · <a href="https://github.com/xianzai588/WristDrop/issues">反馈问题</a>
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
2. 打开 **腕落**，点「搜索并连接」（或直接点已配对的手环 7）。
3. 切到「安装」选 `.bin` / `.zip` / `.zab` 文件预览并写入；也可以在浏览器、微信或文件管理器里直接用「腕落」打开安装包。

平时不需要登录账号，也不需要提取 AuthKey。极少数没装官方 App 的场景，可以在「连接设置」里打开独立连接开关。

## 为什么不会影响官方设置和小爱

不少第三方工具在共享 BLE 链路上会重新走一遍 `0x0082` 密钥握手，直接顶掉官方 App 的加密会话。官方 App 看不出底层断连，结果就是电量还能读，但设置不生效、小爱唤不醒。

本项目默认先发 `0xD2` 探测现有会话（失败隔 `400ms` 重试一次），检测到已认证就直接复用；`0017` 通知只对本 App 当前请求的端点回 ACK，断开时不关远端 CCCD。扫描列表也只保留手环 7 相关特征，避免旁边一堆耳机和手表。

## 预览与管理

- 选完 `.bin` / `.zip` / `.zab` 后自动解析内嵌图片（支持标准 PNG/JPG/WebP/GIF 与 Zepp OS 私有 TGA 格式，含 `device.zip` 嵌套包），跳过纯黑/AOD/遮罩层，在手环 7 胶囊屏框内点击放大预览。
- 安装后自动缓存缩略图与预览图，方便在「管理」页辨认（支持下拉刷新）；更早通过其他途径装的旧软件可手动标注类型和备注。
- 独立连接模式下支持通过 `0x0023` 查询当前正在使用的表盘并切换已装表盘（共存模式为避免覆盖官方会话会跳过该加密接口）。

## 配套小程序：腕落存储

仓库内附带轻量端侧小程序 [腕落存储（`band7-storage/`）](band7-storage/README.md)，编译产物位于 `band7-storage/dist/wristdrop-storage.bin`，可直接用腕落安装到小米手环 7：

- 查看真实剩余空间与分类占用（`hmSetting.getDiskInfo()`）
- 只读扫描 `.del` 卸载残留与孤立数据目录，二次确认后才执行清理
- 按体积排行查看已装小程序，方便回手机端「管理」页卸载

*(部分固件可能限制跨目录读取，但首页真实容量始终可用。)*

## 支持范围与已知限制

- 仅支持 **小米手环 7 标准版与 NFC 版**（`260` / `M2130B1` 国行 NFC、`261` 海外 NFC、`262` / `M2129B1` 国行标准、`263` 海外标准）。不支持手环 7 Pro 及 8 / 9 / 10。
- 手环蓝牙协议本身不返回旧软件的原名和图片，尤其是替换法安装的第三方表盘/小程序，ID 仍是官方底包 ID。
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
- [zmake](https://github.com/melianmiko/zmake) — Zepp OS TGA 图片格式参考
- [米坛社区](https://www.bandbbs.cn/resources/categories/90/) — 手环 7 中文玩家社区
- 字体使用 SIL OFL 开源的 [Inter](https://rsms.me/inter/) 与 [JetBrains Mono](https://www.jetbrains.com/lp/mono/)

非官方项目，与小米 / 华米无隶属关系。基于 [MIT License](LICENSE) 开源。
