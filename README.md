<div align="center">

# Band7 安装器

**专为小米手环 7（Xiaomi Smart Band 7）设计的原生 Android 蓝牙直装与管理工具**

基于 **Suiteki（水滴）** 的蓝牙直装思路重构 · 围绕 **手环绑定 · 软件安装 · 软件卸载** 三大核心场景打造

![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Device](https://img.shields.io/badge/Device-Xiaomi%20Smart%20Band%207-FF6900)
![Tests](https://img.shields.io/badge/Unit%20Tests-23%20passed-16A34A)
![License](https://img.shields.io/badge/License-MIT-blue.svg)

[下载最新 Release](https://github.com/xianzai588/Band7Installer/releases/latest) · [功能亮点](#核心功能) · [使用教程](#使用教程) · [本地构建](#构建与测试)

</div>

---

## 项目简介

由于经典工具 **Suiteki（水滴）** 已停止维护，且旧版依赖 `FastBLE` 在新系统上存在权限与兼容性问题，本项目采用 **原生 Android BLE + Kotlin 协程 + Jetpack Compose (Material 3)** 从零重构了一款仅针对 **小米手环 7（L66 / M2129B1 标准版 / M2130B1 NFC 版）** 的轻量安装工具。

无需借助电脑抓包或繁琐文件替换，在手机端即可完成：

- **绑定手环**：内置小米账号 OAuth 授权（Zepp Life）、Zepp 邮箱登录、小米运动健康 `.zip`/`.log` 日志包解析，以及免密蓝牙地址直连。
- **安装软件**：自动识别小米手环 7 的 `.bin`（含 ZIP 结构编译包）、`.zip` 包装包、`.zab` 应用包与 UIHH 固件包，自动提取中文名称、描述、作者、版本号与图标预览。
- **卸载与表盘区分**：结合 `0x00A0`、`0x0023` 与 `0x0026` 菜单差集精准区分 **小程序** 与 **表盘**，保护当前使用中与官方内置表盘，避免误删。

---

## 核心功能

### 1. 手环绑定
- **小米账号一键授权（Zepp Life）**：独立全屏 `XiaomiLoginActivity` 加载小米官方 `/oauth2/authorize` 页面（禁用 Force Dark 与黑块合成层），本应用不接触、不保存密码；同时内置右上角 **「浏览器登录」** 兜底（自动识别剪贴板 `hm.xiaomi.com/watch.do?code=` 跳转链接）。
- **Zepp 邮箱登录**：支持使用邮箱 + 密码绑定的 Zepp Life 用户直接拉取设备与 `AuthKey`。
- **小米运动健康（Mi Fitness）日志导入**：自动解压并扫描导出的 `.zip` 或 `.log` 诊断日志，提取 `authKey` / `encryptKey` 与 MAC。
- **蓝牙地址免密直连（兼容模式）**：参照 Suiteki `checkAuthed` 机制，保持官方 App 已连接时可直接使用 MAC 地址探测现有认证会话（`0xD2`）。
- **智能设备识别**：自动将华米 `deviceSource` 编码（`260` / `261`）映射为中文型号名称，过滤非手环蓝牙设备并去重已绑定设备。

### 2. 软件安装
- **免手动选类型**：自动判定小米手环 7 的 `.bin` 表盘/小程序（统一走 `0x08`）、`.zab` 应用包（`0xA0`）和 UIHH 固件包（`0xFD`，强制弹窗二次确认）。
- **完整包信息预览**：优先读取 `app.json` / `manifest.json` 中 `i18n["zh-CN"]` 的中文名称与描述，同时提取作者（`vender`/`author`）、版本号、应用 ID（十进制 + 十六进制）、文件名及应用图标。
- **高效稳定传输**：协商高 MTU（`247`，失败自动回退 `23`），严格按照手环 `0x10 0xD0` 返回分块大小和每次 `0x10 0xD4 <offset>` 偏移量写入，取消硬编码 `Thread.sleep(200)`，支持随时取消。
- **本地安装记录与图标缓存**：安装成功后自动保存名称、描述、作者、大小、图标与安装时间，便于后续在卸载页直接识别。
- **手环 7 专属资源入口**：仅保留经实测可访问的小米手环 7 活跃资源站点（米坛社区手环 7 专区 `categories/90`、AmazfitWatchfaces 手环 7、mmk.pw 工具站）。

### 3. 软件卸载与表盘管理
- **三重协议交叉区分**：
  - `0x00A0`（默认明文，与 Suiteki / Gadgetbridge 一致）：读取全部已装项目 ID 与版本；
  - `0x0023`（加密，超时自动尝试明文回退）：读取表盘列表与当前使用中的表盘，支持一键切换表盘；
  - `0x0026`（加密）：读取手环应用菜单；当固件未响应 `0x0023`（如实测系统 `2.2.0.1`）时，自动利用 `0x0026` 应用菜单差集区分 **小程序**（出现在菜单中）与 **表盘**（未出现在菜单中）。
- **防误删保护**：自动识别并隐藏手环 7 自带系统模块与内置表盘，禁用「使用中」和「内置」表盘的卸载按钮。
- **备注与手动卸载兜底**：支持点击任意条目查看详情、自定义中文名称与描述备注，并在底部折叠区提供按 App ID（十六进制或十进制）手动卸载入口。

---

## 相比原版 Suiteki 的改进

| 对比项 | 原版 Suiteki | Band7 安装器 |
| --- | --- | --- |
| BLE 底层 | 过时的 `FastBLE-2.4.0.aar` | 原生 `BluetoothLeScanner` + `BluetoothGatt` 协程串行队列 |
| Android 权限适配 | 仅适配老版本存储与蓝牙 | 完整适配 Android 8–16（API 26–36）蓝牙权限与 SAF 文件选择 |
| `reAuth()` 重认证 | 临时密钥覆盖原 `authKey` 导致二次失败 | `masterAuthKey` 保持不可变，遇 `10 D2 03` 自动重认证续传 |
| 传输流控 | 硬编码 20 字节分片 + `Thread.sleep(200)` | 动态 MTU（默认 `247`）+ `0x10 0xD4 <offset>` 偏移量驱动 |
| 安装包识别 | 固定 `0x08`，无元数据预览 | 自动识别 `.bin`/`.zip`/`.zab`/UIHH，提取中文 `i18n` 与图标 |
| 表盘与小程序区分 | 混合列表，易误删 | `0x0023` + `0x0026` 菜单差集拆分分类，保护内置与当前表盘 |
| 诊断能力 | 排查困难 | 顶部右上角内置 BLE 协议帧日志弹窗（TX/RX 过滤、一键复制） |

---

## 使用教程

### 方式 A：Zepp Life 用户（推荐）
1. 在手机上打开本应用，在「绑定」页点击 **「小米账号授权（Zepp Life）」**（邮箱登录用户点击 **「Zepp 邮箱」**）。
2. 登录授权后自动拉取手环型号、MAC 与 `AuthKey` 并建立连接。
3. *提示*：若部分手机内嵌 WebView 异常，请点击授权页右上角 **「浏览器登录」**，在系统浏览器登录后复制 `hm.xiaomi.com/watch.do?code=...` 跳转链接返回即可自动识别。

### 方式 B：小米运动健康（Mi Fitness）用户
> 小米运动健康的数据存储在小米健康云端（`hlth.io.mi.com`），与华米/Zepp Life 服务器不互通，因此无法通过上述 OAuth 接口直接读取。

1. 打开小米运动健康 → **我的 → 关于 → 连续点击版本号 / Logo 导出日志**。
2. 回到本应用「绑定」页，点击 **「运动健康日志」**，选择导出的 `.zip` 或 `.log` 文件即可自动提取密钥并连接。

### 方式 C：蓝牙地址免密直连
1. 保持官方 Zepp Life / 小米运动健康处于已连接状态。
2. 在「绑定」页点击「手动输入地址」，填入 MAC 地址并留空 AuthKey 尝试直连（或从已配对列表中一键直连）。
3. *限制*：免密模式依赖官方 App 保持认证会话，且无法访问加密端点 `0x0026` / `0x0023`。

---

## 架构与目录结构

```mermaid
flowchart LR
    UI["Jetpack Compose UI\n(绑定 / 安装 / 卸载 / 诊断日志)"] --> VM["InstallerViewModel\n(StateFlow 编排)"]
    VM --> Cloud["HuamiCloudClient\n(OAuth / 邮箱登录)"]
    VM --> Store["DeviceStore & AppRegistryStore\n(设备 / 安装记录 / 图标缓存)"]
    VM --> BLE["BleClient & BleScanner\n(原生 Android GATT 协程队列)"]
    BLE --> Proto["纯 Kotlin 协议核心 (JVM 可测)\nECDH-B163 · AES-128 · Huami2021Codec\nTransferProtocol · WatchfaceProtocol\nDisplayItemsProtocol · ZeppOsAppsProtocol\nPackageParser · AuthKeyLogParser"]
```

```text
app/src/main/java/com/band7/installer/
├── MainActivity.kt               # Compose 宿主、SAF 文件选择器与权限申请
├── XiaomiLoginActivity.kt        # 独立全屏小米账号 OAuth 登录页（含浏览器兜底）
├── model/Models.kt               # UI 状态与数据模型
├── data/
│   ├── HuamiCloudClient.kt       # 小米 OAuth / Zepp 邮箱登录及设备列表解析
│   ├── DeviceStore.kt            # 已绑定设备持久化
│   ├── AppRegistryStore.kt       # 安装记录、自定义备注与图标缓存
│   └── Band7ResourceCatalog.kt   # 小米手环 7 资源站导航
├── ble/
│   ├── BlePermissions.kt         # Android 8–16 运行时权限工具
│   ├── BleScanner.kt             # BLE 扫描与已配对设备过滤
│   └── BleClient.kt              # GATT 串行队列、认证、安装与列表查询
├── protocol/                     # 纯 Kotlin 协议核心（零 Android 依赖）
│   ├── HuamiConstants.kt         # UUID、端点与指令常量
│   ├── ByteUtils.kt              # 大小端编解码、Hex/MAC/AuthKey 规范化、CRC32
│   ├── EcdhB163.kt               # NIST B-163 (sect163r2) ECDH 实现
│   ├── AesCrypto.kt              # AES-128-ECB/NoPadding
│   ├── Huami2021Codec.kt         # 2021 分片编解码（序列号与 CRC32）
│   ├── Huami2021Auth.kt          # ECDH-B163 + AuthKey 握手状态机
│   ├── TransferProtocol.kt       # 0xD0..0xD6 传输控制与偏移量切片
│   ├── WatchfaceProtocol.kt      # 0x0023 表盘列表/当前表盘/切换指令
│   ├── DisplayItemsProtocol.kt   # 0x0026 应用菜单解析与差集分类
│   ├── ZeppOsAppsProtocol.kt     # 0x00A0 应用列表与卸载指令
│   ├── PackageParser.kt          # .bin/.zip/.zab/UIHH 解析与中文 i18n 提取
│   └── AuthKeyLogParser.kt       # 文本与 .zip 日志包密钥提取
└── ui/
    ├── theme/Theme.kt            # HyperOS 风格配色（浅色 / 深色）
    ├── components/Band7Visual.kt # 手环 7 胶囊电量环图示
    ├── InstallerViewModel.kt     # 业务状态编排
    ├── InstallerApp.kt           # 导航栏与弹窗宿主
    └── screens/                  # BindScreen / InstallScreen / UninstallScreen / LogScreen
```

---

## 构建与测试

环境要求：JDK 21、Android SDK（`compileSdk 36`，`minSdk 26`）、Gradle 8.14。

```powershell
$env:JAVA_HOME = "C:\KAIFA\tools\jdk-21"
$env:ANDROID_HOME = "C:\Users\Xianzai\AppData\Local\Android\Sdk"
gradle testDebugUnitTest assembleDebug
```

当前版本本地单元测试状态：**`23 / 23` 全部通过（`0` 失败）**，覆盖：
- `EcdhB163Test`：NIST B-163 密钥交换对称性与非法曲线点校验
- `Huami2021CodecTest`：MTU `23` 明文多片重组与 MTU `247` 加密分片往返
- `Huami2021AuthTest`：完整模拟握手及重认证不覆盖 `masterAuthKey`
- `TransferProtocolTest`：`0xD0..0xD6` 报文结构、错误码、动态窗口切片与 `0xD2` 会话探测包
- `AppsAndDisplayProtocolTest`：`0x00A0` / `0x0023` / `0x0026` 交叉分类、`0x0026` 差集区分表盘与小程序、`260`/`261` 型号映射
- `PackageParserTest`：ZIP 式 `.bin` 判定 `0x08`、`i18n["zh-CN"]` 中文名/描述/作者/图标提取、`.zip` 递归解析
- `AuthKeyLogParserTest`：文本日志与小米运动健康 `.zip` 日志包 `encryptKey` 提取

---

## 已知限制与免责声明

1. **旧软件原名限制**：小米手环 7 蓝牙协议本身不返回第三方应用或在线商店表盘的原名与描述（`0x00A0` 仅返回 `ID-版本`，`0x0023` 仅返回 `ID`）。本软件安装过的内容会完整缓存名称、描述、作者与图标；更早通过其他途径安装的旧条目支持手动备注。
2. **固件兼容性**：已在小米手环 7（系统 `2.2.0.1`）实测通过 `AuthKey` 连接认证、电量/系统版本读取、`0x00A0` 与 `0x0026` 列表读取；若遇不同固件差异，可通过右上角虫子图标复制 `TX/RX` 诊断日志提交 Issue。
3. **风险提示**：向手环写入第三方小程序、表盘或固件存在一定风险，刷写固件（`0xFD`）前请务必确认型号严格匹配且电量充足，本工具不对此导致的设备异常承担责任。
4. **隐私说明**：本应用无任何自建后端与统计上报，小米账号 OAuth 仅直接与小米官方 `account.xiaomi.com` 及华米 `account.huami.com` 通信，设备信息与 `AuthKey` 仅保存在手机本地。

---

## 致谢

- [sky130/Suiteki](https://github.com/sky130/Suiteki) & [sky130/Suiteki-app](https://github.com/sky130/Suiteki-app) — 小米手环 AuthKey 提取与蓝牙直装思路参考
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) — Zepp OS / Huami 2021 BLE 协议文档与研究参考
- [米坛社区（BandBBS）](https://www.bandbbs.cn/resources/categories/90/) — 小米手环 7 中文玩家社区

## License

[MIT License](LICENSE)
